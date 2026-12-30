package twilightforest.compat.polymer;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import org.joml.Matrix4f;
import twilightforest.entity.boss.Lich;

import java.util.ArrayList;
import java.util.List;

/** 护盾数量直接跟随巫妖的真实护盾值，破盾不依赖客户端模组。 */
final class TFShieldVisual {
	private final ElementHolder holder;
	private final Lich lich;
	private final List<ItemDisplayElement> shields = new ArrayList<>();

	TFShieldVisual(ElementHolder holder, Lich lich) {
		this.holder = holder;
		this.lich = lich;
	}

	void update(Matrix4f base, boolean visible) {
		int count = visible ? Math.max(0, this.lich.getShieldStrength()) : 0;
		while (this.shields.size() < count) {
			ItemDisplayElement shield = TFBossVisual.display(this.holder);
			shield.setItem(TFBossVisual.stack("twilightforest:polymer/entity/lich_shield", -1));
			this.shields.add(shield);
		}
		while (this.shields.size() > count) this.holder.removeElement(this.shields.removeLast());
		float age = this.lich.tickCount;
		for (int i = 0; i < count; i++) {
			Matrix4f matrix = new Matrix4f(base)
				.rotateZ((float) Math.PI + (float) Math.cos(age / 5) / 4)
				.rotateY(-age / 5 + i * (float) (2 * Math.PI / count))
				.rotateX((float) Math.sin(age / 5) / 4).translate(0, -.15f, -.7f).rotateY((float) Math.PI);
			TFDisplay.transform(this.shields.get(i), matrix);
		}
	}
}
