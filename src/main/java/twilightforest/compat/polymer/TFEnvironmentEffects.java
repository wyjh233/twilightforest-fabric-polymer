package twilightforest.compat.polymer;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import twilightforest.components.entity.TFPortalAttachment;
import twilightforest.entity.boss.*;
import twilightforest.entity.monster.BaseIceMob;
import twilightforest.entity.monster.CarminiteGhastguard;
import twilightforest.entity.monster.LichMinion;
import twilightforest.entity.projectile.*;
import twilightforest.fabric.util.PartEntity;
import twilightforest.init.TFBiomes;
import twilightforest.init.TFDataAttachments;
import twilightforest.init.TFDimension;
import twilightforest.init.TFGameRules;
import twilightforest.init.TFItems;
import twilightforest.init.TFParticleType;
import twilightforest.init.TFSounds;
import twilightforest.util.Restriction;
import twilightforest.util.entities.EntityUtil;

import java.util.*;

/**
 * 服务端环境、Boss 战斗预警、投射物与死亡演出粒子同步：
 * <ul>
 *   <li>补全原本仅在 {@code isClientSide()} 或服务端空调 {@code addParticle} 的 8 大 Boss 战斗预警与死亡宝箱汇聚粒子</li>
 *   <li>补全投射物（巫妖法球/炸弹、冰弹寒雾区、悬停落冰预警与碎冰、投掷武器、冰雪球）的尾迹与击碎反馈</li>
 *   <li>暮色恶魂暴走（{@code isInTantrum()}）时的局部暴雨天气同步与恢复</li>
 *   <li>进度锁区生物群系的环境警示粒子与传送门充能进度反馈</li>
 * </ul>
 */
public final class TFEnvironmentEffects {
	private static final int NAGA_DEATH_ANIMATION_DURATION = 24;
	private static final int NAGA_DEATH_PARTICLES_DURATION = 100;
	private static final int KNIGHT_PARTICLE_TICKS = 70;

	private static final Set<UUID> UR_GHAST_RAINING = new HashSet<>();
	private static final Set<UUID> MINOSHROOM_CHARGING = new HashSet<>();
	private static final Map<UUID, BitSet> NAGA_VISIBLE_SEGMENTS = new HashMap<>();
	private static final Map<UUID, TrackedFallingIce> TRACKED_FALLING_ICE = new HashMap<>();
	private static final Map<UUID, TrackedProjectile> TRACKED_PROJECTILES = new HashMap<>();
	private static final Set<UUID> SEEN_LICH_MINIONS = new HashSet<>();

	private TFEnvironmentEffects() {}

