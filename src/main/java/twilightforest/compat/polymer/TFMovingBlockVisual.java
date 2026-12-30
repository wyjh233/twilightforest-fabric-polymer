package twilightforest.compat.polymer;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import twilightforest.entity.SlideBlock;
import twilightforest.entity.projectile.FallingIce;
import twilightforest.entity.projectile.IceBomb;
import twilightforest.entity.projectile.ThrownBlock;

/** 移动方块使用实体携带的真实方块状态，与地面上的同一方块共用资源。 */
final class TFMovingBlockVisual {
	private final Entity entity;
	private final BlockDisplayElement block = new BlockDisplayElement();
	private final ItemDisplayElement item = new ItemDisplayElement();

	static boolean supports(Entity entity) {
		return entity instanceof FallingIce || entity instanceof IceBomb || entity instanceof ThrownBlock || entity instanceof SlideBlock;
	}

	TFMovingBlockVisual(ElementHolder holder, Entity entity) {
		this.entity = entity;
		this.block.setInterpolationDuration(1);
		this.block.setTeleportDuration(1);
		this.item.setItemDisplayContext(ItemDisplayContext.FIXED);
		this.item.setInterpolationDuration(1);
		this.item.setTeleportDuration(1);
		holder.addElement(this.block);
		holder.addElement(this.item);
		this.update();
	}

	void update() {
		BlockState state = switch (this.entity) {
			case FallingIce ice -> ice.getBlockState();
			case IceBomb ice -> ice.getBlockState();
			case ThrownBlock thrown -> thrown.getBlockState();
			case SlideBlock slider -> slider.getBlockState();
			default -> throw new IllegalArgumentException("不支持的移动方块：" + this.entity.getType());
		};
		boolean visible = !this.entity.isInvisible() && !this.entity.isRemoved()
			&& (this.entity instanceof SlideBlock || state != this.entity.level().getBlockState(this.entity.blockPosition()));
		Matrix4f center = new Matrix4f().translation(0, .5f, 0);
		if (this.entity instanceof SlideBlock && state.hasProperty(RotatedPillarBlock.AXIS)) {
			float angle = (float) Math.toRadians(this.entity.tickCount * 60f);
			switch (state.getValue(RotatedPillarBlock.AXIS)) {
				case X -> center.rotateX(angle);
				case Y -> center.rotateY(angle);
				case Z -> center.rotateZ(angle);
			}
		}
		boolean itemModel = TFBlockOverlay.INSTANCE.displayModel(state) != null;
		this.block.setBlockState(visible && !itemModel ? state : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
		this.item.setItem(visible && itemModel ? TFBlockVisual.stack((ServerLevel) this.entity.level(), this.entity.blockPosition(), state) : ItemStack.EMPTY);
		TFDisplay.transform(this.block, new Matrix4f(center).translate(-.5f, -.5f, -.5f));
		TFDisplay.transform(this.item, center.rotateY((float) Math.PI));
	}
}
