package twilightforest.compat.polymer;

import com.google.gson.*;
import java.util.*;
import java.util.function.Function;

/** 按实际状态解析 variants、multipart 与带权模型，不依赖客户端模型加载器。 */
public final class TFBlockModelParser {
	private TFBlockModelParser() {}
	public record ModelRef(String model, int x, int y, boolean uvLock, int weight) {}

	public static List<List<ModelRef>> parse(JsonObject root, Map<String, String> state) {
		return parse(root, state, definition -> {throw new IllegalArgumentException("需要转换内联模型：" + definition);});
	}

	public static List<List<ModelRef>> parse(JsonObject root, Map<String, String> state, Function<JsonObject, String> inlineModels) {
		List<List<ModelRef>> result = new ArrayList<>();
		if (root.has("variants")) {
			for (var entry : root.getAsJsonObject("variants").entrySet()) {
				boolean matches = true;
				if (!entry.getKey().isEmpty()) for (String pair : entry.getKey().split(",")) {
					String[] parts = pair.split("=", 2);
					if (parts.length != 2 || !valueMatches(parts[1], state.get(parts[0]))) matches = false;
				}
				if (matches) { result.addAll(layers(entry.getValue(), inlineModels)); break; }
			}
		}
		if (root.has("multipart")) for (JsonElement element : root.getAsJsonArray("multipart")) {
			JsonObject part = element.getAsJsonObject();
			if (!part.has("when") || matches(part.getAsJsonObject("when"), state)) result.addAll(layers(part.get("apply"), inlineModels));
		}
		result.removeIf(List::isEmpty);
		return result.stream().map(List::copyOf).toList();
	}

	private static List<List<ModelRef>> layers(JsonElement element, Function<JsonObject, String> inlineModels) {
		if (element.isJsonArray()) {
			List<ModelRef> choices = new ArrayList<>();
			for (JsonElement child : element.getAsJsonArray()) {
				var group = layers(child, inlineModels);
				if (group.size() != 1) throw new IllegalArgumentException("带权候选不能包含多个复合图层：" + child);
				choices.addAll(group.getFirst());
			}
			return List.of(choices);
		}
		JsonObject object = element.getAsJsonObject();
		if (object.has("fabric:type")) {
			String type = object.get("fabric:type").getAsString();
			if (type.equals("fabric:composite")) {
				List<List<ModelRef>> layers = new ArrayList<>();
				for (JsonElement child : object.getAsJsonArray("models")) layers.addAll(layers(child, inlineModels));
				return layers;
			}
			if (type.equals("twilightforest:noise_varying")) return layers(object.get("models"), inlineModels);
			if (type.equals("twilightforest:giant_block")) return layers(object.get("source_model"), inlineModels);
			return List.of(List.of(reference(object, inlineModels.apply(object))));
		}
		return object.has("model") ? List.of(List.of(reference(object, object.get("model").getAsString()))) : List.of();
	}

	private static ModelRef reference(JsonObject object, String model) {
		return new ModelRef(model, object.has("x") ? object.get("x").getAsInt() : 0, object.has("y") ? object.get("y").getAsInt() : 0,
			object.has("uvlock") && object.get("uvlock").getAsBoolean(), object.has("weight") ? object.get("weight").getAsInt() : 1);
	}

	public static boolean matches(JsonObject condition, Map<String, String> state) {
		for (var entry : condition.entrySet()) {
			if (entry.getKey().equals("OR")) {
				boolean found = false;
				for (JsonElement child : entry.getValue().getAsJsonArray()) found |= matches(child.getAsJsonObject(), state);
				if (!found) return false;
			} else if (entry.getKey().equals("AND")) {
				for (JsonElement child : entry.getValue().getAsJsonArray()) if (!matches(child.getAsJsonObject(), state)) return false;
			} else if (!valueMatches(entry.getValue().getAsString(), state.get(entry.getKey()))) return false;
		}
		return true;
	}
	private static boolean valueMatches(String expected, String actual) {
		return actual != null && Arrays.asList(expected.split("\\|", -1)).contains(actual);
	}
}
