package twilightforest.compat.polymer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;
import twilightforest.TFCommon;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 罐子盖子物品到模型路径的服务端安全映射，与客户端 {@code JarRenderer.LID_LOCATION_LIST} 保持严格一致。
 */
public final class TFJarLids {
	public static final Map<Identifier, String> ITEM_TO_MODEL;

	static {
		Map<Identifier, String> map = new LinkedHashMap<>();
		tf(map, "mangrove_log");
		tf(map, "canopy_log");
		tf(map, "dark_log");
		tf(map, "mining_log");
		tf(map, "sorting_log");
		tf(map, "time_log");
		tf(map, "transformation_log");
		tf(map, "twilight_oak_log");
		mc(map, "acacia_log", "acacia_log");
		mc(map, "birch_log", "birch_log");
		mc(map, "cherry_log", "cherry_log");
		mc(map, "dark_oak_log", "dark_oak_log");
		mc(map, "jungle_log", "jungle_log");
		mc(map, "mangrove_log", "vanilla_mangrove_log");
		mc(map, "oak_log", "oak_log");
		mc(map, "spruce_log", "spruce_log");
		mc(map, "crimson_stem", "crimson_stem");
		mc(map, "warped_stem", "warped_stem");
		mc(map, "pale_oak_log", "pale_oak_log");
		mc(map, "poplar_log", "poplar_log");
		tf(map, "stripped_mangrove_log");
		tf(map, "stripped_canopy_log");
		tf(map, "stripped_dark_log");
		tf(map, "stripped_mining_log");
		tf(map, "stripped_sorting_log");
		tf(map, "stripped_time_log");
		tf(map, "stripped_transformation_log");
		tf(map, "stripped_twilight_oak_log");
		mc(map, "stripped_acacia_log", "stripped_acacia_log");
		mc(map, "stripped_birch_log", "stripped_birch_log");
		mc(map, "stripped_cherry_log", "stripped_cherry_log");
		mc(map, "stripped_dark_oak_log", "stripped_dark_oak_log");
		mc(map, "stripped_jungle_log", "stripped_jungle_log");
		mc(map, "stripped_mangrove_log", "vanilla_stripped_mangrove_log");
		mc(map, "stripped_oak_log", "stripped_oak_log");
		mc(map, "stripped_spruce_log", "stripped_spruce_log");
		mc(map, "stripped_crimson_stem", "stripped_crimson_stem");
		mc(map, "stripped_warped_stem", "stripped_warped_stem");
		mc(map, "stripped_pale_oak_log", "stripped_pale_oak_log");
		mc(map, "stripped_poplar_log", "stripped_poplar_log");
		tf(map, "cinder_log");
		mc(map, "pumpkin", "pumpkin");
		mc(map, "bamboo_block", "bamboo_block");
		mc(map, "stripped_bamboo_block", "stripped_bamboo_block");
		ITEM_TO_MODEL = Collections.unmodifiableMap(map);
	}

	private TFJarLids() {}

	private static void tf(Map<Identifier, String> map, String path) {
		map.put(TFCommon.prefix(path), path);
	}

	private static void mc(Map<Identifier, String> map, String itemPath, String modelPath) {
		map.put(Identifier.withDefaultNamespace(itemPath), modelPath);
	}

	@Nullable
	public static String modelPath(@Nullable Item lid) {
		if (lid == null) return null;
		return ITEM_TO_MODEL.get(BuiltInRegistries.ITEM.getKey(lid));
	}

	@Nullable
	public static String modelLocation(@Nullable Item lid) {
		String path = modelPath(lid);
		return path == null ? null : "twilightforest:block/lid/" + path;
	}
}
