package twilightforest.compat.polymer;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Brightness;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import twilightforest.entity.RovingCube;
import twilightforest.entity.TFPart;
import twilightforest.entity.boss.*;
import twilightforest.entity.monster.*;
import twilightforest.entity.passive.*;
import twilightforest.entity.projectile.ChainBlock;
import twilightforest.entity.projectile.CubeOfAnnihilation;
import twilightforest.init.TFEquipmentAssets;
import twilightforest.item.ArcticArmorItem;

import java.util.*;

/** 每条骨骼使用原模型导出的几何和 UV，由服务端发送插值姿态。 */
public final class TFBossVisual {
	private static final float PI = (float) Math.PI;
	private static final int[] RAM_COLORS = {0, 8, 7, 15, 14, 1, 4, 5, 13, 3, 9, 11, 10, 2, 6, 12};
	private final Entity entity;
	private final String fixedModel;
	private final Entity anchor;
	private final ElementHolder holder;
	private TFBossModels.Model model;
	private ItemDisplayElement[] displays;
	private Matrix4f[] matrices;
	private final ItemDisplayElement mainHand, offHand;
	private final TFShieldVisual shields;
	private final List<BlockDisplayElement> minoshroomMushrooms;
	private final Map<String, ItemDisplayElement> mobArmorDisplays;
	private final List<ItemDisplayElement> chainLinks;
	private String variant;
	private double lastX, lastZ;
	private float walk, minoshroomCharge, nagaRed;

	public TFBossVisual(ElementHolder holder, Entity entity, Entity anchor) {
		this(holder, entity, anchor, null);
	}

	public TFBossVisual(ElementHolder holder, Entity entity, Entity anchor, String fixedModel) {
		this.fixedModel = fixedModel;
		this.entity = entity;
		this.anchor = anchor;
		this.holder = holder;
		this.variant = fixedModel != null ? TFBossModels.layer(entity, fixedModel) : TFBossModels.key(entity);
		this.model = TFBossModels.get(this.variant);
		this.displays = new ItemDisplayElement[this.model.bones().size()];
		this.matrices = new Matrix4f[this.displays.length];
		for (int i = 0; i < this.displays.length; i++) {
			this.matrices[i] = new Matrix4f();
			if (this.model.bones().get(i).model() != null) {
				this.displays[i] = display(holder);
				if (this.model.bones().get(i).fullBright()) this.displays[i].setBrightness(new Brightness(15, 15));
			}
		}
		this.mainHand = entity instanceof LivingEntity && fixedModel == null ? display(holder) : null;
		this.offHand = entity instanceof LivingEntity && fixedModel == null ? display(holder) : null;
		this.shields = entity instanceof Lich lich && fixedModel == null ? new TFShieldVisual(holder, lich) : null;
		if (entity instanceof Minoshroom && fixedModel == null) {
			this.minoshroomMushrooms = new ArrayList<>(3);
			for (int i = 0; i < 3; i++) {
				BlockDisplayElement shroom = new BlockDisplayElement(Blocks.BROWN_MUSHROOM.defaultBlockState());
				shroom.setInterpolationDuration(1);
				shroom.setTeleportDuration(1);
				shroom.setViewRange(4);
				holder.addElement(shroom);
				this.minoshroomMushrooms.add(shroom);
			}
		} else {
			this.minoshroomMushrooms = null;
		}
		this.mobArmorDisplays = fixedModel == null && supportsMobArmor(entity) ? new HashMap<>() : null;
		this.chainLinks = fixedModel == null && (entity instanceof ChainBlock || entity instanceof BlockChainGoblin) ? new ArrayList<>() : null;
		this.lastX = entity.getX();
		this.lastZ = entity.getZ();
		this.update();
	}

	private static boolean supportsMobArmor(Entity entity) {
		return entity instanceof SnowGuardian
			|| entity instanceof ArmoredGiant
			|| entity instanceof GiantMiner
			|| entity instanceof Redcap
			|| entity instanceof RisingZombie
			|| entity instanceof LichMinion
			|| entity instanceof LoyalZombie
			|| entity instanceof SkeletonDruid
			|| entity instanceof Minotaur
			|| entity instanceof Kobold;
	}

	static ItemDisplayElement display(ElementHolder holder) {
		ItemDisplayElement display = new ItemDisplayElement();
		display.setItemDisplayContext(ItemDisplayContext.NONE);
		display.setInterpolationDuration(1);
		display.setTeleportDuration(1);
		display.setViewRange(4);
		holder.addElement(display);
		return display;
	}

