package twilightforest.compat.polymer;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.EntityAttachment;
import eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Blocks;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import twilightforest.components.entity.FortificationShieldAttachment;
import twilightforest.components.entity.TravellersWingsAnimAttachment;
import twilightforest.components.entity.TravellersWingsAttachment;
import twilightforest.entity.boss.Lich;
import twilightforest.init.TFDataAttachments;
import twilightforest.init.TFDataComponents;
import twilightforest.init.TFEquipmentAssets;
import twilightforest.init.TFItems;
import twilightforest.init.TFMobEffects;
import twilightforest.init.custom.TravellersModifiersManager;
import twilightforest.item.ArcticArmorItem;
import twilightforest.util.TFMathUtil;

import java.util.*;

/**
 * 为玩家与任意生物提供原版客户端无法直接表达的服务端 3D 外观层：
 * <ul>
 *   <li>3D 头盔装饰角/风帽（骑士金属、幻影、雪怪、极地，遵循皇帝的新装隐藏标记，仅对他人可见以防遮挡第一人称视角）</li>
 *   <li>3D 旅行者之翼（含服务端实时驱动的摆动动画）与旅行者腰带（替代 128x32 护腿贴图）</li>
 *   <li>全局护盾权杖（Fortification Scepter）环绕护盾（巫妖本体仍由 {@link TFShieldVisual} 负责）</li>
 *   <li>全局寒霜（Frosted）冰块包裹效果</li>
 * </ul>
 */
public final class TFLivingVisual {
	private static final float PI = (float) Math.PI;
	private static final float ANGLE_10_DEG = Mth.PI / 18.0F;
	private static final double WING_TAU = 4.0D;
	private static final Vector3f SMALL_SWING = new Vector3f(8.0F, 8.0F, 8.0F);
	private static final Vector3f BIG_SWING = new Vector3f(15.0F, 15.0F, 15.0F);

	private static final Map<UUID, VisualEntry> ACTIVE = new HashMap<>();

	private TFLivingVisual() {}

