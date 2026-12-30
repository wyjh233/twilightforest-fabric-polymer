package twilightforest.compat.polymer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistrySynchronization.PackedRegistryEntry;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.phys.Vec3;
import twilightforest.entity.IHostileMount;
import twilightforest.entity.boss.KnightPhantom;
import twilightforest.entity.boss.Lich;
import twilightforest.entity.boss.Naga;
import twilightforest.entity.boss.UrGhast;
import twilightforest.entity.projectile.LichBolt;
import twilightforest.entity.projectile.ThrownWep;
import twilightforest.init.TFParticleType;
import twilightforest.init.TFSounds;
import twilightforest.item.MagicMapItem;
import twilightforest.network.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** 把确实承载玩法与反馈的消息转成原版协议；Java 客户端专有包不发送给原版客户端。 */
public final class TFVanillaNetworking {
	/** 同刻相同粒子批去重缓存（抵消上游 Lich.makeMagicTrail 嵌套循环对同玩家重复发送 N×60 包）。 */
	private static final Map<ServerPlayer, long[]> LAST_PARTICLE_BATCH = new WeakHashMap<>();

	private TFVanillaNetworking() {}

	/** 拦截纯原版替身实体不应响应的原版实体事件（避免盔甲架/蝙蝠误喷 128 下界粒子、误播蝙蝠死声或错误死亡事件）。 */
	public static boolean shouldSuppressEntityEvent(ServerLevel level, ClientboundEntityEventPacket packet) {
		Entity target = packet.getEntity(level);
		if (target == null) return false;
		byte eventId = packet.getEventId();
		if (target instanceof Lich && eventId == 46) return true;
		if ((target instanceof LichBolt || target instanceof ThrownWep) && eventId == 3) return true;
		if (target instanceof IHostileMount && eventId == 3) return true;
		if ((target instanceof Naga || target instanceof Lich || target instanceof KnightPhantom || target instanceof UrGhast) && eventId == 60) return true;
		return false;
	}

	public static Packet<?> registryPacket(Packet<?> packet) {
		if (!(packet instanceof ClientboundRegistryDataPacket data)) return packet;
		boolean biome = data.registry().equals(Registries.BIOME);
		boolean damage = data.registry().equals(Registries.DAMAGE_TYPE);
		boolean enchantment = data.registry().equals(Registries.ENCHANTMENT);
		boolean dimensionType = data.registry().equals(Registries.DIMENSION_TYPE);
		boolean jukeboxSong = data.registry().equals(Registries.JUKEBOX_SONG);
		if (!biome && !damage && !enchantment && !dimensionType && !jukeboxSong) return packet;
		return new ClientboundRegistryDataPacket(data.registry(), data.entries().stream().map(entry ->
			new PackedRegistryEntry(entry.id(), entry.data().map(tag -> {
				var copy = tag.copy();
				if (copy instanceof CompoundTag compound) {
					if (biome) TFDynamicDataTransforms.sanitizeBiomeData(compound);
					if (damage) TFDynamicDataTransforms.sanitizeDamageTypeData(compound);
					if (enchantment) TFDynamicDataTransforms.sanitizeEnchantmentData(compound);
					if (dimensionType) TFDynamicDataTransforms.sanitizeDimensionTypeData(compound);
					if (jukeboxSong) TFDynamicDataTransforms.sanitizeJukeboxSongData(compound);
				}
				return copy;
			}))).toList());
	}

