package twilightforest.compat.polymer;

import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import twilightforest.TFCommon;
import java.util.Objects;
import java.util.function.ToIntFunction;

/** 原版客户端不接收静态实体注册表重排，必须保留目标版本的全部原始编号。 */
final class TFVanillaEntityIds {
	private TFVanillaEntityIds() {}
	static void validate() {
		JsonObject expected = Objects.requireNonNull(TFResourcePack.read("assets/twilightforest/polymer_entities/vanilla_entity_ids.json"));
		validate(expected, name -> {
			Identifier id = Identifier.parse(name);
			return BuiltInRegistries.ENTITY_TYPE.containsKey(id) ? BuiltInRegistries.ENTITY_TYPE.getId(BuiltInRegistries.ENTITY_TYPE.getValue(id)) : -1;
		});
		TFCommon.LOGGER.info("已校验 {} 个原版实体的网络编号。", expected.size());
	}

	static void validate(JsonObject expected, ToIntFunction<String> actualId) {
		for (var entry : expected.entrySet()) {
			int actual = actualId.applyAsInt(entry.getKey());
			if (actual != entry.getValue().getAsInt()) throw new IllegalStateException(
				"原版实体注册表被重排：" + entry.getKey() + "，客户端编号 " + entry.getValue() + "，服务端编号 " + actual);
		}
	}
}
