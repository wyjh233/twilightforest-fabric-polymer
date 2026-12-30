package twilightforest.compat.polymer;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import twilightforest.entity.MagicPainting;
import twilightforest.entity.MagicPaintingVariant;
import twilightforest.entity.MagicPaintingVariant.Layer.OpacityModifier;
import twilightforest.entity.MagicPaintingVariant.Layer.Parallax;

import java.util.ArrayList;
import java.util.List;

/**
 * 为 {@link MagicPainting} 在原版客户端渲染画框背面与全部动态分层，
 * 支持全亮图层、视差位移（线性/正弦/近距离观察角）与不透明度条件（天气、昼夜、正弦时间、距离、手持物品等）。
 */
final class TFMagicPaintingVisual {
	private static final float PI = (float) Math.PI;
	private static final float DAY_LENGTH = 24000.0F;
	private static final JsonObject MANIFEST = TFResourcePack.read("assets/twilightforest/polymer_entities/magic_paintings.json");

	private final ElementHolder holder;
	private final MagicPainting painting;
	private final ItemDisplayElement backDisplay;
	private final List<ItemDisplayElement> layerDisplays = new ArrayList<>();
	private Identifier currentVariantId;
	private JsonObject variantMeta;

	TFMagicPaintingVisual(ElementHolder holder, MagicPainting painting) {
		this.holder = holder;
		this.painting = painting;
		this.backDisplay = createDisplay(holder);
		this.update();
	}

	private static ItemDisplayElement createDisplay(ElementHolder holder) {
		ItemDisplayElement el = new ItemDisplayElement();
		el.setItemDisplayContext(ItemDisplayContext.NONE);
		el.setInterpolationDuration(1);
		el.setTeleportDuration(1);
		el.setViewRange(3);
		holder.addElement(el);
		return el;
	}

	void update() {
		MagicPaintingVariant variant = this.painting.getVariant().value();
		Identifier variantId = MagicPaintingVariant.getVariantIdentifier(this.painting.level().registryAccess(), variant);
		if (!variantId.equals(this.currentVariantId)) {
			rebuild(variantId);
		}
		if (this.variantMeta == null) return;

		boolean visible = !this.painting.isInvisible() && !this.painting.isRemoved();
		Direction dir = this.painting.getDirection();
		Vec3 center = this.painting.getBoundingBox().getCenter().subtract(this.painting.position());
		float scale = this.variantMeta.get("scale").getAsFloat();
		float yaw = (float) Math.toRadians(180.0F - dir.get2DDataValue() * 90.0F);

		Matrix4f base = new Matrix4f()
			.translation((float) center.x, (float) center.y, (float) center.z)
			.rotateY(yaw)
			.scale(scale);

		if (visible) {
			setItemIfChanged(this.backDisplay, TFBossVisual.stack(this.variantMeta.get("back_item").getAsString(), -1));
			TFDisplay.transform(this.backDisplay, new Matrix4f(base).rotateY(PI));
		} else {
			setItemIfChanged(this.backDisplay, ItemStack.EMPTY);
		}

		Player nearest = this.painting.level().getNearestPlayer(this.painting, 24.0);
		JsonArray layersJson = this.variantMeta.getAsJsonArray("layers");
		List<MagicPaintingVariant.Layer> layers = variant.layers();
		for (int i = 0; i < this.layerDisplays.size(); i++) {
			ItemDisplayElement el = this.layerDisplays.get(i);
			JsonObject layerMeta = layersJson.get(i).getAsJsonObject();
			MagicPaintingVariant.Layer layer = i < layers.size() ? layers.get(i) : null;
			float alpha = visible && layer != null ? computeAlpha(layer.opacityModifier(), nearest) : 0.0f;
			if (alpha <= 0.05f) {
				setItemIfChanged(el, ItemStack.EMPTY);
				continue;
			}
			int argb = (Math.clamp(Math.round(alpha * 255f), 0, 255) << 24) | 0xFFFFFF;
			setItemIfChanged(el, TFBossVisual.stack(layerMeta.get("item").getAsString(), argb));
			el.setBrightness(layerMeta.get("fullbright").getAsBoolean() ? new Brightness(15, 15) : null);

			// 视差图层沿画框平面进行轻微动态位移（保持在画框内部避免溢出边框）
			float px = 0f, py = 0f;
			if (layer != null && layer.parallax() != null) {
				float[] shift = computeParallaxShift(layer.parallax(), variant, nearest);
				px = shift[0];
				py = shift[1];
			}
			Matrix4f layerPose = new Matrix4f(base)
				.translate(px / scale, py / scale, 0f)
				.rotateY(PI);
			TFDisplay.transform(el, layerPose);
		}
	}