	public static void send(ServerGamePacketListenerImpl connection, CustomPacketPayload payload) {
		ServerPlayer player = connection.player;
		ServerLevel level = player.level();
		if (payload instanceof MagicMapPacket map) {
			connection.send(rewriteMagicMap(map));
		} else if (payload instanceof MazeMapPacket map) {
			connection.send(map.inner());
		} else if (payload instanceof ParticlePacket particles) {
			var list = particles.queuedParticles();
			if (list.isEmpty()) return;
			if (isDuplicateParticleBatch(player, level.getGameTime(), list)) return;
			for (var p : list) {
				connection.send(new ClientboundLevelParticlesPacket(p.particleOptions(), p.overrideLimiter(), p.alwaysShow(),
					p.x(), p.y(), p.z(), (float) p.x2(), (float) p.y2(), (float) p.z2(), 1, 0));
			}
		} else if (payload instanceof MovePlayerPacket move) {
			// 直接下发载荷中的目标推力向量，修复九头蛇撕咬击退失效与娜迦举盾反震力减半（同时兼容抛掷/羽扇）。
			connection.send(new ClientboundSetEntityMotionPacket(player.getId(), new Vec3(move.motionX(), move.motionY(), move.motionZ())));
		} else if (payload instanceof AreaProtectionPacket area) {
			player.sendOverlayMessage(Component.literal("该区域受进度保护，请先完成前置挑战。"));
			emitAreaProtectionParticles(connection, area);
		} else if (payload instanceof MissingAdvancementToastPacket toast) {
			player.sendOverlayMessage(toast.title());
		} else if (payload instanceof SpawnCharmPacket charm) {
			Entity resolved = level.getEntity(charm.entityId());
			Entity target = resolved == null ? player : resolved;
			BuiltInRegistries.SOUND_EVENT.get(charm.event()).ifPresent(sound ->
				connection.send(new ClientboundSoundEntityPacket(sound, SoundSource.PLAYERS, target, 1.0F, 1.0F, level.getRandom().nextLong())));
			if (!charm.charm().isEmpty()) {
				var itemOpt = new ItemParticleOption(ParticleTypes.ITEM, ItemStackTemplate.fromNonEmptyStack(TFDisplay.item(charm.charm(), level.registryAccess())));
				connection.send(new ClientboundLevelParticlesPacket(itemOpt, false, false,
					target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(),
					0.35f, 0.35f, 0.35f, 0.12f, 16));
			}
			connection.send(new ClientboundEntityEventPacket(target, (byte) 35));
		} else if (payload instanceof SpawnFallenLeafFromPacket leaf) {
			int color = level.getBiome(leaf.pos()).value().getFoliageColor();
			float r = ((color >> 16) & 255) / 255.0F;
			float g = ((color >> 8) & 255) / 255.0F;
			float b = (color & 255) / 255.0F;
			var opt = ColorParticleOption.create(ParticleTypes.TINTED_LEAVES, r, g, b);
			connection.send(new ClientboundLevelParticlesPacket(opt, false, false,
				leaf.pos().getX() + 0.5, leaf.pos().getY() + 0.2, leaf.pos().getZ() + 0.5,
				0.35f, 0.25f, 0.35f, 0.05f, 2));
		} else if (payload instanceof LifedrainParticlePacket lifedrain) {
			Entity entity = level.getEntity(lifedrain.entityID());
			if (entity instanceof LivingEntity living) {
				Vec3 from = living.getEyePosition();
				Vec3 to = lifedrain.victimPos();
				int steps = 12;
				for (int i = 0; i <= steps; i++) {
					double t = i / (double) steps;
					double x = from.x + (to.x - from.x) * t;
					double y = from.y + (to.y - from.y) * t;
					double z = from.z + (to.z - from.z) * t;
					connection.send(new ClientboundLevelParticlesPacket(DustParticleOptions.REDSTONE, false, false, x, y, z, 0.05f, 0.05f, 0.05f, 0f, 1));
				}
			}
		} else if (payload instanceof CreateMovingCicadaSoundPacket cicada) {
			Entity entity = level.getEntity(cicada.entityID());
			if (entity != null) {
				connection.send(new ClientboundSoundEntityPacket(TFSounds.CICADA, SoundSource.NEUTRAL, entity, 0.7F, 1.0F, level.getRandom().nextLong()));
			}
		} else if (payload instanceof CreatePortalItemEmitterPacket portal) {
			Entity entity = level.getEntity(portal.entityID());
			if (entity != null) {
				connection.send(new ClientboundLevelParticlesPacket(ParticleTypes.PORTAL, false, false,
					entity.getX(), entity.getY() + 0.25, entity.getZ(), 0.3f, 0.3f, 0.3f, 0.1f, 12));
				connection.send(new ClientboundLevelParticlesPacket(ParticleTypes.END_ROD, false, false,
					entity.getX(), entity.getY() + 0.25, entity.getZ(), 0.2f, 0.2f, 0.2f, 0.05f, 6));
			}
		} else if (payload instanceof TFBossBarPacket.AddTFBossBarPacket bar) {
			ServerBossEvent vanilla = new ServerBossEvent(bar.getId(), bar.getName(),
				TFDynamicDataTransforms.mapBossBarColor(bar.getColor()), bar.getOverlay());
			vanilla.setProgress(bar.getProgress());
			vanilla.setDarkenScreen(bar.shouldDarkenScreen());
			vanilla.setPlayBossMusic(bar.shouldPlayMusic());
			vanilla.setCreateWorldFog(bar.shouldCreateWorldFog());
			connection.send(ClientboundBossEventPacket.createAddPacket(vanilla));
		} else if (payload instanceof TFBossBarPacket.UpdateTFBossBarStylePacket bar) {
			ServerBossEvent vanilla = new ServerBossEvent(bar.getId(), Component.empty(),
				TFDynamicDataTransforms.mapBossBarColor(bar.getColor()), bar.getOverlay());
			connection.send(ClientboundBossEventPacket.createUpdateStylePacket(vanilla));
		}
	}