	public void update() {
		this.variant = this.fixedModel != null ? TFBossModels.layer(this.entity, this.fixedModel) : TFBossModels.key(this.entity);
		TFBossModels.Model nextModel = TFBossModels.get(this.variant);
		if (nextModel != this.model) {
			boolean sameLayout = nextModel.bones().size() == this.model.bones().size();
			for (int i = 0; sameLayout && i < this.displays.length; i++) sameLayout = this.model.bones().get(i).name().equals(nextModel.bones().get(i).name())
				&& (this.model.bones().get(i).model() == null) == (nextModel.bones().get(i).model() == null);
			this.model = nextModel;
			if (!sameLayout) {
				for (var display : this.displays) if (display != null) this.holder.removeElement(display);
				this.displays = new ItemDisplayElement[nextModel.bones().size()]; this.matrices = new Matrix4f[this.displays.length];
				for (int i = 0; i < this.displays.length; i++) {
					this.matrices[i] = new Matrix4f();
					if (nextModel.bones().get(i).model() != null) {
						this.displays[i] = display(this.holder);
						if (nextModel.bones().get(i).fullBright()) this.displays[i].setBrightness(new Brightness(15, 15));
					}
				}
			}
		}
		LivingEntity living = this.entity instanceof LivingEntity l ? l : null;
		boolean visible = !this.entity.isInvisible() && !this.entity.isRemoved();
		if (this.entity instanceof HydraHead head) visible &= head.isActive();
		if (this.entity instanceof HydraNeck neck) visible &= neck.isActive();
		if (this.entity instanceof KnightPhantom knight) visible &= knight.hasYetToDisappear();
		if (this.entity instanceof UrGhast ghast) visible &= ghast.deathTime <= UrGhast.DEATH_ANIMATION_DURATION / 3;
		if (this.entity instanceof twilightforest.entity.passive.Bighorn sheep && "bighorn_wool".equals(this.fixedModel)) visible &= !sheep.isSheared();
		if (this.entity instanceof Lich lich && "lich_eyes".equals(this.fixedModel)) visible &= lich.isShadowClone();
		boolean handsVisible = visible;
		if (this.entity instanceof KnightPhantom knight && this.fixedModel == null) visible &= knight.isChargingAtPlayer();
		float speed = (float) Math.min(1, Math.hypot(this.entity.getX() - this.lastX, this.entity.getZ() - this.lastZ) * 4);
		if (this.entity instanceof AlphaYeti yeti && yeti.isRampaging()) speed = Math.min(1.0f, speed + 0.6f);
		if (this.entity instanceof twilightforest.entity.ITFCharger charger && charger.isCharging()) speed = Math.max(speed, 1.0f);
		this.walk += speed;
		this.lastX = this.entity.getX();
		this.lastZ = this.entity.getZ();
		if (this.entity instanceof Minoshroom mino) {
			this.minoshroomCharge = mino.isGroundAttackCharge()
				? Math.min(1, this.minoshroomCharge + 1f / Math.max(1, mino.getGroundAttackChargeDuration()))
				: Math.max(0, this.minoshroomCharge - 1f / 6);
		}
		if (this.entity instanceof Naga naga) this.nagaRed = naga.isStunlessCharging() ? Math.min(.65f, this.nagaRed + .01f) : Math.max(0, this.nagaRed - .1f);
		LivingEntity hurtSource = living;
		boolean partHurt = false;
		if (this.entity instanceof TFPart<?> part) {
			partHurt = part.hurtTime > 0 || part.deathTime > 0;
			if (part.getParent() instanceof LivingEntity parent) hurtSource = parent;
		}
		int tint = partHurt || (hurtSource != null && (hurtSource.hurtTime > 0 || hurtSource.deathTime > 0)) ? 0xFFFF5555 : 0xFFFFFFFF;
		if (this.nagaRed > 0 && tint == -1) tint = 0xFFFF0000 | (int) ((1 - this.nagaRed) * 255) * 0x101;
		if (this.entity instanceof Lich lich && lich.isShadowClone()) tint = multiplyColor(tint, 0xFF555555);
		if (this.entity instanceof twilightforest.entity.monster.LichMinion) tint = multiplyColor(tint, 0xFF80FF80);
		Vec3 partOffset = this.entity != this.anchor ? this.entity.position().subtract(this.anchor.position()) : Vec3.ZERO;
		Matrix4f base = this.base(living);
		for (int i = 0; i < this.displays.length; i++) {
			TFBossModels.Bone bone = this.model.bones().get(i);
			float[] position = bone.position().clone(), rotation = bone.rotation().clone(), scale = bone.scale();
			String name = bone.name().substring(bone.name().lastIndexOf('/') + 1);
			this.animate(name, position, rotation, living, speed);
			Matrix4f matrix = this.matrices[i].set(bone.parent() < 0 ? base : this.matrices[bone.parent()]);
			matrix.translate(position[0] / 16, position[1] / 16, position[2] / 16)
				.rotateZYX(rotation[2], rotation[1], rotation[0]).scale(scale[0], scale[1], scale[2]);
			ItemDisplayElement display = this.displays[i];
			if (display != null) {
				boolean showBone = visible;
				int color = tint;
				if (this.entity instanceof twilightforest.entity.passive.Bighorn sheep) {
					if (sheep.isBaby() && name.endsWith("_horn")) showBone = false;
					if ("bighorn_wool".equals(this.fixedModel)) color = multiplyColor(tint, sheep.getColor().getTextureDiffuseColor());
				}
				if (this.entity instanceof Lich lich) {
					if (lich.isShadowClone() && (name.equals("cloak") || name.equals("collar"))) showBone = false;
					if (lich.deathTime > Lich.DEATH_ANIMATION_POINT_A && !name.equals("hat")) showBone = false;
				}
				if (this.entity instanceof KnightPhantom && this.fixedModel != null) {
					EquipmentSlot slot = bone.name().startsWith("root/head") ? EquipmentSlot.HEAD : EquipmentSlot.CHEST;
					showBone &= !living.getItemBySlot(slot).isEmpty();
				}
				if (this.entity instanceof QuestRam ram && name.startsWith("segment")) {
					DyeColor dye = DyeColor.byId(Integer.parseInt(name.substring(7)));
					showBone &= ram.isColorPresent(dye);
					if (tint == -1) color = 0xFF000000 | dye.getTextureDiffuseColor();
				}
				if (this.entity instanceof Yeti yeti) {
					if (name.equals("right_eye") || name.equals("left_eye")) showBone &= !yeti.isAngry();
					if (name.equals("angry_right_eye") || name.equals("angry_left_eye")) showBone &= yeti.isAngry();
				}
				if ("quest_ram_lines".equals(this.fixedModel) || "lich_eyes".equals(this.fixedModel)) {
					color = 0xFFFFFFFF;
					display.setBrightness(new Brightness(15, 15));
				} else if (bone.fullBright()) {
					display.setBrightness(new Brightness(15, 15));
				} else {
					display.setBrightness(null);
				}
				if (this.entity != this.anchor) {
					// 多部件改由 display.setOffset 定位，使客户端按各蛇头/脖子/体节的实际方块采样光照而非统一采样本体脚底。
					display.setOffset(partOffset);
				}
				this.item(display, showBone ? stack("twilightforest:polymer/entity/" + this.variant + "/" + bone.name(), color) : ItemStack.EMPTY);
				// ItemDisplay 渲染器额外绕 Y 轴旋转 180°，这里补偿。
				TFDisplay.transform(display, new Matrix4f(matrix).scale(bone.geometryScale()).rotateY(PI));
			}
			if (living != null && this.mainHand != null) {
				boolean rightMain = living.getMainArm() == HumanoidArm.RIGHT;
				if (name.equals("right_arm")) this.hand(this.mainHand, rightMain ? living.getMainHandItem() : living.getOffhandItem(), matrix, handsVisible, false);
				if (name.equals("left_arm")) this.hand(this.offHand, rightMain ? living.getOffhandItem() : living.getMainHandItem(), matrix, handsVisible, true);
			}
			if (this.minoshroomMushrooms != null) {
				this.updateMinoshroomMushrooms(name, matrix, visible);
			}
			if (living != null && this.mobArmorDisplays != null) {
				this.updateMobArmorBone(living, name, matrix, visible, tint);
			}
		}
		if (this.shields != null) this.shields.update(base, visible);
		if (this.chainLinks != null) this.updateChainLinks(visible);
	}