	private void rebuild(Identifier variantId) {
		this.currentVariantId = variantId;
		for (ItemDisplayElement el : this.layerDisplays) {
			this.holder.removeElement(el);
		}
		this.layerDisplays.clear();
		if (MANIFEST == null || !MANIFEST.has(variantId.toString())) {
			this.variantMeta = null;
			return;
		}
		this.variantMeta = MANIFEST.getAsJsonObject(variantId.toString());
		int count = this.variantMeta.getAsJsonArray("layers").size();
		for (int i = 0; i < count; i++) {
			this.layerDisplays.add(createDisplay(this.holder));
		}
	}

	private float[] computeParallaxShift(Parallax parallax, MagicPaintingVariant variant, Player nearest) {
		double maxX = Math.max(0.0, (parallax.width() - variant.width()) / 32.0) * 0.08;
		double maxY = Math.max(0.0, (parallax.height() - variant.height()) / 32.0) * 0.08;
		if (maxX == 0.0 && maxY == 0.0) return new float[]{0f, 0f};
		double age = this.painting.tickCount;
		return switch (parallax.type()) {
			case SINE_TIME -> new float[]{
				(float) (Math.sin(age * parallax.multiplier()) * maxX),
				(float) (-Math.cos(age * parallax.multiplier()) * maxY)
			};
			case LINEAR_TIME -> {
				double phase = (age * parallax.multiplier()) % 2.0;
				double norm = phase > 1.0 ? 2.0 - phase : phase;
				yield new float[]{(float) ((norm * 2.0 - 1.0) * maxX), 0f};
			}
			case VIEW_ANGLE -> {
				if (nearest == null) yield new float[]{0f, 0f};
				Vec3 cam = nearest.getEyePosition();
				Vec3 paintPos = this.painting.position().relative(this.painting.getDirection().getOpposite(), 1.0);
				double dx = cam.x - paintPos.x, dy = cam.y - paintPos.y, dz = cam.z - paintPos.z;
				double yRot = Mth.wrapDegrees((float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F - this.painting.getYRot());
				double xRot = Mth.wrapDegrees((float) (-Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * (180.0 / Math.PI)));
				yield new float[]{
					(float) Mth.clamp(yRot * parallax.multiplier() * maxX, -maxX, maxX),
					(float) Mth.clamp(-xRot * parallax.multiplier() * maxY, -maxY, maxY)
				};
			}
		};
	}

	private float computeAlpha(OpacityModifier mod, Player nearest) {
		if (mod == null) return 1.0F;
		var level = this.painting.level();
		float a = 1.0F;
		switch (mod.type()) {
			case DISTANCE -> a = nearest == null ? 0.0F : fromTo(mod.from(), mod.to(), (float) nearest.getEyePosition().distanceTo(this.painting.position()));
			case WEATHER -> a = level.getRainLevel(1.0F);
			case STORM -> a = (level.getRainLevel(1.0F) + level.getThunderLevel(1.0F)) * 0.5F;
			case LIGHTNING -> a = level.isThundering() ? 0.35F : 0.0F;
			case DAY_TIME -> {
				float time = level.getDefaultClockTime() % 24000L;
				if (mod.from() < mod.to()) {
					a = 1.0F - Math.abs(((time - mod.from()) / (mod.to() - mod.from())) - 0.5F) * 2.0F;
				} else {
					if (time < mod.to()) time += DAY_LENGTH;
					a = 1.0F - Math.abs(((time - mod.from()) / (mod.to() + DAY_LENGTH - mod.from())) - 0.5F) * 2.0F;
				}
			}
			case SINE_TIME -> a = (float) Math.sin(this.painting.tickCount * mod.multiplier()) * 0.5F + 0.5F;
			case HEALTH -> a = nearest == null ? 1.0F : fromTo(mod.from(), mod.to(), nearest.getHealth());
			case HUNGER -> a = nearest == null ? 1.0F : fromTo(mod.from(), mod.to(), (float) nearest.getFoodData().getFoodLevel());
			case HOLDING_ITEM -> a = nearest != null && nearest.isHolding(mod::matches) ? 1.0F : 0.0F;
			case MOB_EFFECT_CATEGORY -> {
				boolean found = false;
				if (nearest != null && mod.effectCategory().isPresent()) {
					for (MobEffectInstance effect : nearest.getActiveEffects()) {
						if (effect.getEffect().value().getCategory() == mod.effectCategory().get()) {
							found = true;
							break;
						}
					}
				}
				a = found ? 1.0F : 0.0F;
			}
		}
		a = Mth.clamp(a, 0.0F, 1.0F);
		if (mod.type().powerOfMultiplier()) a = (float) Math.pow(a, mod.multiplier());
		if (mod.invert()) a = 1.0F - a;
		return a * (mod.max() - mod.min()) + mod.min();
	}

	private static float fromTo(float from, float to, float value) {
		return from < to ? (value - from) / (to - from) : (from - value) / (from - to);
	}

	private static void setItemIfChanged(ItemDisplayElement display, ItemStack next) {
		if (!ItemStack.matches(display.getItem(), next)) {
			display.setItem(next.copy());
		}
	}
}
