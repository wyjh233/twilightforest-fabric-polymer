package twilightforest.compat.polymer;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement;
import eu.pb4.polymer.virtualentity.api.elements.InteractionElement;
import eu.pb4.polymer.virtualentity.api.elements.TextDisplayElement;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import twilightforest.TFCommon;
import twilightforest.entity.IHostileMount;
import twilightforest.entity.TFPart;
import twilightforest.entity.boss.HydraHead;
import twilightforest.entity.boss.HydraNeck;
import twilightforest.entity.boss.KnightPhantom;
import twilightforest.entity.boss.SnowQueenIceShield;
import twilightforest.entity.boss.UrGhast;
import twilightforest.fabric.util.PartEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * 把 Twilight Forest 的服务器端多部件与自定义外观实体暴露成原版客户端可见、可交互的虚拟实体。
 *
 * <p>战斗与投射物碰撞箱使用基于隐形静默蝙蝠的 {@link TFHitboxElement}，既转发攻击/右键交互给真实实体或部件，
 * 又保证瞄准 Boss 或部件时绝不吞噬举盾、拉弓、吃药等右键物品动作；魔法画保留矩形 {@link InteractionElement}。</p>
 */
public final class TFPartHolder extends ElementHolder {
	private final Entity parent;
	private final List<PartElements> parts = new ArrayList<>();
	private final List<TFBossVisual> models = new ArrayList<>();
	private InteractionElement paintingHitbox;
	private TFHitboxElement bodyHitbox;
	private TFProjectileVisual projectile;
	private TFMovingBlockVisual movingBlock;
	private TFBoatVisual boat;
	private TFMagicPaintingVisual magicPainting;

	public TFPartHolder(Entity parent) {
		this.parent = parent;
		if (parent instanceof twilightforest.entity.MagicPainting painting) {
			this.magicPainting = new TFMagicPaintingVisual(this, painting);
			if (parent.isPickable()) {
				this.paintingHitbox = InteractionElement.redirect(parent);
				this.addElement(this.paintingHitbox);
			}
		}
		if (TFProjectileVisual.supports(parent)) {
			this.projectile = new TFProjectileVisual(this, parent);
			if (parent.isPickable() && this.bodyHitbox == null) {
				this.bodyHitbox = TFHitboxElement.redirect(parent);
			}
		}
		if (TFBoatVisual.supports(parent)) this.boat = new TFBoatVisual(this, (net.minecraft.world.entity.vehicle.boat.AbstractBoat) parent);
		if (TFMovingBlockVisual.supports(parent)) this.movingBlock = new TFMovingBlockVisual(this, parent);
		if (TFBossModels.custom(parent)) {
			this.models.add(new TFBossVisual(this, parent, parent));
			if (parent instanceof twilightforest.entity.passive.Bighorn) {
				this.models.add(new TFBossVisual(this, parent, parent, "bighorn_wool"));
			}
			if (parent instanceof KnightPhantom) {
				this.models.add(new TFBossVisual(this, parent, parent, "knight_phantom_armor"));
			}
			if (parent instanceof twilightforest.entity.boss.Lich) {
				this.models.add(new TFBossVisual(this, parent, parent, "lich_eyes"));
			}
			if (parent instanceof twilightforest.entity.passive.QuestRam) {
				this.models.add(new TFBossVisual(this, parent, parent, "quest_ram_lines"));
			}
			if (parent instanceof twilightforest.entity.monster.MazeSlime) {
				this.models.add(new TFBossVisual(this, parent, parent, "maze_slime_outer"));
			}
			if (parent instanceof twilightforest.entity.monster.SlimeBeetle) {
				this.models.add(new TFBossVisual(this, parent, parent, "slime_beetle_tail"));
			}
			// 敌对抓人坐骑自身已映射为等高缩放 Bat 载体，不需要重复叠加 bodyHitbox。
			if (parent.isPickable() && !(parent instanceof IHostileMount) && this.bodyHitbox == null) {
				this.bodyHitbox = TFHitboxElement.redirect(parent);
			}
		}
		if (this.bodyHitbox != null) {
			updateBodyHitbox();
		}
		if (!parent.twilightforest$isMultipartEntity()) {
			return;
		}
		PartEntity<?>[] rawParts = parent.twilightforest$getParts();
		if (rawParts == null) {
			return;
		}
		for (PartEntity<?> rawPart : rawParts) {
			if (!(rawPart instanceof TFPart<?> part)) {
				continue;
			}
			boolean custom = TFBossModels.custom(part);
			if (custom) this.models.add(new TFBossVisual(this, part, parent));
			BlockDisplayElement display = part instanceof SnowQueenIceShield
				? new BlockDisplayElement(Blocks.PACKED_ICE.defaultBlockState()) : null;
			if (display != null) {
				display.setViewRange(2);
				display.setInterpolationDuration(1);
				display.setTeleportDuration(1);
				this.addElement(display);
			}
			TFHitboxElement hitbox = part.isPickable() ? TFHitboxElement.redirect(part) : null;
			TextDisplayElement nameTag = part instanceof HydraHead ? createHeadNameTag() : null;
			PartElements entry = new PartElements(part, display, hitbox, nameTag);
			this.parts.add(entry);
			updatePart(entry, parent.position());
		}
		TFCommon.LOGGER.debug("已将 {} 个虚拟部件附加到 {}", this.parts.size(), parent.getType());
	}