	private void updateMinoshroomMushrooms(String boneName, Matrix4f boneMatrix, boolean visible) {
		var block = visible && !(this.entity instanceof LivingEntity l && l.isBaby())
			? Blocks.BROWN_MUSHROOM.defaultBlockState() : Blocks.AIR.defaultBlockState();
		if (boneName.equals("cow_torso")) {
			BlockDisplayElement m0 = this.minoshroomMushrooms.get(0);
			m0.setBlockState(block);
			TFDisplay.transform(m0, new Matrix4f(boneMatrix)
				.rotateX((float) Math.toRadians(-90.0f))
				.translate(0.2f, -0.65f, 0.25f)
				.rotateY((float) Math.toRadians(-48.0f))
				.scale(-1f, -1f, 1f)
				.translate(-0.5f, -0.5f, -0.5f));

			BlockDisplayElement m1 = this.minoshroomMushrooms.get(1);
			m1.setBlockState(block);
			TFDisplay.transform(m1, new Matrix4f(boneMatrix)
				.rotateX((float) Math.toRadians(-90.0f))
				.translate(0.2f, -0.65f, 0.75f)
				.rotateY((float) Math.toRadians(42.0f))
				.translate(0.35f, 0.0f, -0.9f)
				.rotateY((float) Math.toRadians(-48.0f))
				.scale(-1f, -1f, 1f)
				.translate(-0.5f, -0.5f, -0.5f));
		} else if (boneName.equals("head")) {
			BlockDisplayElement m2 = this.minoshroomMushrooms.get(2);
			m2.setBlockState(block);
			TFDisplay.transform(m2, new Matrix4f(boneMatrix)
				.translate(0.0f, -0.9f, 0.05f)
				.rotateY((float) Math.toRadians(-78.0f))
				.scale(-1f, -1f, 1f)
				.translate(-0.5f, -0.5f, -0.5f));
		}
	}

	private void updateMobArmorBone(LivingEntity living, String boneName, Matrix4f matrix, boolean visible, int hurtTint) {
		switch (boneName) {
			case "head" -> renderArmorSlotBone(living, EquipmentSlot.HEAD, "head", "head", matrix, visible, hurtTint, false);
			case "body" -> {
				renderArmorSlotBone(living, EquipmentSlot.CHEST, "body_chest", "body", matrix, visible, hurtTint, false);
				renderArmorSlotBone(living, EquipmentSlot.LEGS, "body_legs", "body", matrix, visible, hurtTint, true);
			}
			case "right_arm" -> renderArmorSlotBone(living, EquipmentSlot.CHEST, "right_arm", "right_arm", matrix, visible, hurtTint, false);
			case "left_arm" -> renderArmorSlotBone(living, EquipmentSlot.CHEST, "left_arm", "left_arm", matrix, visible, hurtTint, false);
			case "right_leg" -> {
				renderArmorSlotBone(living, EquipmentSlot.LEGS, "right_leg_legs", "right_leg", matrix, visible, hurtTint, true);
				renderArmorSlotBone(living, EquipmentSlot.FEET, "right_leg_feet", "right_leg", matrix, visible, hurtTint, false);
			}
			case "left_leg" -> {
				renderArmorSlotBone(living, EquipmentSlot.LEGS, "left_leg_legs", "left_leg", matrix, visible, hurtTint, true);
				renderArmorSlotBone(living, EquipmentSlot.FEET, "left_leg_feet", "left_leg", matrix, visible, hurtTint, false);
			}
			default -> {}
		}
	}

