package twilightforest.compat.polymer.export;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** 根据实际渲染器注册表建立转换目录；未识别的模型必须让构建失败。 */
final class TFEntityModelCatalog {
	record Entry(String id, String mode, String layer, String texture, float scale, String babyLayer) {}
	private static final Path JAVA = Path.of("src/main/java/twilightforest");
	private static final Map<String, String> LAYERS = Map.ofEntries(
		Map.entry("lich_minion", "LICH_MINION"), Map.entry("redcap_sapper", "REDCAP"), Map.entry("winter_wolf", "WINTER_WOLF"),
		Map.entry("giant_miner", "GIANT_MINER"), Map.entry("armored_giant", "ARMORED_GIANT"), Map.entry("snow_guardian", "NOOP"),
		Map.entry("swarm_spider", "SWARM_SPIDER"), Map.entry("king_spider", "KING_SPIDER"), Map.entry("hedge_spider", "HEDGE_SPIDER"),
		Map.entry("carminite_broodling", "CARMINITE_BROODLING"));
	private static final Map<String, String> TEXTURES = Map.ofEntries(
		Map.entry("lich_minion", "minecraft:entity/zombie/zombie"), Map.entry("loyal_zombie", "minecraft:entity/zombie/zombie"),
		Map.entry("rising_zombie", "minecraft:entity/zombie/zombie"), Map.entry("snow_guardian", "minecraft:entity/zombie/zombie"),
		Map.entry("hostile_wolf", "minecraft:entity/wolf/wolf"), Map.entry("tiny_bird", "twilightforest:entity/tinybirdred"),
		Map.entry("dwarf_rabbit", "twilightforest:entity/bunnybrown"), Map.entry("giant_miner", "minecraft:entity/player/wide/steve"),
		Map.entry("armored_giant", "minecraft:entity/player/wide/steve"), Map.entry("protection_box", "twilightforest:entity/protectionbox"));

	static List<Entry> entries() throws Exception {
		String source = Files.readString(JAVA.resolve("TFClient.java"));
		String body = source.substring(source.indexOf("EntityRenderers.register("), source.indexOf("BlockEntityRenderers.register("));
		Map<String, String> registryNames = new HashMap<>();
		Matcher names = Pattern.compile("(?m)^\\s*public static final .*?\\b([A-Z_]+)\\s*=\\s*\\w+\\(\"([^\"]+)\"").matcher(Files.readString(JAVA.resolve("init/TFEntities.java")));
		while (names.find()) registryNames.put(names.group(1), names.group(2));
		List<Entry> result = new ArrayList<>();
		Matcher registrations = Pattern.compile("EntityRenderers\\.register\\(TFEntities\\.([A-Z_]+)\\.value\\(\\), (.+)\\);").matcher(body);
		while (registrations.find()) {
			String id = Objects.requireNonNull(registryNames.get(registrations.group(1)), "缺少实体注册标识：" + registrations.group(1)), constructor = registrations.group(2);
			String renderer = first(constructor, "([A-Z]\\w+)::new", first(constructor, "new ([A-Z]\\w+)", ""));
			String mode = switch (renderer) {
				case "NoopRenderer" -> "hidden";
				case "MagicPaintingRenderer" -> "painting";
				case "FallingIceRenderer", "ThrownIceRenderer", "ThrownBlockRenderer", "SlideBlockRenderer" -> "block";
				case "DefaultArrowRenderer" -> "arrow";
				case "ThrownItemRenderer", "CustomProjectileTextureRenderer", "ThrownWepRenderer" -> "item";
				case "BoatRenderer" -> "boat";
				default -> "geometry";
			};
			if (!mode.equals("geometry") && !mode.equals("boat")) {result.add(new Entry(id, mode, "", "", 1, "")); continue;}
			String rendererSource = constructor + rendererSource(renderer, new HashSet<>());
			String layer = LAYERS.getOrDefault(id, first(rendererSource, "TFModelLayers\\.([A-Z_]+)", ""));
			String texture = TEXTURES.getOrDefault(id, texture(rendererSource));
			if (mode.equals("boat")) texture = "twilightforest:entity/" + (id.contains("_chest_boat") ? "chest_boat/" : "boat/") + id.replace("_chest_boat", "").replace("_boat", "");
			float scale = switch (id) {case "giant_miner", "armored_giant" -> 4; case "carminite_ghastguard" -> 4.5f; default -> 1;};
			if (renderer.equals("TFSpiderRenderer")) scale = Float.parseFloat(first(constructor, ", ([0-9.]+)[Ff]?\\)$", "1"));
			String baby = rendererSource.contains("TFModelLayers." + layer + "_BABY") ? layer + "_BABY" : "";
			if (id.equals("lich_minion") && baby.isEmpty()) baby = "LOYAL_ZOMBIE_BABY";
			if (layer.isEmpty() || texture.isEmpty()) throw new IllegalStateException("缺少实体转换定义：" + id + " / " + renderer);
			result.add(new Entry(id, mode, layer, texture, scale, baby));
		}
		if (result.size() != registryNames.size() || result.stream().map(Entry::id).distinct().count() != registryNames.size())
			throw new IllegalStateException("实体渲染目录与实际注册表不一致：" + result.size() + "/" + registryNames.size());
		return result;
	}

	private static String rendererSource(String name, Set<String> seen) throws Exception {
		Path file = JAVA.resolve("client/renderer/entity/" + name + ".java");
		if (!seen.add(name) || !Files.exists(file)) return "";
		String source = Files.readString(file);
		String parent = first(source, "extends ([A-Z]\\w+)", "");
		return source + rendererSource(parent, seen);
	}

	private static String texture(String source) {
		String result = first(source, "getModelTexture\\(\\\"([^\\\"]+)\\\"\\)", "");
		if (!result.isEmpty()) return "twilightforest:entity/" + result.replace(".png", "");
		result = first(source, "Identifier\\.withDefaultNamespace\\(\\\"textures/([^\\\"]+)\\.png\\\"\\)", "");
		if (!result.isEmpty()) return "minecraft:" + result;
		result = first(source, "\\\"([^\\\"]+\\.png)\\\"", "");
		return result.isEmpty() ? "" : "twilightforest:entity/" + result.replace(".png", "");
	}

	private static String first(String source, String expression, String fallback) {
		Matcher matcher = Pattern.compile(expression).matcher(source);
		return matcher.find() ? matcher.group(1) : fallback;
	}
}
