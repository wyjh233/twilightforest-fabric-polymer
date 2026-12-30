package twilightforest.compat.polymer;

import com.mojang.math.MatrixUtil;
import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.DisplayElement;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix3f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.List;
import java.util.function.Consumer;

/**
 * 虚拟展示项的公共构造器与稳定变换写入器。
 *
 * <p>原版客户端不认识模组物品，展示实体必须使用原版物品作为载体。这里统一把
 * 原始物品模型包装成 {@code minecraft:item_model}，并只复制会影响外观的组件，
 * 避免把模组注册表引用发送给客户端。</p>
 */
public final class TFDisplay {
	private static final float TRANSFORM_EPSILON = 1.0e-5f;
	private static final float ORTHOGONAL_EPSILON = 1.0e-4f;
	private static final float SCALE_MIN = 1.0e-6f;

	private static final List<DataComponentType<?>> VISUAL_COMPONENTS = List.of(
		DataComponents.CUSTOM_MODEL_DATA,
		DataComponents.DYED_COLOR,
		DataComponents.POTION_CONTENTS,
		DataComponents.BANNER_PATTERNS,
		DataComponents.PROFILE,
		DataComponents.FIREWORKS,
		DataComponents.FIREWORK_EXPLOSION,
		DataComponents.POT_DECORATIONS,
		DataComponents.TRIM,
		DataComponents.DAMAGE,
		DataComponents.MAX_DAMAGE,
		DataComponents.ENCHANTMENT_GLINT_OVERRIDE
	);

	private TFDisplay() {
	}

	/** 创建一个不会插值抖动、适合骨骼和方块内容展示的显示元素。 */
	public static ItemDisplayElement element(ElementHolder holder) {
		ItemDisplayElement display = new ItemDisplayElement();
		display.setItemDisplayContext(ItemDisplayContext.NONE);
		display.setInterpolationDuration(1);
		display.setTeleportDuration(1);
		display.setViewRange(4);
		holder.addElement(display);
		return display;
	}

	/**
	 * 以稳定分解写入展示实体的变换矩阵，并仅在姿态确实变化时触发客户端插值。
	 *
	 * <p>原版 {@code Display} 客户端收到仅含 {@code START_INTERPOLATION} 的同步包时，
	 * 只会重置插值起始刻而不刷新 {@code renderState}，导致静止实体的骨骼持续以 20Hz 重放
	 * 最后一帧插值并震颤。这里对正交正缩放矩阵直接提取精确平移/旋转/缩放（右旋转固定为单位四元数），
	 * 对齐四元数半球符号并做死区过滤，无变化时不标脏、不发包、不重启插值。</p>
	 */
	public static void transform(DisplayElement display, Matrix4fc matrix) {
		if (applyTransform(
			matrix,
			display.getTranslation(),
			display.getLeftRotation(),
			display.getScale(),
			display.getRightRotation(),
			display::setTranslation,
			display::setLeftRotation,
			display::setScale,
			display::setRightRotation
		)) {
			display.startInterpolationIfDirty();
		}
	}

	static boolean applyTransform(
		Matrix4fc matrix,
		Vector3fc prevTrans, Quaternionfc prevLeft, Vector3fc prevScale, Quaternionfc prevRight,
		Consumer<Vector3f> setTrans, Consumer<Quaternionf> setLeft, Consumer<Vector3f> setScale, Consumer<Quaternionf> setRight
	) {
		Vector3f translation = new Vector3f();
		Quaternionf leftRotation = new Quaternionf();
		Vector3f scale = new Vector3f();
		Quaternionf rightRotation = new Quaternionf();
		decomposeStable(matrix, translation, leftRotation, scale, rightRotation);

		if (prevLeft != null && prevLeft.dot(leftRotation) < 0.0f) {
			leftRotation.set(-leftRotation.x, -leftRotation.y, -leftRotation.z, -leftRotation.w);
		}
		if (prevRight != null && prevRight.dot(rightRotation) < 0.0f) {
			rightRotation.set(-rightRotation.x, -rightRotation.y, -rightRotation.z, -rightRotation.w);
		}
		cleanZero(translation);
		cleanZero(scale);
		cleanZero(leftRotation);
		cleanZero(rightRotation);

		boolean changed = false;
		if (prevTrans == null || !approxEqual(prevTrans, translation)) {
			setTrans.accept(translation);
			changed = true;
		}
		if (prevLeft == null || !approxEqual(prevLeft, leftRotation)) {
			setLeft.accept(leftRotation);
			changed = true;
		}
		if (prevScale == null || !approxEqual(prevScale, scale)) {
			setScale.accept(scale);
			changed = true;
		}
		if (prevRight == null || !approxEqual(prevRight, rightRotation)) {
			setRight.accept(rightRotation);
			changed = true;
		}
		return changed;
	}