	private TextDisplayElement createHeadNameTag() {
		TextDisplayElement text = new TextDisplayElement();
		text.setBillboardMode(Display.BillboardConstraints.CENTER);
		text.setTeleportDuration(1);
		text.setViewRange(2);
		return text;
	}

	public boolean isEmpty() {
		return this.parts.isEmpty() && this.models.isEmpty() && this.projectile == null
			&& this.movingBlock == null && this.boat == null && this.magicPainting == null;
	}

	private boolean isParentCombatActive() {
		if (this.parent.isRemoved() || this.parent.isInvisible() || !this.parent.isPickable()) return false;
		if (this.parent instanceof KnightPhantom knight && !knight.hasYetToDisappear()) return false;
		if (this.parent instanceof LivingEntity living && living.deathTime > 0) return false;
		return true;
	}

	private void updateBodyHitbox() {
		boolean active = isParentCombatActive();
		if (active) {
			float pick = Math.max(0.0f, this.parent.getPickRadius());
			double w = this.parent.getBbWidth() + pick * 2.0D;
			double h = this.parent.getBbHeight() + pick * 2.0D;
			boolean centerVertically = pick > 0.0f || this.parent instanceof Projectile || this.parent instanceof UrGhast;
			Vec3 offset = pick > 0.0f ? new Vec3(0.0D, -pick, 0.0D) : Vec3.ZERO;
			this.bodyHitbox.updateBox(w, h, offset, centerVertically);
		}
		this.bodyHitbox.setActive(this, active);
	}

	private void updatePart(PartElements entries, Vec3 parentPos) {
		TFPart<?> part = entries.part();
		Vec3 relative = part.position().subtract(parentPos);
		boolean parentAlive = !this.parent.isRemoved() && (!(this.parent instanceof LivingEntity l) || l.deathTime <= 0);
		boolean partVisible = !part.isInvisible() && !this.parent.isRemoved();
		if (part instanceof HydraHead head) partVisible &= head.isActive();
		if (part instanceof HydraNeck neck) partVisible &= neck.isActive();
		if (part instanceof SnowQueenIceShield) partVisible &= parentAlive && !this.parent.isInvisible();

		if (entries.display() != null) {
			entries.display().setBlockState(partVisible ? Blocks.PACKED_ICE.defaultBlockState() : Blocks.AIR.defaultBlockState());
			entries.display().setOffset(relative.add(-.5, -.5, -.5));
		}
		if (entries.hitbox() != null) {
			boolean hitboxActive = partVisible && part.isPickable() && parentAlive && part.getBbWidth() > 0.0f && part.getBbHeight() > 0.0f;
			if (hitboxActive) {
				entries.hitbox().updateBox(part.getBbWidth(), part.getBbHeight(), relative, true);
			}
			entries.hitbox().setActive(this, hitboxActive);
		}
		if (entries.nameTag() != null && part instanceof HydraHead head) {
			Component customName = head.getCustomName();
			boolean showName = partVisible && customName != null && !customName.getString().isEmpty();
			if (showName) {
				entries.nameTag().setText(customName);
				entries.nameTag().setOffset(relative.add(0.0D, part.getBbHeight() + 0.5D, 0.0D));
				if (entries.nameTag().getHolder() == null) this.addElement(entries.nameTag());
			} else if (entries.nameTag().getHolder() != null) {
				this.removeElement(entries.nameTag());
			}
		}
	}

	@Override
	protected void onTick() {
		Vec3 parentPos = this.parent.position();
		this.models.forEach(TFBossVisual::update);
		if (this.projectile != null) this.projectile.update();
		if (this.movingBlock != null) this.movingBlock.update();
		if (this.boat != null) this.boat.update();
		if (this.magicPainting != null) this.magicPainting.update();
		if (this.paintingHitbox != null) {
			var box = this.parent.getBoundingBox();
			this.paintingHitbox.setOffset(new Vec3(box.getCenter().x - parentPos.x, box.minY - parentPos.y, box.getCenter().z - parentPos.z));
			this.paintingHitbox.setSize((float) Math.max(box.getXsize(), box.getZsize()), (float) box.getYsize());
		}
		if (this.bodyHitbox != null) {
			updateBodyHitbox();
		}
		for (PartElements entries : this.parts) {
			updatePart(entries, parentPos);
		}
	}

	@Override
	public void destroy() {
		super.destroy();
		this.parts.clear();
		this.models.clear();
	}

	private record PartElements(TFPart<?> part, BlockDisplayElement display, TFHitboxElement hitbox, TextDisplayElement nameTag) {
	}
}