	private void renderArmorSlotBone(LivingEntity living, EquipmentSlot slot, String key, String part, Matrix4f matrix, boolean visible, int hurtTint, boolean inner) {
		ItemStack armor = visible ? living.getItemBySlot(slot) : ItemStack.EMPTY;
		String armorModel = resolveMobArmorModel(armor, inner);
		ItemDisplayElement display = this.mobArmorDisplays.get(key);
		if (armorModel == null) {
			if (display != null) this.item(display, ItemStack.EMPTY);
			return;
		}
		if (display == null) {
			display = display(this.holder);
			this.mobArmorDisplays.put(key, display);
		}
		int color = hurtTint;
		if (armorModel.endsWith("_leather") || armorModel.endsWith("_arctic")) {
			int def = armorModel.endsWith("_arctic") ? ArcticArmorItem.DEFAULT_COLOR : 0xA06540;
			color = multiplyColor(hurtTint, 0xFF000000 | DyedItemColor.getOrDefault(armor, def));
		}
		this.item(display, stack("twilightforest:polymer/entity/" + armorModel + "/root/" + part, color));
		TFDisplay.transform(display, new Matrix4f(matrix).rotateY(PI));
	}

	private static String resolveMobArmorModel(ItemStack stack, boolean inner) {
		if (stack.isEmpty()) return null;
		Equippable eq = stack.get(DataComponents.EQUIPPABLE);
		if (eq == null || eq.assetId().isEmpty()) return null;
		var key = eq.assetId().get();
		if (key.equals(TFEquipmentAssets.HIDDEN)) return null;
		Identifier id = key.identifier();
		String mat = id.getPath();
		if (mat.equals("travellers_gear")) mat = "travellers";
		String prefix = id.getNamespace().equals("minecraft")
			? (inner ? "mob_armor_legs_mc_" : "mob_armor_mc_")
			: (inner ? "mob_armor_legs_tf_" : "mob_armor_tf_");
		String candidate = prefix + mat;
		return TFBossModels.has(candidate) ? candidate : null;
	}

	private void updateChainLinks(boolean visible) {
		Vec3 start = null, end = null;
		int count = 0;
		if (visible && this.entity instanceof ChainBlock cb && cb.getOwner() != null) {
			start = new Vec3(0, 0.25, 0);
			end = cb.getOwner().getEyePosition().subtract(cb.position()).add(0, -0.35, 0);
			count = Math.clamp((int) Math.ceil(start.distanceTo(end) * 3.0), 1, 24);
		} else if (visible && this.entity instanceof BlockChainGoblin goblin && goblin.deathTime <= 0 && goblin.block != null) {
			start = new Vec3(0, goblin.getEyeHeight() + 0.15, 0);
			end = goblin.block.position().add(0, 0.25, 0).subtract(goblin.position());
			count = Math.clamp((int) Math.ceil(start.distanceTo(end) * 4.0), 3, 24);
		}
		while (this.chainLinks.size() < count) {
			ItemDisplayElement link = display(this.holder);
			link.setItem(stack("twilightforest:polymer/entity/chain_link/root/chain", -1));
			this.chainLinks.add(link);
		}
		while (this.chainLinks.size() > count) {
			this.holder.removeElement(this.chainLinks.removeLast());
		}
		if (count == 0) return;
		for (int i = 0; i < count; i++) {
			double t = (i + 1.0) / (count + 1.0);
			double x = start.x + (end.x - start.x) * t;
			double y = start.y + (end.y - start.y) * t;
			double z = start.z + (end.z - start.z) * t;
			ItemDisplayElement link = this.chainLinks.get(i);
			TFDisplay.transform(link, new Matrix4f().translation((float) x, (float) y, (float) z).scale(-1f, -1f, 1f).rotateY(PI));
		}
	}