	public static void register() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> UR_GHAST_RAINING.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			UR_GHAST_RAINING.clear();
			MINOSHROOM_CHARGING.clear();
			NAGA_VISIBLE_SEGMENTS.clear();
			TRACKED_FALLING_ICE.clear();
			TRACKED_PROJECTILES.clear();
			SEEN_LICH_MINIONS.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			long tick = server.getTickCount();
			Set<UUID> seenMino = new HashSet<>();
			Set<UUID> seenNaga = new HashSet<>();
			Set<UUID> seenFallingIce = new HashSet<>();
			Set<UUID> seenProjectiles = new HashSet<>();
			Set<UUID> seenMinions = new HashSet<>();
			for (ServerLevel level : server.getAllLevels()) {
				if (level.players().isEmpty()) continue;
				tickBossAndProjectileEffects(level, tick, seenMino, seenNaga, seenFallingIce, seenProjectiles, seenMinions);
				if (tick % 2 == 0) {
					tickPortalFeedback(level, tick);
				}
				if (tick % 10 == 0) {
					tickPlayerEnvironment(level, tick);
				}
			}
			MINOSHROOM_CHARGING.retainAll(seenMino);
			NAGA_VISIBLE_SEGMENTS.keySet().retainAll(seenNaga);
			SEEN_LICH_MINIONS.retainAll(seenMinions);
			flushRemovedFallingIce(seenFallingIce);
			flushRemovedProjectiles(seenProjectiles);
		});
	}

	private static void tickBossAndProjectileEffects(
		ServerLevel level,
		long tick,
		Set<UUID> seenMino,
		Set<UUID> seenNaga,
		Set<UUID> seenFallingIce,
		Set<UUID> seenProjectiles,
		Set<UUID> seenMinions
	) {
		for (Entity entity : level.getAllEntities()) {
			if (entity.isRemoved()) continue;

			if (entity instanceof Naga naga) {
				seenNaga.add(naga.getUUID());
				tickNaga(level, naga, tick);
			} else if (entity instanceof Lich lich) {
				tickLich(level, lich, tick);
			} else if (entity instanceof LichMinion minion) {
				UUID id = minion.getUUID();
				seenMinions.add(id);
				if (SEEN_LICH_MINIONS.add(id) && minion.tickCount <= 3) {
					level.sendParticles(ParticleTypes.POOF, minion.getX(), minion.getY() + 0.8D, minion.getZ(), 8, 0.35D, 0.6D, 0.35D, 0.03D);
				}
			} else if (entity instanceof Minoshroom mino) {
				seenMino.add(mino.getUUID());
				tickMinoshroom(level, mino, tick);
			} else if (entity instanceof Hydra hydra) {
				tickHydra(level, hydra);
			} else if (entity instanceof HydraMortar mortar) {
				if (mortar.fuse < 80 && tick % 3 == 0) {
					level.sendParticles(ParticleTypes.FLAME, mortar.getX(), mortar.getY() + 0.35D, mortar.getZ(), 2, 0.2D, 0.2D, 0.2D, 0.02D);
					level.sendParticles(ParticleTypes.SMOKE, mortar.getX(), mortar.getY() + 0.45D, mortar.getZ(), 1, 0.15D, 0.15D, 0.15D, 0.01D);
				}
			} else if (entity instanceof KnightPhantom knight) {
				tickKnightPhantom(level, knight, tick);
			} else if (entity instanceof UrGhast ghast) {
				tickUrGhast(level, ghast, tick);
			} else if (entity instanceof CarminiteGhastguard ghast) {
				if (ghast.isAlive() && tick % 4 == 0) {
					level.sendParticles(DustParticleOptions.REDSTONE,
						ghast.getX(), ghast.getY() + ghast.getBbHeight() * 0.5D, ghast.getZ(),
						2, ghast.getBbWidth() * 0.35D, ghast.getBbHeight() * 0.3D, ghast.getBbWidth() * 0.35D, 0.0D);
				}
			} else if (entity instanceof AlphaYeti yeti) {
				tickAlphaYeti(level, yeti, tick);
			} else if (entity instanceof SnowQueen queen) {
				tickSnowQueen(level, queen, tick);
			} else if (entity instanceof BaseIceMob iceMob) {
				tickBaseIceMob(level, iceMob, tick);
			} else if (entity instanceof IceBomb bomb) {
				tickIceBomb(level, bomb, tick);
			} else if (entity instanceof FallingIce ice) {
				UUID id = ice.getUUID();
				seenFallingIce.add(id);
				boolean hovering = ice.isNoGravity();
				TRACKED_FALLING_ICE.put(id, new TrackedFallingIce(level, ice.position(), ice.getBlockState(), hovering));
				if (hovering && tick % 2 == 0) {
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ice.getBlockState()),
						ice.getX(), ice.getY() - 3.0D, ice.getZ(), 6, 1.2D, 2.5D, 1.2D, 0.05D);
				}
			} else if (entity instanceof LichBolt bolt) {
				UUID id = bolt.getUUID();
				seenProjectiles.add(id);
				TRACKED_PROJECTILES.put(id, new TrackedProjectile(level, bolt.position(), ProjectileKind.LICH_BOLT));
				if (tick % 2 == 0) {
					var trail = ColorParticleOption.create(TFParticleType.MAGIC_EFFECT.value(), 0.37F, 0.99F, 0.89F);
					level.sendParticles(trail, bolt.getX(), bolt.getY() + 0.12D, bolt.getZ(), 2, 0.12D, 0.12D, 0.12D, 0.0D);
				}
			} else if (entity instanceof LichBomb bomb) {
				if (tick % 2 == 0) {
					level.sendParticles(ParticleTypes.FLAME, bomb.getX(), bomb.getY() + 0.12D, bomb.getZ(), 1, 0.1D, 0.1D, 0.1D, 0.01D);
					level.sendParticles(ParticleTypes.SMOKE, bomb.getX(), bomb.getY() + 0.12D, bomb.getZ(), 2, 0.12D, 0.12D, 0.12D, 0.01D);
				}
			} else if (entity instanceof ThrownWep wep) {
				UUID id = wep.getUUID();
				seenProjectiles.add(id);
				TRACKED_PROJECTILES.put(id, new TrackedProjectile(level, wep.position(), ProjectileKind.THROWN_WEP));
			} else if (entity instanceof IceSnowball snowball) {
				if (tick % 2 == 0) {
					level.sendParticles(ParticleTypes.ITEM_SNOWBALL, snowball.getX(), snowball.getY(), snowball.getZ(), 1, 0.08D, 0.08D, 0.08D, 0.01D);
				}
			}
		}
	}

	private static void tickNaga(ServerLevel level, Naga naga, long tick) {
		// 检测娜迦体节掉落瞬间，补发体节爆破爆炸粒子（上游 Naga.makePoofAt 在服务端为空操作）。
		PartEntity<?>[] rawParts = naga.twilightforest$getParts();
		if (rawParts != null) {
			BitSet prev = NAGA_VISIBLE_SEGMENTS.computeIfAbsent(naga.getUUID(), _ -> new BitSet(rawParts.length));
			for (int i = 0; i < rawParts.length; i++) {
				if (!(rawParts[i] instanceof NagaSegment seg)) continue;
				boolean visible = !seg.isInvisible();
				if (prev.get(i) && !visible) {
					level.sendParticles(ParticleTypes.EXPLOSION, seg.getX(), seg.getY() + seg.getBbHeight() * 0.5D, seg.getZ(),
						6, seg.getBbWidth() * 0.45D, seg.getBbHeight() * 0.4D, seg.getBbWidth() * 0.45D, 0.02D);
				}
				prev.set(i, visible);
			}
		}

		if (naga.isAlive()) {
			if (naga.isDazed() && tick % 2 == 0) {
				level.sendParticles(ParticleTypes.CRIT, naga.getX(), naga.getEyeY() + 0.3D, naga.getZ(),
					4, naga.getBbWidth() * 0.65D, 0.35D, naga.getBbWidth() * 0.65D, 0.05D);
			}
			if (naga.isStunlessCharging() && tick % 2 == 0) {
				level.sendParticles(ParticleTypes.ANGRY_VILLAGER, naga.getX(), naga.getEyeY() + 0.2D, naga.getZ(),
					3, naga.getBbWidth() * 0.6D, 0.45D, naga.getBbWidth() * 0.6D, 0.02D);
			}
			return;
		}

		int deathTime = naga.deathTime;
		if (deathTime >= NAGA_DEATH_ANIMATION_DURATION && tick % 2 == 0) {
			Vec3 start = naga.position().add(0.0D, naga.getBbHeight() * 0.5D, 0.0D);
			Vec3 end = Vec3.atCenterOf(EntityUtil.bossChestLocation(naga));
			Vec3 diff = end.subtract(start);
			double angle = Math.atan2(end.z - start.z, end.x - start.x) * Mth.RAD_TO_DEG + 180.0D;
			double xMul = Math.pow(Math.min(angle % 180.0D, 180.0D - (angle % 180.0D)) / 90.0D, 1.5D) * 2.0D;
			double zMod = (angle + 90.0D) % 180.0D;
			double zMul = Math.pow(Math.min(zMod, 180.0D - zMod) / 90.0D, 1.5D) * 2.0D;

			for (int p = 1; p <= 4; p++) {
				int trailTime = (deathTime - NAGA_DEATH_ANIMATION_DURATION) - p;
				if (trailTime < 0) continue;
				double factor = trailTime / (double) NAGA_DEATH_PARTICLES_DURATION;
				Vec3 pos = start.add(diff.scale(factor)).add(
					Math.sin(trailTime * Math.PI * 0.075D) * xMul,
					Math.sin(trailTime * Math.PI * 0.025D) * 0.1D,
					Math.cos(trailTime * Math.PI * 0.0625D) * zMul);
				BlockHitResult hit = level.clip(new ClipContext(pos.add(0.0D, 2.0D, 0.0D), pos.subtract(0.0D, 3.0D, 0.0D),
					ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, CollisionContext.empty()));
				Vec3 pPos = hit.getLocation().add(0.0D, 0.15D, 0.0D);
				level.sendParticles(ParticleTypes.COMPOSTER, pPos.x, pPos.y, pPos.z, 2, 0.12D, 0.05D, 0.12D, 0.0D);
			}
		}
		if (deathTime == NAGA_DEATH_ANIMATION_DURATION + NAGA_DEATH_PARTICLES_DURATION - 1) {
			level.playSound(null, naga.getX(), naga.getY(), naga.getZ(), TFSounds.NAGA_RATTLE.value(), SoundSource.HOSTILE, 2.5F, 0.25F);
			level.sendParticles(ParticleTypes.EXPLOSION, naga.getX(), naga.getY() + naga.getBbHeight() * 0.5D, naga.getZ(),
				12, naga.getBbWidth() * 0.7D, naga.getBbHeight() * 0.5D, naga.getBbWidth() * 0.7D, 0.02D);
		}
	}

	private static void tickLich(ServerLevel level, Lich lich, long tick) {
		if (!lich.isDeadOrDying()) {
			if (lich.getPhase() == 3) {
				if (tick % 2 == 0) {
					level.sendParticles(TFParticleType.ANGRY_LICH.value(),
						lich.getX(), lich.getEyeY() + 0.45D, lich.getZ(), 2, 0.4D, 0.25D, 0.4D, 0.02D);
				}
			} else if (tick % 2 == 0) {
				float angle = (lich.yBodyRot * Mth.PI) / 180.0F;
				double dx = lich.getX() + Mth.cos(angle) * 0.65D;
				double dy = lich.getY() + lich.getBbHeight() * 0.94D;
				double dz = lich.getZ() + Mth.sin(angle) * 0.65D;
				float sparkle = Mth.clamp(1.0F - (lich.getAttackCooldown() + 1.0F) / 60.0F, 0.15F, 1.0F);
				sparkle *= sparkle;
				float r = (lich.getNextAttackType() == 0 ? 0.37F : 0.99F) * sparkle;
				float g = (lich.getNextAttackType() == 0 ? 0.99F : 0.47F) * sparkle;
				float b = (lich.getNextAttackType() == 0 ? 0.89F : 0.00F) * sparkle;
				int count = Math.clamp((80 - lich.getAttackCooldown()) / 20 + 1, 1, 4);
				level.sendParticles(ColorParticleOption.create(TFParticleType.MAGIC_EFFECT.value(), r, g, b),
					dx, dy, dz, count, 0.08D, 0.08D, 0.08D, 0.0D);
			}
			return;
		}

		if (lich.isShadowClone()) return;
		int deathTime = lich.deathTime;
		if (deathTime <= 0) return;

		ItemParticleOption boneParticle = new ItemParticleOption(ParticleTypes.ITEM, new ItemStackTemplate(Items.BONE));
		if (deathTime <= Lich.DEATH_ANIMATION_POINT_A) {
			boolean done = deathTime == Lich.DEATH_ANIMATION_POINT_A;
			boolean burst = deathTime % Lich.PARTICLE_BURST_COOLDOWN == 0;
			if (done) {
				level.playSound(null, lich.getX(), lich.getY(), lich.getZ(), TFSounds.LICH_DEATH.value(), SoundSource.HOSTILE, 1.0F, lich.getVoicePitch());
				level.sendParticles(boneParticle, lich.getX(), lich.getY() + lich.getBbHeight() * 0.5D, lich.getZ(), 18, 0.45D, lich.getBbHeight() * 0.45D, 0.45D, 0.08D);
				level.sendParticles(ParticleTypes.CLOUD, lich.getX(), lich.getY() + lich.getBbHeight() * 0.5D, lich.getZ(), 14, 0.45D, lich.getBbHeight() * 0.45D, 0.45D, 0.06D);
				level.sendParticles(ParticleTypes.SMOKE, lich.getX(), lich.getY() + lich.getBbHeight() * 0.5D, lich.getZ(), 16, 0.5D, lich.getBbHeight() * 0.45D, 0.5D, 0.05D);
			} else if (burst) {
				level.playSound(null, lich.getX(), lich.getY(), lich.getZ(), TFSounds.LICH_HURT.value(), SoundSource.HOSTILE, 1.0F, lich.getVoicePitch());
				level.sendParticles(boneParticle, lich.getX(), lich.getY() + lich.getBbHeight() * 0.5D, lich.getZ(), 8, 0.35D, lich.getBbHeight() * 0.4D, 0.35D, 0.05D);
				level.sendParticles(ParticleTypes.CLOUD, lich.getX(), lich.getY() + lich.getBbHeight() * 0.5D, lich.getZ(), 5, 0.3D, lich.getBbHeight() * 0.35D, 0.3D, 0.03D);
				level.sendParticles(ParticleTypes.SMOKE, lich.getX(), lich.getY() + lich.getBbHeight() * 0.5D, lich.getZ(), 6, 0.35D, lich.getBbHeight() * 0.35D, 0.35D, 0.03D);
			} else if (tick % 2 == 0) {
				level.sendParticles(boneParticle, lich.getX(), lich.getY() + lich.getBbHeight() * 0.5D, lich.getZ(), 2, 0.3D, lich.getBbHeight() * 0.4D, 0.3D, 0.02D);
				level.sendParticles(ParticleTypes.SMOKE, lich.getX(), lich.getY() + lich.getBbHeight() * 0.5D, lich.getZ(), 2, 0.3D, lich.getBbHeight() * 0.4D, 0.3D, 0.01D);
			}
		} else if (deathTime == Lich.DEATH_ANIMATION_POINT_B) {
			level.sendParticles(ParticleTypes.CLOUD, lich.getX(), lich.getY() + 0.1D, lich.getZ(), 6, 0.35D, 0.05D, 0.35D, 0.02D);
		} else if (deathTime > Lich.DEATH_ANIMATION_POINT_C && tick % 2 == 0) {
			Vec3 start = lich.position().add(0.0D, 0.45D, 0.0D);
			Vec3 end = Vec3.atCenterOf(EntityUtil.bossChestLocation(lich));
			int deathTime2 = deathTime - Lich.DEATH_ANIMATION_POINT_C;
			double factor = (double) deathTime2 / (double) (Lich.DEATH_ANIMATION_DURATION - Lich.DEATH_ANIMATION_POINT_C);
			double powFactor = factor * factor * 2.0D;
			double expandFactor = (Math.cos((factor + 0.5D) * Math.PI * 2.0D) + 1.0D) * 0.5D;
			Vec3 particlePos = start.add(end.subtract(start).scale(Math.min(factor * 2.0D, 1.0D)));
			for (int i = 0; i < 5; i++) {
				double angle = (powFactor + i * 0.2D) * Math.PI * 2.0D;
				double x = Math.sin(angle) * expandFactor * 1.75D;
				double z = Math.cos(angle) * expandFactor * 1.75D;
				level.sendParticles(TFParticleType.OMINOUS_FLAME.value(), particlePos.x + x, particlePos.y - 0.25D, particlePos.z + z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
			}
		}

		if (deathTime > Lich.DEATH_ANIMATION_POINT_B && tick % 3 == 0) {
			level.sendParticles(ParticleTypes.SMOKE, lich.getX(), lich.getY() + 0.2D, lich.getZ(), 1, 0.12D, 0.08D, 0.12D, 0.01D);
		}
	}

	private static void tickMinoshroom(ServerLevel level, Minoshroom mino, long tick) {
		UUID id = mino.getUUID();
		boolean charging = mino.isAlive() && mino.isGroundAttackCharge();
		boolean wasCharging = MINOSHROOM_CHARGING.contains(id);
		if (charging) {
			MINOSHROOM_CHARGING.add(id);
			if (tick % 4 == 0) {
				BlockState below = level.getBlockState(mino.blockPosition().below());
				if (!below.isAir()) {
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below),
						mino.getX(), mino.getY() + 0.2D, mino.getZ(), 8, 1.2D, 0.2D, 1.2D, 0.15D);
				}
			}
		} else {
			MINOSHROOM_CHARGING.remove(id);
			if (wasCharging && mino.isAlive()) {
				// 震地重击落地瞬间：服务端同步 10x10 范围地面碎裂方块粒子。
				BlockState below = level.getBlockState(mino.blockPosition().below());
				if (!below.isAir()) {
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below),
						mino.getX(), mino.getY() + 0.35D, mino.getZ(), 45, 4.0D, 0.4D, 4.0D, 0.25D);
				}
			}
		}
	}

	private static void tickHydra(ServerLevel level, Hydra hydra) {
		if (hydra.deathTime > 0 && hydra.deathTime % 3 == 0) {
			double w = hydra.body.getBbWidth() * 0.5D;
			double h = hydra.body.getBbHeight() * 0.5D;
			double cx = hydra.getX();
			double cy = hydra.getY() + h;
			double cz = hydra.getZ();
			level.sendParticles(ParticleTypes.EXPLOSION, cx, cy, cz, 2, w * 0.9D, h * 0.8D, w * 0.9D, 0.02D);
			level.sendParticles(ParticleTypes.POOF, cx, cy, cz, 6, w * 0.9D, h * 0.8D, w * 0.9D, 0.03D);
		}
	}

	private static void tickKnightPhantom(ServerLevel level, KnightPhantom knight, long tick) {
		if (knight.isAlive()) {
			if (knight.isChargingAtPlayer() && knight.hasYetToDisappear() && tick % 2 == 0) {
				ItemStack displayStack = TFDisplay.item(
					new ItemStack(level.getRandom().nextBoolean() ? TFItems.PHANTOM_HELMET.value() : TFItems.KNIGHTMETAL_SWORD.value()),
					level.registryAccess());
				if (!displayStack.isEmpty()) {
					var itemOpt = new ItemParticleOption(ParticleTypes.ITEM, ItemStackTemplate.fromNonEmptyStack(displayStack));
					level.sendParticles(itemOpt, knight.getX(), knight.getY() + knight.getBbHeight() * 0.55D, knight.getZ(),
						3, knight.getBbWidth() * 0.45D, knight.getBbHeight() * 0.35D, knight.getBbWidth() * 0.45D, 0.04D);
				}
				level.sendParticles(ParticleTypes.SMOKE, knight.getX(), knight.getY() + knight.getBbHeight() * 0.5D, knight.getZ(),
					3, knight.getBbWidth() * 0.4D, knight.getBbHeight() * 0.35D, knight.getBbWidth() * 0.4D, 0.02D);
			}
			return;
		}

		int deathTime = knight.deathTime;
		if (deathTime <= 0) return;
		boolean allDyingDone = level.getEntitiesOfClass(KnightPhantom.class, knight.getBoundingBox().inflate(64.0D),
			phantom -> phantom.deathTime < KnightPhantom.DYING_TICKS).isEmpty();
		if (allDyingDone) {
			if (tick % 2 == 0) {
				Vec3 start = knight.position().add(0.0D, 1.0D, 0.0D);
				Vec3 end = Vec3.atCenterOf(EntityUtil.bossChestLocation(knight));
				double factor = Math.min((double) (deathTime - KnightPhantom.DYING_TICKS + 1) / (double) KNIGHT_PARTICLE_TICKS, 1.0D);
				double time = knight.tickCount + knight.getId() * 8;
				Vec3 p = start.add(end.subtract(start).scale(factor)).add(
					Math.sin(time * 0.3D) * 0.25D, Math.sin(time * 0.15D) * 0.25D, Math.cos(time * 0.35D) * 0.25D);
				level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 3, 0.15D, 0.15D, 0.15D, 0.01D);
			}
		} else if (deathTime == KnightPhantom.DYING_TICKS) {
			level.sendParticles(ParticleTypes.POOF, knight.getX(), knight.getY() + 1.0D, knight.getZ(), 10, 0.7D, 0.7D, 0.7D, 0.03D);
			level.sendParticles(ParticleTypes.SMOKE, knight.getX(), knight.getY() + 1.0D, knight.getZ(), 10, 0.7D, 0.7D, 0.7D, 0.03D);
		} else if (deathTime < KnightPhantom.DYING_TICKS && tick % 2 == 0) {
			level.sendParticles(ParticleTypes.POOF, knight.getX(), knight.getY() + 1.0D, knight.getZ(), 3, 0.45D, 0.6D, 0.45D, 0.02D);
			ItemStack displayStack = TFDisplay.item(
				new ItemStack(level.getRandom().nextBoolean() ? TFItems.PHANTOM_HELMET.value() : TFItems.KNIGHTMETAL_SWORD.value()),
				level.registryAccess());
			if (!displayStack.isEmpty()) {
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, ItemStackTemplate.fromNonEmptyStack(displayStack)),
					knight.getX(), knight.getY() + 1.0D, knight.getZ(), 2, 0.4D, 0.5D, 0.4D, 0.04D);
			}
		} else if (deathTime > KnightPhantom.DYING_TICKS && tick % 2 == 0) {
			double time = knight.tickCount + knight.getId() * 8;
			Vec3 p = knight.position().add(0.0D, 1.0D, 0.0D).add(
				Math.sin(time * 0.3D) * 0.25D, Math.sin(time * 0.15D) * 0.25D, Math.cos(time * 0.35D) * 0.25D);
			level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 3, 0.15D, 0.15D, 0.15D, 0.01D);
		}
	}

	private static void tickUrGhast(ServerLevel level, UrGhast ghast, long tick) {
		if (ghast.isAlive()) {
			if (tick % 4 == 0) {
				level.sendParticles(DustParticleOptions.REDSTONE,
					ghast.getX(), ghast.getY() + ghast.getBbHeight() * 0.5D, ghast.getZ(),
					3, ghast.getBbWidth() * 0.4D, ghast.getBbHeight() * 0.35D, ghast.getBbWidth() * 0.4D, 0.0D);
			}
			if (ghast.isInTantrum() && tick % 2 == 0) {
				level.sendParticles(TFParticleType.BOSS_TEAR.value(),
					ghast.getX(), ghast.getY() + ghast.getBbHeight() * 0.4D, ghast.getZ(),
					4, ghast.getBbWidth() * 0.35D, 0.5D, ghast.getBbWidth() * 0.35D, 0.0D);
			}
			return;
		}

		int deathTime = ghast.deathTime;
		if (deathTime <= 0 || tick % 2 != 0) return;
		int third = UrGhast.DEATH_ANIMATION_DURATION / 3;
		if (deathTime <= third) {
			double w = ghast.getBbWidth() * 0.65D;
			double h = ghast.getBbHeight() * 0.5D;
			double cy = ghast.getY() + h;
			level.sendParticles(ParticleTypes.EXPLOSION, ghast.getX(), cy, ghast.getZ(), 4, w, h, w, 0.02D);
			level.sendParticles(ParticleTypes.POOF, ghast.getX(), cy, ghast.getZ(), 6, w, h, w, 0.03D);
			level.sendParticles(DustParticleOptions.REDSTONE, ghast.getX(), cy, ghast.getZ(), 8, w, h, w, 0.0D);
		} else {
			Vec3 start = ghast.position().add(0.0D, ghast.getBbHeight() * 0.5D, 0.0D);
			Vec3 end = Vec3.atCenterOf(EntityUtil.bossChestLocation(ghast));
			int deathTime2 = deathTime - third + 1;
			double factor = (double) deathTime2 / (double) (third * 2);
			Vec3 p = start.add(end.subtract(start).scale(factor)).add(
				Math.sin(deathTime2 * Math.PI * 0.1D),
				Math.sin(deathTime2 * Math.PI * 0.05D),
				Math.cos(deathTime2 * Math.PI * 0.1125D));
			level.sendParticles(DustParticleOptions.REDSTONE, p.x, p.y, p.z, 18, 0.9D, 0.9D, 0.9D, 0.0D);
		}
	}

	private static void tickAlphaYeti(ServerLevel level, AlphaYeti yeti, long tick) {
		if (!yeti.isAlive()) return;
		if (yeti.isRampaging()) {
			if (tick % 2 == 0) {
				level.sendParticles(TFParticleType.SNOW.value(),
					yeti.getX(), yeti.getY() + yeti.getBbHeight() * 0.5D, yeti.getZ(),
					10, yeti.getBbWidth() * 0.75D, yeti.getBbHeight() * 0.45D, yeti.getBbWidth() * 0.75D, 0.06D);
			}
		} else if (yeti.isTired()) {
			if (tick % 2 == 0) {
				level.sendParticles(ParticleTypes.SPLASH,
					yeti.getX(), yeti.getY() + yeti.getBbHeight() * 0.8D, yeti.getZ(),
					8, yeti.getBbWidth() * 0.45D, 0.35D, yeti.getBbWidth() * 0.45D, 0.08D);
			}
		} else if (tick % 6 == 0) {
			level.sendParticles(TFParticleType.SNOW.value(),
				yeti.getX(), yeti.getY() + yeti.getBbHeight() * 0.5D, yeti.getZ(),
				2, yeti.getBbWidth() * 0.5D, yeti.getBbHeight() * 0.3D, yeti.getBbWidth() * 0.5D, 0.02D);
		}
	}

	private static void tickSnowQueen(ServerLevel level, SnowQueen queen, long tick) {
		if (queen.isAlive()) {
			if (tick % 4 == 0) {
				level.sendParticles(TFParticleType.SNOW_GUARDIAN.value(),
					queen.getX(), queen.getY() + 0.6D, queen.getZ(), 2, 0.8D, 0.5D, 0.8D, 0.01D);
			}
			if (queen.getCurrentPhase() == SnowQueen.Phase.DROP && tick % 2 == 0) {
				for (Entity ice : queen.iceArray) {
					if (ice != null) {
						level.sendParticles(TFParticleType.SNOW_WARNING.value(),
							ice.getX(), ice.getY() + 0.3D, ice.getZ(), 2, 0.35D, 0.35D, 0.35D, 0.01D);
					}
				}
			}
			if (queen.isBreathing() && tick % 2 == 0) {
				Vec3 look = queen.getLookAngle();
				Vec3 start = queen.position().add(look.x * 0.5D, 1.7D + look.y * 0.5D, look.z * 0.5D);
				Vec3 end = start.add(look.scale(20.0D));
				BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, queen));
				double maxDist = Math.min(20.0D, start.distanceTo(hit.getLocation()));
				int steps = Math.max(2, (int) Math.ceil(maxDist / 1.25D));
				for (int i = 1; i <= steps; i++) {
					Vec3 p = start.add(look.scale(maxDist * i / steps));
					level.sendParticles(TFParticleType.ICE_BEAM.value(), p.x, p.y, p.z, 2, 0.25D, 0.25D, 0.25D, 0.02D);
				}
			}
			return;
		}

		if (queen.deathTime > 0 && tick % 2 == 0) {
			level.sendParticles(ParticleTypes.EXPLOSION, queen.getX(), queen.getY() + queen.getBbHeight() * 0.5D, queen.getZ(),
				2, queen.getBbWidth() * 0.7D, queen.getBbHeight() * 0.45D, queen.getBbWidth() * 0.7D, 0.02D);
			level.sendParticles(ParticleTypes.POOF, queen.getX(), queen.getY() + queen.getBbHeight() * 0.5D, queen.getZ(),
				4, queen.getBbWidth() * 0.7D, queen.getBbHeight() * 0.45D, queen.getBbWidth() * 0.7D, 0.03D);
		}
	}

	private static void tickBaseIceMob(ServerLevel level, BaseIceMob iceMob, long tick) {
		if (!iceMob.isAlive()) return;
		if (tick % 6 == 0) {
			level.sendParticles(TFParticleType.SNOW_GUARDIAN.value(),
				iceMob.getX(), iceMob.getY() + iceMob.getBbHeight() * 0.5D, iceMob.getZ(),
				1, iceMob.getBbWidth() * 0.4D, iceMob.getBbHeight() * 0.35D, iceMob.getBbWidth() * 0.4D, 0.01D);
		}
		if (iceMob.isOnFire() && tick % 4 == 0) {
			level.sendParticles(ParticleTypes.CLOUD, iceMob.getX(), iceMob.getY() + iceMob.getBbHeight() * 0.5D, iceMob.getZ(), 2, 0.3D, 0.3D, 0.3D, 0.02D);
			level.sendParticles(ParticleTypes.FALLING_WATER, iceMob.getX(), iceMob.getY() + iceMob.getBbHeight() * 0.5D, iceMob.getZ(), 2, 0.3D, 0.3D, 0.3D, 0.02D);
		}
	}

	private static void tickIceBomb(ServerLevel level, IceBomb bomb, long tick) {
		if (tick % 2 != 0) return;
		if (bomb.getGravity() == 0.0D) {
			// 冰弹落地后的 5 秒寒霜伤害区域（半径约 3.5 格）。
			level.sendParticles(TFParticleType.SNOW_GUARDIAN.value(),
				bomb.getX(), bomb.getY() + 0.5D, bomb.getZ(), 12, 2.4D, 0.6D, 2.4D, 0.01D);
		} else {
			level.sendParticles(TFParticleType.SNOW_GUARDIAN.value(),
				bomb.getX(), bomb.getY() + 0.5D, bomb.getZ(), 2, 0.3D, 0.3D, 0.3D, 0.01D);
		}
	}

	private static void flushRemovedFallingIce(Set<UUID> seenFallingIce) {
		var it = TRACKED_FALLING_ICE.entrySet().iterator();
		while (it.hasNext()) {
			var entry = it.next();
			if (seenFallingIce.contains(entry.getKey())) continue;
			TrackedFallingIce info = entry.getValue();
			if (!info.wasHovering()) {
				info.level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, info.state()),
					info.pos().x, info.pos().y + 1.5D, info.pos().z, 35, 2.0D, 1.8D, 2.0D, 0.12D);
			}
			it.remove();
		}
	}

	private static void flushRemovedProjectiles(Set<UUID> seenProjectiles) {
		var it = TRACKED_PROJECTILES.entrySet().iterator();
		while (it.hasNext()) {
			var entry = it.next();
			if (seenProjectiles.contains(entry.getKey())) continue;
			TrackedProjectile info = entry.getValue();
			if (info.kind() == ProjectileKind.LICH_BOLT) {
				info.level().sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStackTemplate(Items.ENDER_PEARL)),
					info.pos().x, info.pos().y, info.pos().z, 8, 0.15D, 0.15D, 0.15D, 0.08D);
			} else if (info.kind() == ProjectileKind.THROWN_WEP) {
				info.level().sendParticles(ParticleTypes.LARGE_SMOKE,
					info.pos().x, info.pos().y, info.pos().z, 8, 0.25D, 0.25D, 0.25D, 0.03D);
			}
			it.remove();
		}
	}

	private static void tickPortalFeedback(ServerLevel level, long tick) {
		int defaultDelay = Math.max(1, level.getGameRules().get(TFGameRules.TF_PORTAL_DEFAULT_DELAY.value()));
		boolean inTwilight = level.dimension().identifier().equals(TFDimension.DIMENSION);
		for (ServerPlayer player : level.players()) {
			if (!player.isAlive() || player.isSpectator()) continue;
			TFPortalAttachment portal = player.getAttached(TFDataAttachments.TF_PORTAL_COOLDOWN);
			if (portal == null || !portal.isInsidePortal()) continue;
			int timer = portal.getPortalTimer();
			if (timer <= 2) {
				player.connection.send(new ClientboundSoundEntityPacket(
					net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.PORTAL_TRIGGER), SoundSource.AMBIENT, player, 0.35F, 0.9F + level.getRandom().nextFloat() * 0.2F, level.getRandom().nextLong()));
			}
			if (tick % 4 == 0) {
				player.connection.send(new ClientboundLevelParticlesPacket(
					ParticleTypes.PORTAL, false, false,
					player.getX(), player.getY() + 1.0, player.getZ(),
					0.6f, 0.8f, 0.6f, 0.4f, 10));
				int pct = Math.min(100, (int) Math.round(timer * 100.0 / defaultDelay));
				player.sendOverlayMessage(Component.literal((inTwilight ? "正在离开暮色森林... " : "正在进入暮色森林... ") + pct + "%"));
			}
		}
	}

	private static void tickPlayerEnvironment(ServerLevel level, long tick) {
		boolean progressionEnforced = level.getServer().getGameRules().get(TFGameRules.ENFORCED_PROGRESSION_RULE.value());
		for (ServerPlayer player : level.players()) {
			if (!player.isAlive()) continue;

			// 1. 暮色恶魂进入暴走哭泣阶段（isInTantrum）时的区域暴雨氛围同步
			boolean nearTantrumGhast = !level.getEntitiesOfClass(UrGhast.class, new AABB(player.blockPosition()).inflate(96.0),
				ghast -> ghast.isAlive() && ghast.isInTantrum()).isEmpty();
			UUID uuid = player.getUUID();
			if (nearTantrumGhast) {
				if (UR_GHAST_RAINING.add(uuid) || tick % 40 == 0) {
					player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.START_RAINING, 0.0F));
					player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, 1.0F));
				}
			} else if (UR_GHAST_RAINING.remove(uuid)) {
				float realRain = level.getRainLevel(1.0F);
				player.connection.send(new ClientboundGameEventPacket(realRain > 0.0F ? ClientboundGameEventPacket.START_RAINING : ClientboundGameEventPacket.STOP_RAINING, 0.0F));
				player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, realRain));
			}

			// 2. 进度锁区生物群系的环境粒子警示
			if (progressionEnforced && !player.isCreative() && !player.isSpectator()) {
				var biomeHolder = level.getBiome(player.blockPosition());
				if (!Restriction.isBiomeSafeFor(biomeHolder.value(), player)) {
					ParticleOptions hazard = lockedBiomeParticle(biomeHolder.unwrapKey().orElse(null));
					player.connection.send(new ClientboundLevelParticlesPacket(
						hazard, false, false,
						player.getX(), player.getY() + 2.5, player.getZ(),
						6.0f, 2.5f, 6.0f, 0.02f, 18));
				}
			}
		}
	}

	private static ParticleOptions lockedBiomeParticle(ResourceKey<Biome> biomeKey) {
		if (biomeKey == null) return ParticleTypes.ASH;
		if (biomeKey.equals(TFBiomes.FIRE_SWAMP)) return ParticleTypes.FLAME;
		if (biomeKey.equals(TFBiomes.SNOWY_FOREST) || biomeKey.equals(TFBiomes.GLACIER)) return ParticleTypes.SNOWFLAKE;
		if (biomeKey.equals(TFBiomes.HIGHLANDS) || biomeKey.equals(TFBiomes.THORNLANDS) || biomeKey.equals(TFBiomes.FINAL_PLATEAU)) return ParticleTypes.RAIN;
		if (biomeKey.equals(TFBiomes.SWAMP)) return ParticleTypes.MYCELIUM;
		return ParticleTypes.ASH;
	}

	private record TrackedFallingIce(ServerLevel level, Vec3 pos, BlockState state, boolean wasHovering) {}

	private enum ProjectileKind { LICH_BOLT, THROWN_WEP }

	private record TrackedProjectile(ServerLevel level, Vec3 pos, ProjectileKind kind) {}
}