	public static void register() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> clearAll());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			Set<UUID> seen = new HashSet<>();
			for (ServerLevel level : server.getAllLevels()) {
				for (Entity entity : level.getAllEntities()) {
					if (!(entity instanceof LivingEntity living) || living.isRemoved() || !living.isAlive()) continue;
					if (!hasAnyVisual(living)) continue;
					UUID id = living.getUUID();
					seen.add(id);
					VisualEntry entry = ACTIVE.get(id);
					if (entry == null || entry.entity != living) {
						if (entry != null) entry.destroy();
						entry = new VisualEntry(living);
						ACTIVE.put(id, entry);
					}
					entry.update();
				}
			}
			var it = ACTIVE.entrySet().iterator();
			while (it.hasNext()) {
				var e = it.next();
				if (!seen.contains(e.getKey())) {
					e.getValue().destroy();
					it.remove();
				}
			}
		});
	}

	private static void remove(UUID id) {
		VisualEntry entry = ACTIVE.remove(id);
		if (entry != null) entry.destroy();
	}

	private static void clearAll() {
		ACTIVE.values().forEach(VisualEntry::destroy);
		ACTIVE.clear();
	}

	private static boolean hasAnyVisual(LivingEntity entity) {
		if (entity.isInvisible() || entity.isSpectator()) return false;
		if (headAccessoryModel(entity) != null) return true;
		if (hasWings(entity) || hasBelt(entity)) return true;
		if (shieldCount(entity) > 0) return true;
		return entity.hasEffect(TFMobEffects.FROSTY);
	}

	private static String headAccessoryModel(LivingEntity entity) {
		// 幻影骑士与自定义模型生物的头盔/盔甲已由 TFBossVisual 按实体缩放单独渲染，避免重复挂出 1.0x 错位鬼角。
		if (entity instanceof twilightforest.entity.boss.KnightPhantom) return null;
		ItemStack head = entity.getItemBySlot(EquipmentSlot.HEAD);
		if (head.isEmpty() || isHiddenByEmperorsCloth(head)) return null;
		if (head.is(TFItems.KNIGHTMETAL_HELMET)) return "armor_knightmetal_head";
		if (head.is(TFItems.PHANTOM_HELMET)) return "armor_phantom_head";
		if (head.is(TFItems.YETI_HELMET)) return "armor_yeti_head";
		if (head.is(TFItems.ARCTIC_HELMET)) return "armor_arctic_head";
		return null;
	}

	private static boolean hasWings(LivingEntity entity) {
		ItemStack legs = entity.getItemBySlot(EquipmentSlot.LEGS);
		return !legs.isEmpty() && !isHiddenByEmperorsCloth(legs)
			&& legs.has(TFDataComponents.TRAVELLERS_HAS_WINGS.value());
	}

	private static boolean hasBelt(LivingEntity entity) {
		ItemStack legs = entity.getItemBySlot(EquipmentSlot.LEGS);
		if (legs.isEmpty() || isHiddenByEmperorsCloth(legs)) return false;
		if (legs.has(TFDataComponents.TRAVELLERS_HAS_BELT.value())) return true;
		try {
			return TravellersModifiersManager.hasTravellersModifier(entity.registryAccess(), legs, TravellersModifiersManager.SWAP_HOTBAR_MODIFIER);
		} catch (IllegalStateException ignored) {
			return false;
		}
	}

	private static boolean isHiddenByEmperorsCloth(ItemStack stack) {
		Equippable eq = stack.get(DataComponents.EQUIPPABLE);
		return eq != null && eq.assetId().map(TFEquipmentAssets.HIDDEN::equals).orElse(false);
	}

	private static int shieldCount(LivingEntity entity) {
		if (entity instanceof Lich) return 0;
		if (!entity.hasAttached(TFDataAttachments.FORTIFICATION_SHIELDS)) return 0;
		FortificationShieldAttachment attachment = entity.getAttached(TFDataAttachments.FORTIFICATION_SHIELDS);
		return attachment == null ? 0 : Math.max(0, attachment.shieldsLeft());
	}

	/** 扩展 EntityAttachment：允许身体侧附件同时对穿戴者本人可见（第三人称可见护盾与双翼），头部附件保持仅对他人可见。 */
	private static final class SelfAwareAttachment extends EntityAttachment {
		private final boolean includeSelf;

		SelfAwareAttachment(ElementHolder holder, Entity entity, boolean includeSelf) {
			super(holder, entity, false);
			this.includeSelf = includeSelf;
			this.attach();
		}

		@Override
		public void updateCurrentlyTracking(Collection<ServerGamePacketListenerImpl> currentlyTracking) {
			super.updateCurrentlyTracking(currentlyTracking);
			if (this.includeSelf && !this.isRemoved() && this.entity instanceof ServerPlayer self && !self.isRemoved() && !self.isSpectator()) {
				this.holder().startWatching(self.connection);
			}
		}
	}

	private static final class VisualEntry {
		private final LivingEntity entity;
		/** 仅对观察者可见（头盔角/风帽、寒霜冰块），绝不遮挡玩家本人第一人称视线。 */
		private final ElementHolder observerHolder = new ElementHolder();
		private final EntityAttachment observerAttachment;
		/** 同时对玩家本人可见（背部旅行者之翼、腰带、环绕护盾）。 */
		private final ElementHolder bodyHolder = new ElementHolder();
		private final SelfAwareAttachment bodyAttachment;

		private BoneLayer headLayer;
		private BoneLayer wingsLayer;
		private BoneLayer beltLayer;
		private final List<ItemDisplayElement> shields = new ArrayList<>();
		private final List<BlockDisplayElement> iceCubes = new ArrayList<>();
		private double lastX, lastZ;

		VisualEntry(LivingEntity entity) {
			this.entity = entity;
			this.lastX = entity.getX();
			this.lastZ = entity.getZ();
			this.observerAttachment = new SelfAwareAttachment(this.observerHolder, entity, false);
			this.bodyAttachment = new SelfAwareAttachment(this.bodyHolder, entity, true);
		}

		void update() {
			boolean visible = !this.entity.isInvisible() && !this.entity.isSpectator() && this.entity.isAlive();
			float speed = (float) Math.min(1.0, Math.hypot(this.entity.getX() - this.lastX, this.entity.getZ() - this.lastZ) * 4.0);
			this.lastX = this.entity.getX();
			this.lastZ = this.entity.getZ();

			updateHeadAccessory(visible);
			updateWingsAndBelt(visible, speed);
			updateShields(visible);
			updateIce(visible);
			this.observerHolder.tick();
			this.bodyHolder.tick();
		}

		private void updateHeadAccessory(boolean visible) {
			String modelId = visible ? headAccessoryModel(this.entity) : null;
			if (modelId == null) {
				if (this.headLayer != null) {
					this.headLayer.destroy();
					this.headLayer = null;
				}
				return;
			}
			if (this.headLayer == null || !this.headLayer.modelId.equals(modelId)) {
				if (this.headLayer != null) this.headLayer.destroy();
				this.headLayer = new BoneLayer(this.observerHolder, modelId);
			}
			int color = 0xFFFFFFFF;
			if (modelId.equals("armor_arctic_head")) {
				ItemStack head = this.entity.getItemBySlot(EquipmentSlot.HEAD);
				color = 0xFF000000 | DyedItemColor.getOrDefault(head, ArcticArmorItem.DEFAULT_COLOR);
			}
			float headY = this.entity.isCrouching() ? 1.25f : 1.501f;
			if (this.entity.isBaby()) headY *= 0.55f;
			float scale = this.entity.isBaby() ? 0.75f : 1.0f;
			Matrix4f base = new Matrix4f()
				.rotateY((float) Math.toRadians(-this.entity.yBodyRot))
				.rotateX(PI)
				.scale(scale)
				.translate(0, -headY / scale, 0);
			float headYaw = (float) Math.toRadians(Mth.wrapDegrees(this.entity.getYHeadRot() - this.entity.yBodyRot));
			float headPitch = (float) Math.toRadians(this.entity.getXRot());
			this.headLayer.update(base, color, (name, pos, rot) -> {
				if (name.equals("head")) {
					rot[0] = headPitch;
					rot[1] = headYaw;
				}
			});
		}

		private void updateWingsAndBelt(boolean visible, float speed) {
			boolean showWings = visible && hasWings(this.entity);
			boolean showBelt = visible && hasBelt(this.entity);
			if (!showWings && this.wingsLayer != null) {
				this.wingsLayer.destroy();
				this.wingsLayer = null;
			}
			if (!showBelt && this.beltLayer != null) {
				this.beltLayer.destroy();
				this.beltLayer = null;
			}
			if (!showWings && !showBelt) return;

			boolean crouching = this.entity.isCrouching();
			float scale = this.entity.isBaby() ? 0.5f : 1.0f;
			Matrix4f bodyBase = new Matrix4f()
				.rotateY((float) Math.toRadians(-this.entity.yBodyRot))
				.rotateX(PI)
				.scale(scale)
				.translate(0, -(crouching ? 1.32f : 1.501f) / scale, 0);
			float bodyPitch = crouching ? 0.5f : 0.0f;

			if (showWings) {
				if (this.wingsLayer == null) this.wingsLayer = new BoneLayer(this.bodyHolder, "armor_travellers_wings");
				float[] wingPose = advanceWingsPose(this.entity, speed);
				this.wingsLayer.update(bodyBase, 0xFFFFFFFF, (name, pos, rot) -> {
					if (name.equals("body")) {
						rot[0] = bodyPitch;
						if (crouching) pos[1] += 3.2f;
					} else if (name.equals("wingBaseRight")) {
						if (crouching) pos[1] += 2.0f;
						rot[0] = wingPose[0];
						rot[1] = wingPose[1];
						rot[2] = wingPose[3];
					} else if (name.equals("wingBaseLeft")) {
						if (crouching) pos[1] += 2.0f;
						rot[0] = wingPose[0];
						rot[1] = wingPose[2];
						rot[2] = -wingPose[3];
					}
				});
			}

			if (showBelt) {
				if (this.beltLayer == null) this.beltLayer = new BoneLayer(this.bodyHolder, "armor_travellers_belt");
				this.beltLayer.update(bodyBase, 0xFFFFFFFF, (name, pos, rot) -> {
					if (name.equals("body")) {
						rot[0] = bodyPitch;
						if (crouching) pos[1] += 3.2f;
					}
				});
			}
		}

		private void updateShields(boolean visible) {
			int count = visible ? Math.min(20, shieldCount(this.entity)) : 0;
			while (this.shields.size() < count) {
				ItemDisplayElement display = TFBossVisual.display(this.bodyHolder);
				display.setItem(TFBossVisual.stack("twilightforest:polymer/entity/lich_shield", -1));
				this.shields.add(display);
			}
			while (this.shields.size() > count) {
				this.bodyHolder.removeElement(this.shields.removeLast());
			}
			if (count == 0) return;
			float age = this.entity.tickCount;
			float height = this.entity.getBbHeight() * 0.6f;
			for (int i = 0; i < count; i++) {
				Matrix4f m = new Matrix4f()
					.translation(0, height, 0)
					.rotateZ(PI + (float) Math.cos(age / 5.0f) / 4.0f)
					.rotateY(-age / 5.0f + i * (2.0f * PI / count))
					.rotateX((float) Math.sin(age / 5.0f) / 4.0f)
					.translate(0, -0.15f, -0.7f)
					.rotateY(PI);
				TFDisplay.transform(this.shields.get(i), m);
			}
		}

		private void updateIce(boolean visible) {
			MobEffectInstance frost = visible ? this.entity.getEffect(TFMobEffects.FROSTY) : null;
			int count = frost == null ? 0
				: Math.min(12, (int) (this.entity.getBbHeight() / 0.4f) + (frost.getAmplifier() + 1) + 1);
			while (this.iceCubes.size() < count) {
				BlockDisplayElement cube = new BlockDisplayElement(Blocks.ICE.defaultBlockState());
				cube.setInterpolationDuration(1);
				cube.setTeleportDuration(1);
				cube.setViewRange(3);
				this.observerHolder.addElement(cube);
				this.iceCubes.add(cube);
			}
			while (this.iceCubes.size() > count) {
				this.observerHolder.removeElement(this.iceCubes.removeLast());
			}
			if (count == 0) return;
			int id = this.entity.getId();
			RandomSource random = RandomSource.create(id * (long) id * 3121L + id * 45238971L);
			float w = this.entity.getBbWidth();
			float h = this.entity.getBbHeight();
			for (int i = 0; i < count; i++) {
				float dx = ((random.nextFloat() * (w * 2.0f)) - w) * 0.1f;
				float dy = Math.max(0.1f, random.nextFloat() * Math.max(0.2f, h - 0.3f));
				float dz = ((random.nextFloat() * (w * 2.0f)) - w) * 0.1f;
				Matrix4f m = new Matrix4f()
					.translation(dx, dy, dz)
					.scale(0.5f)
					.rotateX((float) Math.toRadians(random.nextFloat() * 360.0f))
					.rotateY((float) Math.toRadians(random.nextFloat() * 360.0f))
					.rotateZ((float) Math.toRadians(random.nextFloat() * 360.0f))
					.translate(-0.5f, -0.5f, -0.5f);
				TFDisplay.transform(this.iceCubes.get(i), m);
			}
		}

		void destroy() {
			if (this.headLayer != null) this.headLayer.destroy();
			if (this.wingsLayer != null) this.wingsLayer.destroy();
			if (this.beltLayer != null) this.beltLayer.destroy();
			this.shields.clear();
			this.iceCubes.clear();
			this.observerAttachment.destroy();
			this.observerHolder.destroy();
			this.bodyAttachment.destroy();
			this.bodyHolder.destroy();
		}
	}

	/** 复现 TravellersWingsModel.advanceAnimation 的服务端动画步进。 */
	private static float[] advanceWingsPose(LivingEntity entity, float walkSpeed) {
		TravellersWingsAttachment att = entity.getAttachedOrCreate(TFDataAttachments.TRAVELLERS_WINGS);
		TravellersWingsAnimAttachment anim = entity.getAttachedOrCreate(TFDataAttachments.TRAVELLERS_WINGS_ANIM);
		// 更新基本状态机（双跳/侧滑由 TravellersGearLogic 写入）
		if (att.doubleJumpTimer <= 0 && att.sidestepTimer <= 0) {
			if (entity.isPassenger()) att.state = TravellersWingsAttachment.WingState.RIDE;
			else if (entity.isSwimming() || entity.isInWater()) att.state = TravellersWingsAttachment.WingState.SWIM;
			else if (!entity.onGround() && entity.getDeltaMovement().y < -0.05) {
				boolean glide = entity.hasAttached(TFDataAttachments.IS_GRADUALLY_GLIDING)
					&& Boolean.TRUE.equals(entity.getAttached(TFDataAttachments.IS_GRADUALLY_GLIDING));
				att.state = glide ? TravellersWingsAttachment.WingState.FALL_SLOW : TravellersWingsAttachment.WingState.FALL_FAST;
			} else if (entity.isSprinting()) att.state = TravellersWingsAttachment.WingState.SPRINT;
			else if (walkSpeed > 0.1f) att.state = TravellersWingsAttachment.WingState.WALK;
			else att.state = TravellersWingsAttachment.WingState.IDLE;
		}
		float age = entity.tickCount;
		double dt = age - anim.oldAgeInTicks;
		if (dt <= 0) return new float[]{anim.xRotOld, anim.yRotOldRight, anim.yRotOldLeft, anim.zRotOld};
		if (dt > 10) dt = 1.0;

		Vector3f right;
		double tau = WING_TAU;
		switch (att.state) {
			case DOUBLE_JUMP -> {
				right = new Vector3f(-0.4F, -0.8F, -0.1F);
				tau = WING_TAU - 1.0;
			}
			case RIDE -> right = calcWingRot(anim, dt, 10.0F, ANGLE_10_DEG * 3, -0.6F, -0.3F, BIG_SWING);
			case SWIM -> right = calcWingRot(anim, dt, 17.0F, ANGLE_10_DEG * 4, -1.0F, -0.5F, BIG_SWING);
			case FALL_SLOW -> right = calcWingRot(anim, dt, 17.0F, ANGLE_10_DEG * 5, -1.1F, -0.1F, BIG_SWING);
			case FALL_FAST -> right = calcWingRot(anim, dt, 2.0F, ANGLE_10_DEG * 4, -1.1F, -0.3F, SMALL_SWING);
			case SPRINT -> right = calcWingRot(anim, dt, 2.0F, ANGLE_10_DEG * 3, -0.3F, 0.0F, BIG_SWING);
			case SIDESTEP -> right = calcWingRot(anim, dt, 2.0F, ANGLE_10_DEG * 3, att.sidestepLeft ? -0.6F : 0.4F, 0.0F, BIG_SWING);
			default -> right = calcWingRot(anim, dt, walkSpeed > 0.1f ? 4.0F : 20.0F, ANGLE_10_DEG * 3, -0.6F, -0.3F, BIG_SWING);
		}
		float targetLeftY = att.state == TravellersWingsAttachment.WingState.SIDESTEP
			? calcWingRot(anim, dt, 2.0F, ANGLE_10_DEG * 3, att.sidestepLeft ? -0.4F : 0.6F, 0.0F, BIG_SWING).y
			: -right.y;

		anim.accumulatedPhase = anim.accumulatedPhase % Mth.TWO_PI;
		anim.oldAgeInTicks = age;
		anim.xRotOld = (float) TFMathUtil.interpolateToTarget(anim.xRotOld, right.x, dt, tau);
		anim.yRotOldRight = (float) TFMathUtil.interpolateToTarget(anim.yRotOldRight, right.y, dt, tau);
		anim.yRotOldLeft = (float) TFMathUtil.interpolateToTarget(anim.yRotOldLeft, targetLeftY, dt, tau);
		anim.zRotOld = (float) TFMathUtil.interpolateToTarget(anim.zRotOld, right.z, dt, tau);
		return new float[]{anim.xRotOld, anim.yRotOldRight, anim.yRotOldLeft, anim.zRotOld};
	}

	private static Vector3f calcWingRot(TravellersWingsAnimAttachment anim, double dt, float phaseDivisor, float xOff, float yOff, float zOff, Vector3f sinDiv) {
		anim.accumulatedPhase += dt / phaseDivisor;
		float sinT = (float) Math.sin(anim.accumulatedPhase);
		return new Vector3f(sinT / sinDiv.x + xOff, sinT / sinDiv.y + yOff, sinT / sinDiv.z + zOff);
	}

	@FunctionalInterface
	private interface BoneMutator {
		void mutate(String shortName, float[] pos, float[] rot);
	}

	private static final class BoneLayer {
		final String modelId;
		private final ElementHolder holder;
		private final TFBossModels.Model model;
		private final ItemDisplayElement[] displays;
		private final Matrix4f[] matrices;

		BoneLayer(ElementHolder holder, String modelId) {
			this.holder = holder;
			this.modelId = modelId;
			this.model = TFBossModels.get(modelId);
			this.displays = new ItemDisplayElement[this.model.bones().size()];
			this.matrices = new Matrix4f[this.displays.length];
			for (int i = 0; i < this.displays.length; i++) {
				this.matrices[i] = new Matrix4f();
				if (this.model.bones().get(i).model() != null) {
					this.displays[i] = TFBossVisual.display(holder);
				}
			}
		}

		void update(Matrix4f base, int color, BoneMutator mutator) {
			for (int i = 0; i < this.displays.length; i++) {
				TFBossModels.Bone bone = this.model.bones().get(i);
				float[] pos = bone.position().clone();
				float[] rot = bone.rotation().clone();
				float[] scale = bone.scale();
				String shortName = bone.name().substring(bone.name().lastIndexOf('/') + 1);
				mutator.mutate(shortName, pos, rot);
				Matrix4f m = this.matrices[i].set(bone.parent() < 0 ? base : this.matrices[bone.parent()]);
				m.translate(pos[0] / 16.0f, pos[1] / 16.0f, pos[2] / 16.0f)
					.rotateZYX(rot[2], rot[1], rot[0])
					.scale(scale[0], scale[1], scale[2]);
				ItemDisplayElement display = this.displays[i];
				if (display != null) {
					ItemStack stack = TFBossVisual.stack("twilightforest:polymer/entity/" + this.modelId + "/" + bone.name(), color);
					if (!ItemStack.matches(display.getItem(), stack)) display.setItem(stack);
					TFDisplay.transform(display, new Matrix4f(m).scale(bone.geometryScale()).rotateY(PI));
				}
			}
		}

		void destroy() {
			for (ItemDisplayElement d : this.displays) {
				if (d != null) this.holder.removeElement(d);
			}
		}
	}
}