	/** 对正交正缩放变换直接精确分解，避免 Jacobi SVD 的近似误差与 45° 退化跳变；剪切或负行列式反射回退至 SVD。 */
	static void decomposeStable(Matrix4fc matrix, Vector3f translation, Quaternionf leftRotation, Vector3f scale, Quaternionf rightRotation) {
		float m33 = matrix.m33();
		float invW = m33 != 0.0f ? 1.0f / m33 : 1.0f;
		matrix.getTranslation(translation).mul(invW);
		Matrix3f linear = new Matrix3f(matrix).scale(invW);
		Vector3f c0 = linear.getColumn(0, new Vector3f());
		Vector3f c1 = linear.getColumn(1, new Vector3f());
		Vector3f c2 = linear.getColumn(2, new Vector3f());
		float sx = c0.length();
		float sy = c1.length();
		float sz = c2.length();
		float det = linear.determinant();
		if (sx > SCALE_MIN && sy > SCALE_MIN && sz > SCALE_MIN && det > 0.0f) {
			c0.div(sx);
			c1.div(sy);
			c2.div(sz);
			if (Math.abs(c0.dot(c1)) < ORTHOGONAL_EPSILON
				&& Math.abs(c1.dot(c2)) < ORTHOGONAL_EPSILON
				&& Math.abs(c2.dot(c0)) < ORTHOGONAL_EPSILON) {
				Matrix3f rot = new Matrix3f(c0, c1, c2);
				leftRotation.setFromNormalized(rot).normalize();
				scale.set(sx, sy, sz);
				rightRotation.identity();
				return;
			}
		}
		MatrixUtil.svdDecompose(matrix, translation, leftRotation, scale, rightRotation);
	}

	private static boolean approxEqual(Vector3fc a, Vector3fc b) {
		return Math.abs(a.x() - b.x()) <= TRANSFORM_EPSILON
			&& Math.abs(a.y() - b.y()) <= TRANSFORM_EPSILON
			&& Math.abs(a.z() - b.z()) <= TRANSFORM_EPSILON;
	}

	private static boolean approxEqual(Quaternionfc a, Quaternionfc b) {
		return Math.abs(a.x() - b.x()) <= TRANSFORM_EPSILON
			&& Math.abs(a.y() - b.y()) <= TRANSFORM_EPSILON
			&& Math.abs(a.z() - b.z()) <= TRANSFORM_EPSILON
			&& Math.abs(a.w() - b.w()) <= TRANSFORM_EPSILON;
	}

	private static void cleanZero(Vector3f v) {
		v.set(cleanZero(v.x), cleanZero(v.y), cleanZero(v.z));
	}

	private static void cleanZero(Quaternionf q) {
		q.set(cleanZero(q.x), cleanZero(q.y), cleanZero(q.z), cleanZero(q.w));
	}

	private static float cleanZero(float v) {
		return v == 0.0f ? 0.0f : v;
	}

	/** 使用构建期导出的骨骼模型创建展示物品。 */
	public static ItemStack model(String model) {
		return TFBossVisual.stack(model, -1);
	}

	/**
	 * 把任意服务端物品转换成原版客户端可以解析的展示物品。
	 *
	 * <p>基础物品固定为纸；真正的模型由 {@code ITEM_MODEL} 指向资源包中的物品定义。
	 * 对没有资源定义的模组物品回退到它对应的原版载体模型。</p>
	 */
	public static ItemStack item(ItemStack source) {
		return item(source, null);
	}

	public static ItemStack item(ItemStack source, @org.jetbrains.annotations.Nullable net.minecraft.core.HolderLookup.Provider lookup) {
		if (source.isEmpty()) return ItemStack.EMPTY;
		Item item = source.getItem();
		Identifier model = BuiltInRegistries.ITEM.getKey(item);
		if (model == null || model.getNamespace().equals(twilightforest.TFCommon.ID) && !TFItemOverlay.hasDefinition(item)) {
			Item carrier = TFItemOverlay.INSTANCE.getPolymerItem(source, null);
			model = BuiltInRegistries.ITEM.getKey(carrier);
		}
		ItemStack out = new ItemStack(Items.PAPER);
		if (model == null) return out;
		out.set(DataComponents.ITEM_MODEL, model);
		for (DataComponentType<?> type : VISUAL_COMPONENTS) copy(out, source, type);
		if (model.getNamespace().equals(twilightforest.TFCommon.ID)) {
			TFItemOverlay.applyVisualCustomModelData(out, source, null, lookup);
		}
		return out;
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void copy(ItemStack out, ItemStack source, DataComponentType type) {
		if (source.has(type)) out.set(type, source.get(type));
	}
}
