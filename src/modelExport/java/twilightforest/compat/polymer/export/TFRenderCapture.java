package twilightforest.compat.polymer.export;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;

import java.lang.reflect.*;
import java.util.*;

/** 构建时截取原渲染器提交的模型和矩阵，不创建窗口或执行 GPU 绘制。 */
final class TFRenderCapture {
	record Draw(ModelPart part, Matrix4f matrix, String texture, int color, boolean fullBright) {}
	private final List<Draw> draws = new ArrayList<>();
	private final SubmitNodeCollector collector = (SubmitNodeCollector) Proxy.newProxyInstance(
		SubmitNodeCollector.class.getClassLoader(), new Class<?>[]{SubmitNodeCollector.class}, this::submit);

	SubmitNodeCollector collector() {return this.collector;}
	List<Draw> draws() {return List.copyOf(this.draws);}

	@SuppressWarnings("unchecked")
	private Object submit(Object proxy, Method method, Object[] args) throws Throwable {
		if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
		if (method.getName().equals("order")) return proxy;
		if (method.getDeclaringClass() == Object.class) return switch (method.getName()) {
			case "toString" -> "TFRenderCapture";
			case "hashCode" -> System.identityHashCode(proxy);
			case "equals" -> proxy == args[0];
			default -> throw new UnsupportedOperationException(method.toString());
		};
		if (method.getName().equals("submitModelPart")) {
			int color = args.length == 8 ? (int) args[6] : args.length == 11 ? (int) args[8] : -1;
			this.add((ModelPart) args[0], (PoseStack) args[1], (RenderType) args[2], (int) args[3], color);
		} else if (method.getName().equals("submitModel")) {
			Model<Object> model = (Model<Object>) args[0];
			model.setupAnim(args[1]);
			if (!(args[3] instanceof RenderType)) throw new IllegalStateException("模型提交缺少渲染类型：" + method);
			this.add(model.root(), (PoseStack) args[2], (RenderType) args[3], (int) args[4], (int) args[6]);
		} else throw new IllegalStateException("模型导出尚未处理的绘制调用：" + method);
		return null;
	}

	@SuppressWarnings("unchecked")
	private static ModelPart snapshot(ModelPart part) throws Exception {
		var cubesField = ModelPart.class.getDeclaredField("cubes"); cubesField.setAccessible(true);
		var childrenField = ModelPart.class.getDeclaredField("children"); childrenField.setAccessible(true);
		Map<String, ModelPart> children = new LinkedHashMap<>();
		for (var child : ((Map<String, ModelPart>) childrenField.get(part)).entrySet()) children.put(child.getKey(), snapshot(child.getValue()));
		ModelPart copy = new ModelPart((List<ModelPart.Cube>) cubesField.get(part), children);
		copy.loadPose(part.storePose()); copy.visible = part.visible; copy.skipDraw = part.skipDraw;
		return copy;
	}

	private void add(ModelPart part, PoseStack pose, RenderType type, int light, int color) throws Exception {
		var stateField = RenderType.class.getDeclaredField("state"); stateField.setAccessible(true);
		Object state = stateField.get(type);
		var texturesField = state.getClass().getDeclaredField("textures"); texturesField.setAccessible(true);
		var textures = (Map<?, ?>) texturesField.get(state);
		Object texture = Objects.requireNonNull(textures.get("Sampler0"), "渲染器未提供主纹理：" + type);
		var location = texture.getClass().getDeclaredMethod("location"); location.setAccessible(true);
		String id = location.invoke(texture).toString().replace(":textures/", ":").replace(".png", "");
		this.draws.add(new Draw(snapshot(part), new Matrix4f(pose.last().pose()), id, color,
			light == 15728880 || type.toString().contains("emissive")));
	}
}