	private static boolean isDuplicateParticleBatch(ServerPlayer player, long gameTime, List<ParticlePacket.QueuedParticle> list) {
		var first = list.getFirst();
		var last = list.getLast();
		long sig = list.size();
		sig = sig * 31L + Double.doubleToLongBits(first.x());
		sig = sig * 31L + Double.doubleToLongBits(first.y());
		sig = sig * 31L + Double.doubleToLongBits(first.z());
		sig = sig * 31L + Double.doubleToLongBits(last.x());
		sig = sig * 31L + Double.doubleToLongBits(last.y());
		sig = sig * 31L + Double.doubleToLongBits(last.z());
		long[] prev = LAST_PARTICLE_BATCH.get(player);
		if (prev != null && prev[0] == gameTime && prev[1] == sig) {
			return true;
		}
		LAST_PARTICLE_BATCH.put(player, new long[]{gameTime, sig});
		return false;
	}

	/** 将魔法地图上已攻克的结构标记替换为原版红叉，其余结构保留各自对应图标。 */
	static ClientboundMapItemDataPacket rewriteMagicMap(MagicMapPacket map) {
		ClientboundMapItemDataPacket inner = map.inner();
		if (map.conqueredStructures().isEmpty() || inner.decorations().isEmpty()) return inner;
		List<MapDecoration> original = inner.decorations().get();
		List<MapDecoration> updated = new ArrayList<>(original.size());
		boolean changed = false;
		for (MapDecoration deco : original) {
			String key = MagicMapItem.makeName(deco.type(), deco.x(), deco.y());
			if (map.conqueredStructures().contains(key)) {
				updated.add(new MapDecoration(MapDecorationTypes.RED_X, deco.x(), deco.y(), deco.rot(), deco.name()));
				changed = true;
			} else {
				updated.add(deco);
			}
		}
		if (!changed) return inner;
		return new ClientboundMapItemDataPacket(inner.mapId(), inner.scale(), inner.locked(),
			java.util.Optional.of(updated), inner.colorPatch());
	}

	private static void emitAreaProtectionParticles(ServerGamePacketListenerImpl connection, AreaProtectionPacket area) {
		BlockPos pos = area.getPos();
		connection.send(new ClientboundLevelParticlesPacket(TFParticleType.PROTECTION.value(), true, true,
			pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 0.8f, 0.8f, 0.8f, 0.02f, 20));
		// 在保护框接近碰撞点的区域描出部分护盾边界粒子
		int emitted = 0;
		for (BoundingBox box : area.getBoxes()) {
			if (emitted >= 3) break;
			double minX = Math.max(box.minX(), pos.getX() - 6), maxX = Math.min(box.maxX() + 1, pos.getX() + 7);
			double minY = Math.max(box.minY(), pos.getY() - 4), maxY = Math.min(box.maxY() + 1, pos.getY() + 5);
			double minZ = Math.max(box.minZ(), pos.getZ() - 6), maxZ = Math.min(box.maxZ() + 1, pos.getZ() + 7);
			double cx = (minX + maxX) * 0.5, cy = (minY + maxY) * 0.5, cz = (minZ + maxZ) * 0.5;
			connection.send(new ClientboundLevelParticlesPacket(ParticleTypes.END_ROD, true, false,
				cx, cy, cz, (float) Math.max(0.5, (maxX - minX) * 0.4), (float) Math.max(0.5, (maxY - minY) * 0.4), (float) Math.max(0.5, (maxZ - minZ) * 0.4), 0.0f, 18));
			emitted++;
		}
	}
}