	private Matrix4f base(LivingEntity living) {
		float yaw = living == null ? this.entity.getYRot() : living.yBodyRot;
		TFBossModels.Model variant = TFBossModels.get(this.variant);
		float scale = variant.scale(), xzScale = scale, yScale = scale;
		if (this.entity instanceof KnightPhantom knight) xzScale = yScale = knight.isChargingAtPlayer() ? 1.8f : 1.2f;
		if (this.entity instanceof UrGhast ghast) {
			float attack = Math.max(0, ghast.getAttackTimer() / 20f);
			float pulse = 1 / (attack * attack * attack * attack * attack * 2 + 1);
			yScale = (24 + pulse) / 2;
			xzScale = (24 + 1 / pulse) / 2;
		}
		Matrix4f base = new Matrix4f();
		if (this.entity instanceof HydraMortar mortar) {
			float expansion = Math.max(0, Math.min(1, 1 - (mortar.fuse + 1) / 10f));
			return base.scale(1 + expansion * expansion * expansion * expansion * .3f);
		}
		if (this.entity instanceof twilightforest.entity.monster.CarminiteGhastguard ghast && !(this.entity instanceof UrGhast)
			&& !(this.entity instanceof twilightforest.entity.monster.CarminiteGhastling)) {
			float attack = Math.max(0, ghast.getAttackTimer() / 20f);
			float pulse = 1 / (attack * attack * attack * attack * attack * 2 + 1);
			yScale = (8 + pulse) / 2;
			xzScale = (8 + 1 / pulse) / 2;
		}
		if (this.entity instanceof SnowGuardian || this.entity instanceof IceCrystal) base.translate(0, (float) Math.sin(this.entity.tickCount * .2f) * .15f, 0);
		if (this.entity instanceof MazeSlime slime) {
			float size = slime.getSize();
			float squishFactor = slime.squish / (size * 0.5f + 1.0f);
			float scaledSquish = 1.0f / (squishFactor + 1.0f);
			xzScale = scaledSquish * size;
			yScale = (1.0f / scaledSquish) * size;
		}
		if (this.entity instanceof RisingZombie rising && rising.tickCount < 80) {
			base.translate(0, -1.5f * (1.0f - rising.tickCount / 80.0f), 0);
		}
		if (this.entity instanceof CubeOfAnnihilation || this.entity instanceof HarbingerCube || this.entity instanceof RovingCube) {
			float a = this.entity.tickCount * 0.08f;
			return base.translate(0, this.entity.getBbHeight() * 0.5f, 0).rotateY(a).rotateX(a * 0.7f).scale(scale);
		}
		if (this.entity instanceof twilightforest.entity.projectile.MoonwormShot) {
			return base.translate(0, .5f, 0).scale(-1, -1, -1).rotateY(radians(yaw - 180)).rotateZ(radians(this.entity.getXRot()));
		}
		if (this.entity instanceof twilightforest.entity.projectile.ChainBlock) {
			return base.rotateY(radians(yaw - 90)).rotateZ(radians(this.entity.getXRot())).scale(-1, -1, 1);
		}
		if (this.entity instanceof twilightforest.entity.SpikeBlock) {
			return base.rotateY(radians(180 - this.entity.getYRot())).rotateX(radians(this.entity.getXRot())).scale(-1, -1, 1);
		}
		if (this.entity instanceof NagaSegment) {
			return base.rotateY(radians(yaw)).rotateX(radians(this.entity.getXRot())).rotateZ(PI).scale(scale).translate(0, -variant.origin(), 0);
		}
		int deathTime = living != null ? living.deathTime : (this.entity instanceof TFPart<?> part ? part.deathTime : 0);
		boolean deathShake = (this.entity instanceof Lich && deathTime > 0 && deathTime <= Lich.DEATH_ANIMATION_POINT_A)
			|| (this.entity instanceof KnightPhantom && deathTime > 0);
		if (deathShake) {
			yaw += (float) Math.cos(this.entity.tickCount * 3.25) * PI * 0.4f;
		}
		// 九头蛇的头把朝向留在头骨骼上，颈部与普通实体的旋转枢轴不同。
		base.rotateY(this.entity instanceof HydraHead ? 0 : radians(-yaw));
		if (deathTime > 0) {
			if (this.entity instanceof Lich) {
				if (deathTime > Lich.DEATH_ANIMATION_POINT_A) {
					double progress = Math.min((double) (deathTime - Lich.DEATH_ANIMATION_POINT_A) / (double) (Lich.DEATH_ANIMATION_POINT_B - Lich.DEATH_ANIMATION_POINT_A), 1.0);
					base.translate(0.0f, (float) (-1.8 * 1.03125 * progress * progress * progress), 0.0f);
				} else {
					base.translate((float) Math.sin(deathTime * deathTime) * 0.01f, 0.0f, (float) Math.cos(deathTime * deathTime) * 0.01f);
				}
			} else {
				float flip = deathFlipRadians(this.entity, deathTime);
				if (flip != 0.0f) {
					// 与原版 LivingEntityRenderer.setupRotations 一致：绕脚底 Z 轴向侧面倾倒（R_Y(180)*R_Z(+θ)*R_Z(180) = R_Z(-θ)*R_X(180)）。
					base.rotateZ(-flip);
				}
			}
		}
		base.rotateX(PI);
		if (this.entity instanceof Lich) base.scale(1.03125f);
		base.scale(xzScale, yScale, xzScale).translate(0, -variant.origin(), 0);
		if (this.entity instanceof Naga naga && naga.isDazed()) base.translate(0, 0, .175f);
		return base;
	}

	static float deathFlipRadians(Entity entity, int deathTime) {
		if (deathTime <= 0) return 0.0f;
		float maxDeg = deathFlipDegrees(entity);
		if (maxDeg == 0.0f) return 0.0f;
		float f = (float) Math.sqrt(Math.max(0.0f, deathTime / 20.0f * 1.6f));
		if (f > 1.0f) f = 1.0f;
		return radians(f * maxDeg);
	}

	static float deathFlipDegrees(Entity entity) {
		if (entity instanceof Naga
			|| entity instanceof Lich
			|| entity instanceof Hydra
			|| entity instanceof HydraNeck
			|| entity instanceof KnightPhantom
			|| entity instanceof UrGhast
			|| entity instanceof HelmetCrab
			|| entity instanceof MosquitoSwarm
			|| entity instanceof RisingZombie) {
			return 0.0f;
		}
		if (entity instanceof net.minecraft.world.entity.monster.spider.Spider) {
			return 180.0f;
		}
		return 90.0f;
	}

