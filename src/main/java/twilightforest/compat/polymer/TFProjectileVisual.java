package twilightforest.compat.polymer;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import twilightforest.entity.projectile.*;

/** Boss 弹丸使用原贴图或真实投掷物，不改变其伤害和反弹逻辑。 */
final class TFProjectileVisual {
	private final Entity entity;
	private final ItemDisplayElement display;

	static boolean supports(Entity entity) {
		if (entity instanceof IceSnowball) return false;
		return TFBossModels.mode(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath()).equals("item");
	}

	TFProjectileVisual(ElementHolder holder, Entity entity) {
		this.entity = entity;
		this.display = TFBossVisual.display(holder);
		if (entity instanceof LichBolt || entity instanceof TwilightWandBolt || entity instanceof LichBomb) {
			this.display.setBillboardMode(Display.BillboardConstraints.CENTER);
			this.display.setBrightness(new Brightness(15, 15));
			this.display.setItemDisplayContext(ItemDisplayContext.NONE);
		} else if (!(entity instanceof ThrownWep)) {
			this.display.setBillboardMode(Display.BillboardConstraints.CENTER);
			this.display.setItemDisplayContext(ItemDisplayContext.GROUND);
		}
		this.update();
	}

	void update() {
		ItemStack item;
		Matrix4f matrix = new Matrix4f();
		if (this.entity instanceof LichBolt || this.entity instanceof TwilightWandBolt) {
			item = TFBossVisual.stack("twilightforest:polymer/entity/lich_bolt", -1);
			matrix.translate(0, .125f, 0).scale(.5f);
		} else if (this.entity instanceof LichBomb) {
			item = new ItemStack(Items.MAGMA_CREAM);
			float pulse = ((float) Math.sin(this.entity.tickCount) + 1) * .5f;
			float flicker = 1 + (float) Math.sin(pulse * 100) * pulse * .01f;
			pulse *= pulse; pulse *= pulse;
			float xz = .5f * (1 + pulse * .4f) * flicker;
			float y = .5f * (1 + pulse * .1f) / flicker;
			matrix.translate(0, .125f, 0).scale(xz, y, xz);
		} else if (this.entity instanceof ThrownWep weapon) {
			item = weapon.getItem();
			this.display.setItemDisplayContext(ItemDisplayContext.GROUND);
			matrix.scale(1.25f).rotateY((float) Math.toRadians(weapon.getYRot() + 90)).rotateZ((float) Math.toRadians(weapon.tickCount * 10)).translate(-.5f, -.25f, 0);
		} else {
			item = ((ItemSupplier) this.entity).getItem();
		}
		if (this.entity.isInvisible() || this.entity.isRemoved()) item = ItemStack.EMPTY;
		if (!ItemStack.matches(this.display.getItem(), item)) this.display.setItem(item.copy());
		TFDisplay.transform(this.display, matrix.rotateY((float) Math.PI));
	}
}
