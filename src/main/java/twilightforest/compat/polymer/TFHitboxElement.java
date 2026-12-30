package twilightforest.compat.polymer;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.data.EntityData;
import eu.pb4.polymer.virtualentity.api.elements.GenericEntityElement;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Consumer;

/**
 * 基于隐形静默 {@link EntityTypes#BAT} 的无阻塞可缩放虚拟碰撞箱：
 * <ul>
 *   <li>客户端 {@code Bat.interact()} 返回 {@code PASS}，瞄准 Boss/多部件/弹丸时绝不阻断举盾、拉弓、吃药或使用权杖</li>
 *   <li>{@code Bat.isPushable() == false} 且 {@code AmbientCreature.canBeLeashed() == false}，不推挤玩家、不可拴绳、隐身无阴影</li>
 *   <li>通过 {@link Attributes#SCALE} 精确缩放并转发攻击/右键交互给真实实体或部件，失活时直接移出 Holder 杜绝残影</li>
 * </ul>
 */
public final class TFHitboxElement extends GenericEntityElement {
	static final float BAT_BASE_WIDTH = 0.5f;
	static final float BAT_BASE_HEIGHT = 0.9f;

	private float scale = 1.0f;
	private boolean attached;

	public TFHitboxElement(InteractionHandler handler) {
		this.setInteractionHandler(handler);
		this.syncedData.set(EntityData.FLAGS, (byte) (1 << EntityData.INVISIBLE_FLAG_INDEX));
		this.syncedData.set(EntityData.SILENT, true);
		this.syncedData.set(EntityData.NO_GRAVITY, true);
	}

	public static TFHitboxElement redirect(Entity target) {
		return new TFHitboxElement(InteractionHandler.redirect(target));
	}

	@Override
	protected EntityType<? extends Entity> getEntityType() {
		return EntityTypes.BAT;
	}

	public static float computeScale(double width, double height) {
		if (width <= 0.0D || height <= 0.0D) return 0.0625f;
		double scale = Math.sqrt((width / BAT_BASE_WIDTH) * (height / BAT_BASE_HEIGHT));
		return (float) Math.clamp(scale, 0.0625D, 16.0D);
	}

	public float getScale() {
		return this.scale;
	}

	public void setActive(ElementHolder holder, boolean active) {
		if (active && !this.attached) {
			holder.addElement(this);
			this.attached = true;
		} else if (!active && this.attached) {
			holder.removeElement(this);
			this.attached = false;
		}
	}

	public void updateBox(double width, double height, Vec3 baseOffset, boolean centerVertically) {
		float nextScale = computeScale(width, height);
		double scaledHeight = BAT_BASE_HEIGHT * nextScale;
		double yOffset = centerVertically ? (height - scaledHeight) * 0.5D : 0.0D;
		this.setOffset(baseOffset.add(0.0D, yOffset, 0.0D));
		if (Math.abs(nextScale - this.scale) > 0.02f) {
			this.scale = nextScale;
			if (this.attached && this.getHolder() != null) {
				this.getHolder().sendPacket(scalePacket());
			}
		}
	}

	@Override
	public void startWatching(ServerPlayer player, Consumer<Packet<ClientGamePacketListener>> packetConsumer) {
		super.startWatching(player, packetConsumer);
		if (this.elementVisiblityPredicate.test(player)) {
			packetConsumer.accept(scalePacket());
		}
	}

	private ClientboundUpdateAttributesPacket scalePacket() {
		AttributeInstance instance = new AttributeInstance(Attributes.SCALE, _ -> {});
		instance.setBaseValue(this.scale);
		return new ClientboundUpdateAttributesPacket(this.getEntityId(), List.of(instance));
	}
}
