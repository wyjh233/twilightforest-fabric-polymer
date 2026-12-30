package twilightforest.compat.polymer;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;
import java.util.UUID;

/** 构建器与运行时按相同规则定位特殊模型，不依赖 JSON 字段的书写顺序。 */
public final class TFSpecialModelKey {
	private TFSpecialModelKey() {}
	public static String of(JsonObject definition) {
		return UUID.nameUUIDFromBytes(sorted(definition).toString().getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
	}
	private static JsonElement sorted(JsonElement value) {
		if (value.isJsonObject()) {
			JsonObject result = new JsonObject();
			for (String key : new TreeSet<>(value.getAsJsonObject().keySet())) result.add(key, sorted(value.getAsJsonObject().get(key)));
			return result;
		}
		if (value.isJsonArray()) {
			JsonArray result = new JsonArray();
			for (var entry : value.getAsJsonArray()) result.add(sorted(entry));
			return result;
		}
		return value;
	}
}
