package twilightforest.compat.polymer;

import eu.pb4.polymer.core.api.entity.PolymerEntity;
import eu.pb4.polymer.core.api.entity.PolymerEntityUtils;
import eu.pb4.polymer.virtualentity.api.attachment.EntityAttachment;
import eu.pb4.polymer.virtualentity.api.data.EntityData;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.jetbrains.annotations.Nullable;
import twilightforest.TFCommon;
import twilightforest.entity.IHostileMount;

import java.util.List;
import java.util.Set;

/**
 * 所有 Twilight Forest 实体的统一 Polymer 覆盖层。
 */
public final class TFEntityOverlay implements PolymerEntity {
	private final Entity entity;
	@Nullable
	private EntityAttachment partAttachment;

	private TFEntityOverlay(Entity entity) {
		this.entity = entity;
	}

	public static void registerAll() {
		int count = 0;
		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			var id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
			if (id == null || !id.getNamespace().equals(TFCommon.ID)) {
				continue;
			}
			if (TFBossModels.mode(id.getPath()).equals("missing")) throw new IllegalStateException("实体缺少原版渲染目录：" + id);
			register(type);
			count++;
		}
		// 原版载体只附加实体行为，不能标记成服务端专用注册项，否则会移动其他原版实体的网络编号。
		PolymerEntityUtils.registerPolymerEntityConstructor(EntityTypes.PALE_OAK_BOAT, TFEntityOverlay::new);
		PolymerEntityUtils.registerPolymerEntityConstructor(EntityTypes.PALE_OAK_CHEST_BOAT, TFEntityOverlay::new);
		TFCommon.LOGGER.info("已注册 {} 种实体的原版表现", count);
	}

	private static <T extends Entity> void register(EntityType<T> type) {
		PolymerEntityUtils.registerOverlay(type, TFEntityOverlay::new);
	}

	private boolean customVisual() {
		return TFBossModels.custom(this.entity) || TFProjectileVisual.supports(this.entity) || TFMovingBlockVisual.supports(this.entity)
			|| this.entity instanceof twilightforest.entity.boss.PlateauBoss
			|| this.entity instanceof twilightforest.entity.MagicPainting;
	}

	private boolean usesScaledBatMount() {
		return this.entity instanceof IHostileMount;
	}

	@Override
	public EntityType<?> getPolymerEntityType(PacketContext context) {
		if (this.usesScaledBatMount()) return EntityTypes.BAT;
		return this.customVisual() ? EntityTypes.ARMOR_STAND : TFEntityMappings.map(this.entity);
	}

	@Override
	public void modifyRawTrackedData(List<SynchedEntityData.DataValue<?>> data, ServerPlayer player, boolean initial) {
		// Twilight Forest 的自定义元数据都定义在原版基类索引之后。
		// 非生物实体只保留 Entity 的 0..7，避免与替身实体的自定义索引语义冲突。
		Class<? extends Entity> base = this.entity instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat ? net.minecraft.world.entity.vehicle.boat.AbstractBoat.class
			: this.entity instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow ? net.minecraft.world.entity.projectile.arrow.AbstractArrow.class
			: this.entity instanceof LivingEntity ? LivingEntity.class : Entity.class;
		data.removeIf(value -> !TFEntityDataLayout.ids(base).contains(value.id()));
		if (this.customVisual()) {
			byte flags = (byte) 0x20;
			for (var value : data) if (value.id() == 0 && value.value() instanceof Byte b) flags = (byte) (b | 0x20);
			data.removeIf(value -> value.id() == 0);
			data.add(new SynchedEntityData.DataValue<>(0, EntityDataSerializers.BYTE, flags));
			if (this.usesScaledBatMount()) {
				// 敌对抓人坐骑（雪怪首领/雪怪）使用按高度缩放的隐形静默蝙蝠载体，确保玩家被举过头顶而非卡进腹部。
				data.removeIf(value -> value.id() == EntityData.SILENT.id());
				data.add(new SynchedEntityData.DataValue<>(EntityData.SILENT.id(), EntityDataSerializers.BOOLEAN, true));
			} else {
				// 其余自定义外观替身盔甲架必须设为 MARKER，彻底消除 0.5x1.975 幽灵碰撞箱挡刀、吞伤害与遮挡右键。
				data.removeIf(value -> value.id() == ArmorStand.DATA_CLIENT_FLAGS.id());
				data.add(new SynchedEntityData.DataValue<>(ArmorStand.DATA_CLIENT_FLAGS.id(), EntityDataSerializers.BYTE,
					(byte) (ArmorStand.CLIENT_FLAG_MARKER | ArmorStand.CLIENT_FLAG_NO_BASEPLATE)));
			}
		}
	}

	@Override
	public java.util.List<com.mojang.datafixers.util.Pair<net.minecraft.world.entity.EquipmentSlot, net.minecraft.world.item.ItemStack>> getPolymerVisibleEquipment(
		java.util.List<com.mojang.datafixers.util.Pair<net.minecraft.world.entity.EquipmentSlot, net.minecraft.world.item.ItemStack>> items, ServerPlayer player) {
		return this.customVisual() ? java.util.List.of() : items;
	}

	@Override
	public void modifyRawEntityAttributeData(List<ClientboundUpdateAttributesPacket.AttributeSnapshot> data, ServerPlayer player, boolean initial) {
		data.removeIf(snapshot -> PolymerEntityUtils.isPolymerAttribute(snapshot.attribute()));
		if (this.usesScaledBatMount()) {
			data.removeIf(snapshot -> snapshot.attribute().equals(Attributes.SCALE));
			double mountScale = Math.clamp(this.entity.getBbHeight() / (double) TFHitboxElement.BAT_BASE_HEIGHT, 0.0625D, 16.0D);
			data.add(new ClientboundUpdateAttributesPacket.AttributeSnapshot(Attributes.SCALE, mountScale, List.of()));
		}
	}

	@Override
	public void onEntityTrackerTick(Set<ServerPlayerConnection> listeners) {
		if (this.entity.isRemoved()) {
			if (this.partAttachment != null) {
				this.partAttachment.destroy();
				this.partAttachment = null;
			}
			return;
		}
		if (this.partAttachment == null && (TFBossModels.custom(this.entity) || TFProjectileVisual.supports(this.entity) || TFMovingBlockVisual.supports(this.entity) || TFBoatVisual.supports(this.entity)
			|| this.entity instanceof twilightforest.entity.MagicPainting || this.entity.twilightforest$isMultipartEntity())) {
			TFPartHolder holder = new TFPartHolder(this.entity);
			if (!holder.isEmpty()) {
				this.partAttachment = EntityAttachment.ofTicking(holder, this.entity);
			}
		}
	}
}