	private void hand(ItemDisplayElement display, ItemStack item, Matrix4f matrix, boolean visible, boolean left) {
		this.item(display, visible ? item : ItemStack.EMPTY);
		display.setItemDisplayContext(left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
		// 原版 ItemInHandLayer 为 M_arm * T(±1/16, 10/16, -2/16) * R_X(-π/2) * R_Y(π)；
		// ItemDisplayRenderer 自身末尾已再右乘 R_Y(π)，因此此处不能再乘 rotateY(π)，否则武器会 180° 反拿。
		// 巫妖 2px 细骨骼臂在 LichModel.translateToHand 中额外偏移 ±1px，与 1/16 抵消后 X 偏移为 0。
		TFDisplay.transform(display, handMatrix(matrix, left, this.entity instanceof Lich));
	}

	static Matrix4f handMatrix(Matrix4f armMatrix, boolean left, boolean slimLichArm) {
		float xOff = slimLichArm ? 0.0f : (left ? .0625f : -.0625f);
		return new Matrix4f(armMatrix).translate(xOff, .625f, -.125f).rotateX(-PI / 2);
	}

	private void item(ItemDisplayElement display, ItemStack item) {
		if (!ItemStack.matches(display.getItem(), item)) display.setItem(item.copy());
	}

	static ItemStack stack(String model, int color) {
		ItemStack stack = new ItemStack(Items.PAPER);
		stack.set(DataComponents.ITEM_MODEL, Identifier.parse(model));
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(), List.of(color)));
		return stack;
	}

	private static int multiplyColor(int a, int b) {
		return 0xFF000000 | ((a >> 16 & 255) * (b >> 16 & 255) / 255 << 16)
			| ((a >> 8 & 255) * (b >> 8 & 255) / 255 << 8) | (a & 255) * (b & 255) / 255;
	}

	private void animate(String name, float[] position, float[] rotation, LivingEntity living, float speed) {
		float age = this.entity.tickCount;
		boolean left = name.contains("left");
		boolean arm = name.endsWith("_arm"), leg = name.contains("leg");
		float stride = (float) Math.cos(this.walk * .6662f + (left ? PI : 0));
		if (living != null && !(living instanceof Naga) && name.equals("head")) {
			rotation[1] = radians(Mth.wrapDegrees(living.getYHeadRot() - living.yBodyRot));
			rotation[0] = radians(living.getXRot());
		}
		if (living != null && (this.entity instanceof UrGhast || this.entity instanceof CarminiteGhastguard) && name.equals("body")) {
			rotation[1] = radians(Mth.wrapDegrees(living.getYHeadRot() - living.yBodyRot));
			rotation[0] = radians(living.getXRot());
		}
		if (leg) rotation[0] = stride * 1.4f * speed;
		if (arm) rotation[0] = -stride * speed;
		if (this.entity instanceof BlockChainGoblin && arm) {
			// 原版 BlockChainGoblinModel 高举双臂抡动头顶链锤。
			rotation[0] += PI;
		}
		if (this.entity instanceof Yeti yeti && arm && yeti.isVehicle()) {
			rotation[0] += PI;
		}
		float attack = living == null ? 0 : living.getSwingAnimation(1);
		float swing = (float) Math.sin(attack * PI), swingEnd = (float) Math.sin((1 - (1 - attack) * (1 - attack)) * PI);
		if (living != null && arm) {
			boolean isMainArm = left == (living.getMainArm() == HumanoidArm.LEFT);
			if (isMainArm && attack > 0) rotation[0] -= (float) Math.sin(Math.sqrt(attack) * PI * 2) * .8f + swing * 1.2f;
		}
		if ((this.entity instanceof LichMinion || this.entity instanceof LoyalZombie || this.entity instanceof RisingZombie) && arm) {
			// 原版 AnimationUtils.animateZombieArms：僵尸双臂向前平举并带微摆。
			rotation[2] = (left ? -1 : 1) * ((float) Math.cos(age * 0.09f) * 0.05f + 0.05f);
			rotation[1] = (left ? 1 : -1) * (0.1f - swing * 0.6f);
			rotation[0] = -PI / 2f - (swing * 1.2f - swingEnd * 0.4f) + (left ? -1 : 1) * (float) Math.sin(age * 0.067f) * 0.05f;
		}
		if (this.entity instanceof HydraHead head) {
			if (name.equals("head")) {rotation[1] = radians(head.getYRot()); rotation[0] = radians(head.getXRot()) - head.getMouthOpen() * PI / 12;}
			if (name.equals("jaw")) rotation[0] = head.getMouthOpen() * PI / 3;
		}
		if (this.entity instanceof Lich lich && arm) {
			if (lich.getPhase() != 3) {
				if (left) {
					if (age > 0 && lich.deathTime <= 0) {
						rotation[2] = 0.5f - ((float) Math.cos(age * 0.26f) * 0.15f + 0.05f);
						rotation[1] = 0.1f - swing * 0.6f;
						rotation[0] = -PI - (swing * 1.2f - swingEnd * 0.4f) - (float) Math.sin(age * 0.167f) * 0.15f;
					} else {
						rotation[0] = rotation[1] = rotation[2] = 0.0f;
					}
				} else if (!lich.getMainHandItem().isEmpty()) {
					rotation[2] = (float) Math.cos(age * 0.26f) * 0.15f + 0.05f;
					rotation[1] = -(0.1f - swing * 0.6f);
					rotation[0] = -PI / 2f - (swing * 1.2f - swingEnd * 0.4f) + (float) Math.sin(age * 0.167f) * 0.15f;
				} else {
					rotation[0] = rotation[1] = rotation[2] = 0.0f;
				}
			} else {
				if (left) {
					rotation[0] += -PI * 0.125f;
				} else {
					rotation[0] -= (float) Math.cos(this.walk * 0.6662f + PI) * speed * 0.75f;
					rotation[0] += -PI * 0.375f;
				}
			}
		}
		if (this.entity instanceof SnowQueen queen && queen.getCurrentPhase() == SnowQueen.Phase.BEAM && arm) {
			if (queen.isBreathing()) {
				rotation[2] = (left ? -1 : 1) * ((float) Math.cos(age * 0.09f) * 0.05f + 0.05f);
				rotation[1] = (left ? 1 : -1) * (0.1f - swing * 0.6f);
				rotation[0] = -PI / 2f - (swing * 1.2f - swingEnd * 0.4f) + (left ? -1 : 1) * (float) Math.sin(age * 0.067f) * 0.05f;
			} else {
				rotation[0] += PI;
			}
		}
		if (this.entity instanceof AlphaYeti yeti) {
			if (name.equals("body")) {position[1] = yeti.isTired() ? 6 : -6; rotation[0] = radians(yeti.getXRot());}
			if (leg) {
				position[1] = yeti.isTired() ? 12 : 4;
				if (yeti.isTired()) {rotation[0] = -PI * 2 / 5; rotation[1] = (left ? -1 : 1) * PI / 10;}
			}
			if (arm) {
				rotation[0] = -PI / 2f - (swing * 1.2f - swingEnd * 0.4f) + (left ? -1 : 1) * (float) Math.sin(age * 0.067f) * 0.05f;
				rotation[1] = (left ? 1 : -1) * (.1f - swing * .6f);
				rotation[2] = (left ? -1 : 1) * ((float) Math.cos(age * .09f) * .05f + .05f);
				if (yeti.isTired()) {rotation[0] = -stride * speed - PI / 5; rotation[2] = 0;}
				if (yeti.isRampaging()) {
					rotation[0] = (float) Math.cos(this.walk * 0.66f + (left ? 0 : PI)) * speed + PI * 1.25f;
					rotation[1] += (left ? -1 : 1) * ((float) Math.cos(this.walk * 0.25f) * 0.5f + 0.5f);
					rotation[2] = 0;
				}
				if (yeti.isVehicle()) rotation[0] += PI;
			}
		}
		if (this.entity instanceof KnightPhantom knight) {
			if (leg) rotation[0] = .2f * (float) Math.sin(age * .3f) + .4f;
			if (arm && left == (knight.getMainArm() == HumanoidArm.LEFT) && !knight.getMainHandItem().isEmpty()) {
				rotation[0] = rotation[0] * 0.5f - PI / 10f;
			}
		}
		if (this.entity instanceof UrGhast && name.startsWith("tentacle_")) {
			int n = Character.digit(name.charAt(9), 10);
			float time = (age + n * 9) / 2;
			int depth = name.endsWith("_tip") ? 3 : name.endsWith("_2") ? 2 : name.endsWith("_extension") ? 1 : 0;
			rotation[0] = (depth == 0 ? .2f : .1f) + (float) Math.cos(time * (.3335f + depth * .111f)) * (.15f + depth * .05f);
			if (depth == 0) rotation[1] = .4f * (float) Math.sin(time * .3f);
		} else if (this.entity instanceof CarminiteGhastguard && !(this.entity instanceof UrGhast) && name.startsWith("tentacle_")) {
			int n = Integer.parseInt(name.substring(9));
			rotation[0] = 0.2f * (float) Math.sin(age * 0.3f + n) + 0.4f;
		}
		if (this.entity instanceof Minoshroom) {
			float charge = this.minoshroomCharge * this.minoshroomCharge;
			if (name.equals("left_front_leg") || name.equals("right_back_leg")) rotation[0] = (float) Math.cos(this.walk * .6662f) * 1.4f * speed;
			if (name.equals("right_front_leg") || name.equals("left_back_leg")) rotation[0] = (float) Math.cos(this.walk * .6662f + PI) * 1.4f * speed;
			if (name.equals("body") || name.equals("head")) {position[1] = -6 - 3 * charge; position[2] = -9 + 6 * charge;}
			if (name.contains("front_leg")) {position[1] = 12 - 5 * charge; position[2] = -4 + charge; rotation[0] -= charge * PI * .3f;}
			if (arm) {
				position[1] = -4 - 3 * charge; position[2] = -9 + 6 * charge;
				if (charge > 0) {
					boolean raiseThisArm = living != null && left == (living.getMainArm() == HumanoidArm.LEFT);
					rotation[0] = raiseThisArm ? -1.8f * charge : 0;
					rotation[2] = raiseThisArm ? (left ? .2f : -.2f) : 0;
				}
			}
			if (name.equals("cow_torso")) {position[1] = 5 + charge; position[2] = 2 + 4 * charge; rotation[0] = PI / 2 - charge * PI * .2f;}
		}
		if (this.entity instanceof QuestRam ram) {
			int count = ram.countColorsSet();
			if (name.equals("head") || name.equals("neck")) position[2] = -count - 11;
			if (name.equals("neck")) rotation[1] = radians(ram.getYHeadRot() - ram.yBodyRot);
			if (name.equals("front_torso")) position[2] = -count;
			if (name.equals("back_torso")) position[2] = count;
			if (name.contains("back_leg")) {position[2] = count + 9; rotation[0] *= -.5f;}
			if (name.contains("front_leg")) {position[2] = -count - 11; rotation[0] *= -.5f;}
			if (name.startsWith("segment")) {
				int offset = 0, color = Integer.parseInt(name.substring(7));
				for (int entry : RAM_COLORS) {if (entry == color) break; if (ram.isColorPresent(DyeColor.byId(entry))) offset += 2;}
				position[2] = offset - count;
			}
		}
		// 蜘蛛类 8 腿交替摆动（覆盖 HedgeSpider / KingSpider / SwarmSpider / CarminiteBroodling）
		if (this.entity instanceof net.minecraft.world.entity.monster.spider.Spider && leg) {
			int pair = name.contains("hind") ? 0 : name.contains("middle_hind") ? 1 : name.contains("middle_front") ? 2 : 3;
			float phase = this.walk * 0.6662f * 2.0f + pair * PI * 0.5f;
			rotation[1] += (left ? 1 : -1) * (float) Math.cos(phase) * 0.4f * speed;
			rotation[2] += (left ? 1 : -1) * Math.abs((float) Math.sin(phase)) * 0.4f * speed;
			rotation[0] = 0;
		}
		// 鸟类与飞行生物翅膀扇动
		if (name.contains("wing") || name.contains("flipper")) {
			float flap = this.entity.onGround() ? speed * (float) Math.sin(this.walk * 0.8f) * 0.5f : (float) Math.sin(age * 0.8f) * 0.9f + 0.5f;
			rotation[2] = (left ? -1 : 1) * flap;
		}
		if (this.entity instanceof DeathTome && (name.contains("cover") || name.contains("pages"))) {
			float open = 0.9f + (float) Math.sin(age * 0.25f) * 0.25f;
			rotation[1] = name.contains("left") ? -open : open;
		}
		if (this.entity instanceof Wraith && arm) {
			rotation[0] = -PI * 0.45f + (float) Math.sin(age * 0.1f) * 0.08f;
		}
		// 冰核与冰晶 16 根尖刺及末端方块严格对齐上游 setupAnim（骨骼名为单数 spike_0..15 / cube_0..15）
		if (this.entity instanceof IceCrystal && name.startsWith("spike_")) {
			int idx = Integer.parseInt(name.substring(6));
			animateIceCrystalSpike(idx, age, rotation);
		} else if (this.entity instanceof StableIceCore) {
			if (name.startsWith("spike_")) {
				int idx = Integer.parseInt(name.substring(6));
				rotation[1] = (PI / 2.0f) + (float) Math.sin(age / 5.0f) * 0.5f;
				rotation[0] = age / 5.0f + idx * (PI / 8.0f);
				rotation[2] = (float) Math.cos(idx / 5.0f) / 4.0f;
			} else if (name.startsWith("cube_")) {
				int idx = Integer.parseInt(name.substring(5));
				position[1] = 9.5f + (float) Math.sin((idx + age) / 3.0f) * 3.0f;
			}
		} else if (this.entity instanceof UnstableIceCore) {
			if (name.startsWith("spike_")) {
				int idx = Integer.parseInt(name.substring(6));
				rotation[1] = age / 5.0f + idx * 2.5f;
				rotation[0] = (float) Math.sin(age / 5.0f) / 4.0f + idx * 5.0f;
				rotation[2] = (float) Math.cos(age / 5.0f) / 4.0f + idx * 3.0f;
				position[0] = (float) Math.cos(age / (idx + 1.0f)) * 3.0f;
				position[1] = 5.0f + (float) Math.sin(age / (idx + 1.0f)) * 3.0f;
				position[2] = (float) Math.sin(age / (idx + 1.0f)) * 3.0f;
			} else if (name.startsWith("cube_")) {
				int idx = Integer.parseInt(name.substring(5));
				position[1] = 10.0f + (float) Math.sin((idx + age) / (idx + 1.0f)) * 3.0f;
			}
		}
		// 甲虫与蟹类 6 腿步态及钳子夹击
		if ((this.entity instanceof FireBeetle || this.entity instanceof PinchBeetle || this.entity instanceof SlimeBeetle || this.entity instanceof HelmetCrab) && leg) {
			int idx = name.contains("3") || name.contains("back") ? 2 : name.contains("2") || name.contains("mid") ? 1 : 0;
			rotation[0] = (float) Math.cos(this.walk * 0.8f + idx * PI * 0.66f + (left ? PI : 0)) * 0.7f * speed;
		}
		if (this.entity instanceof PinchBeetle && name.contains("jaw")) {
			float clamp = (float) Math.sin(age * 0.2f) * 0.15f + (attack > 0 ? 0.45f : 0f);
			rotation[1] = (left ? -1 : 1) * clamp;
		}
		// 钼矿傀儡重击挥臂
		if (this.entity instanceof CarminiteGolem && arm) {
			rotation[0] = (-0.2f + 1.5f * (Math.abs(this.walk % 13 - 6.5f) - 3.25f) / 3.25f) * (left ? -1 : 1) * speed;
			if (attack > 0) rotation[0] = -2.0f + 1.5f * swing;
		}
	}

	static void animateIceCrystalSpike(int idx, float age, float[] rotation) {
		rotation[0] = (float) Math.sin(age / 5.0f) / 4.0f + idx * (PI / 8.0f);
		rotation[1] = age / 5.0f + (idx % 4 == 0 ? 1.0f : (idx % 4 == 2 ? -1.0f : 0.0f));
		rotation[2] = (float) Math.cos(age / 5.0f) / 4.0f;
	}

	private static float radians(float degrees) {return (float) Math.toRadians(degrees);}
}
