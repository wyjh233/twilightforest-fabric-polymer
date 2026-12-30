package twilightforest.compat.polymer;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/** 原版船负责乘坐和操作，显示实体绘制原木材模型及真实划桨状态。 */
final class TFBoatVisual {
	private static final float PI = (float) Math.PI;
	private final AbstractBoat boat;
	private final TFBossModels.Model model;
	private final ItemDisplayElement[] displays;
	private final Matrix4f[] matrices;

	static boolean supports(Entity entity) {
		return entity instanceof AbstractBoat && (entity.getType() == EntityTypes.PALE_OAK_BOAT || entity.getType() == EntityTypes.PALE_OAK_CHEST_BOAT
			|| BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace().equals("twilightforest"));
	}

	TFBoatVisual(ElementHolder holder, AbstractBoat boat) {
		this.boat = boat;
		String key = BuiltInRegistries.ENTITY_TYPE.getKey(boat.getType()).getPath();
		if (boat.getType() == EntityTypes.PALE_OAK_BOAT || boat.getType() == EntityTypes.PALE_OAK_CHEST_BOAT) key = "polymer_" + key;
		this.model = TFBossModels.get(key);
		this.displays = new ItemDisplayElement[this.model.bones().size()];
		this.matrices = new Matrix4f[this.displays.length];
		for (int i = 0; i < this.displays.length; i++) {
			this.matrices[i] = new Matrix4f();
			var bone = this.model.bones().get(i);
			if (bone.model() != null) {
				this.displays[i] = TFBossVisual.display(holder);
				this.displays[i].setItem(TFBossVisual.stack(bone.model(), -1));
			}
		}
		this.update();
	}

	void update() {
		Matrix4f base = new Matrix4f().translation(0, .375f, 0).rotateY((float) Math.toRadians(180 - this.boat.getYRot()));
		float hurt = this.boat.getHurtTime();
		if (hurt > 0) base.rotateX((float) Math.toRadians(Math.sin(hurt) * hurt * Math.max(0, this.boat.getDamage()) / 10 * this.boat.getHurtDir()));
		float bubbles = this.boat.getBubbleAngle(1);
		if (!this.boat.isUnderWater() && bubbles != 0) base.rotate(new Quaternionf().setAngleAxis((float) Math.toRadians(bubbles), 1, 0, 1));
		base.scale(-1, -1, 1).rotateY(PI / 2);
		for (int i = 0; i < this.displays.length; i++) {
			var bone = this.model.bones().get(i);
			float[] position = bone.position(), rotation = bone.rotation().clone(), scale = bone.scale();
			if (bone.name().endsWith("_paddle")) {
				boolean right = bone.name().endsWith("right_paddle");
				float row = this.boat.getRowingTime(right ? 1 : 0, 1);
				rotation[0] = lerp(-PI / 3, -PI / 12, ((float) Math.sin(-row) + 1) / 2);
				rotation[1] = lerp(-PI / 4, PI / 4, ((float) Math.sin(-row + 1) + 1) / 2);
				if (right) rotation[1] = PI - rotation[1];
			}
			Matrix4f matrix = this.matrices[i].set(bone.parent() < 0 ? base : this.matrices[bone.parent()]);
			matrix.translate(position[0] / 16, position[1] / 16, position[2] / 16).rotateZYX(rotation[2], rotation[1], rotation[0]).scale(scale[0], scale[1], scale[2]);
			if (this.displays[i] != null) {
				TFDisplay.transform(this.displays[i], new Matrix4f(matrix).scale(bone.geometryScale()).rotateY(PI));
			}
		}
	}

	private static float lerp(float a, float b, float t) {return a + (b - a) * Math.clamp(t, 0, 1);}
}
