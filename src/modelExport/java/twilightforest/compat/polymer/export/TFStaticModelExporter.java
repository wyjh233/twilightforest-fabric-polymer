package twilightforest.compat.polymer.export;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import twilightforest.block.AbstractSkullCandleBlock;
import twilightforest.client.model.entity.*;
import twilightforest.client.renderer.block.*;
import twilightforest.client.state.block.MoonwormRenderState;
import twilightforest.compat.polymer.TFJarLids;
import twilightforest.compat.polymer.TFSpecialModelKey;

import java.nio.file.*;
import java.util.*;
import java.util.function.Supplier;

/** 从原始特殊渲染方法生成原版模型节点，物品与世界方块共用同一份几何。 */
final class TFStaticModelExporter {
	private static Map<String, Supplier<LayerDefinition>> factories;
	private static final JsonObject ITEMS = new JsonObject(), BLOCKS = new JsonObject();
	private static final Map<String, String> TROPHIES = Map.of(
		"naga", "NagaModel", "lich", "LichModel", "minoshroom", "MinoshroomModel", "hydra", "HydraHeadModel",
		"knight_phantom", "KnightPhantomModel", "ur_ghast", "UrGhastModel", "alpha_yeti", "AlphaYetiModel",
		"snow_queen", "SnowQueenModel", "quest_ram", "QuestRamModel");

	static void export(Map<String, Supplier<LayerDefinition>> layers) throws Exception {
		factories = layers;
		for (String root : List.of("src/main/resources", "src/generated/resources")) {
			Path directory = Path.of(root, "assets/twilightforest/items");
			if (!Files.exists(directory)) continue;
			try (var paths = Files.walk(directory)) {
				for (Path path : paths.filter(file -> file.toString().endsWith(".json")).sorted().toList())
					scan(JsonParser.parseString(Files.readString(path)));
			}
		}
		verifyJarLidCatalog();
		for (String trophy : new TreeSet<>(TROPHIES.keySet())) {
			BLOCKS.addProperty(trophy + "_trophy", exportTrophy(trophy, false));
			BLOCKS.addProperty(trophy + "_wall_trophy", exportTrophy(trophy, true));
		}
		for (String bug : List.of("firefly", "cicada", "moonworm")) {
			TFRenderCapture capture = bug(bug);
			String id = "special/block/" + bug;
			TFModelExporter.scene(id, capture.draws()); BLOCKS.addProperty(bug, id);
		}
		exportChests();
		for (var light : twilightforest.enums.BrazierLight.values()) {
			var model = new twilightforest.client.model.block.BrazierModel(root("BRAZIER"));
			var state = new twilightforest.client.state.block.BrazierRenderState(); state.light = light;
			TFRenderCapture capture = new TFRenderCapture();
			BrazierRenderer.submitBrazier(model, state, new PoseStack(), capture.collector(), null);
			String id = "special/block/brazier_" + light.getSerializedName();
			TFModelExporter.scene(id, capture.draws()); BLOCKS.addProperty("brazier#" + light.getSerializedName(), id);
			if (!light.isLit()) BLOCKS.addProperty("brazier", id);
		}
		JsonObject manifest = new JsonObject(); manifest.add("items", ITEMS); manifest.add("blocks", BLOCKS);
		TFModelExporter.write("assets/twilightforest/polymer_entities/special.json", manifest);
		System.out.println("已转换原始特殊渲染：" + ITEMS.size() + " 个物品节点，" + BLOCKS.size() + " 个世界模型");
	}

	private static void scan(JsonElement element) throws Exception {
		if (element.isJsonObject()) {
			JsonObject object = element.getAsJsonObject();
			if (object.has("type") && object.get("type").getAsString().equals("minecraft:special")) {
				String type = object.getAsJsonObject("model").get("type").getAsString();
				if (type.startsWith("twilightforest:")) exportItem(object);
			}
			for (var child : object.entrySet()) scan(child.getValue());
		} else if (element.isJsonArray()) for (var child : element.getAsJsonArray()) scan(child);
	}

	private static void exportItem(JsonObject definition) throws Exception {
		String key = TFSpecialModelKey.of(definition);
		if (ITEMS.has(key)) return;
		String type = definition.getAsJsonObject("model").get("type").getAsString().substring("twilightforest:".length());
		if (type.equals("candelabra")) {
			ITEMS.add(key, exportCandelabraItem(definition.get("base").getAsString()));
			return;
		}
		if (type.equals("skull_candle")) {
			ITEMS.add(key, exportSkullCandleItem(definition.getAsJsonObject("model").get("kind").getAsString(), definition.get("base").getAsString()));
			return;
		}
		if (type.equals("mason_jar")) {
			String defaultLid = definition.getAsJsonObject("model").has("default_lid")
				? definition.getAsJsonObject("model").get("default_lid").getAsString()
				: null;
			ITEMS.add(key, exportMasonJarItem(defaultLid));
			return;
		}
		if (type.equals("skull_chest") || type.equals("keepsake_casket")) {
			JsonArray variants = new JsonArray();
			for (int damage = 0; damage < (type.equals("keepsake_casket") ? 3 : 1); damage++) {
				TFRenderCapture capture = new TFRenderCapture();
				float openness = definition.getAsJsonObject("model").has("openness") ? definition.getAsJsonObject("model").get("openness").getAsFloat() : 0;
				KeepsakeCasketModel model = new KeepsakeCasketModel(root(type.equals("skull_chest") ? "SKULL_CHEST" : "KEEPSAKE_CASKET"));
				if (type.equals("skull_chest")) new twilightforest.client.renderer.special.SkullChestSpecialRenderer(model, openness).submit(new PoseStack(), capture.collector(), 0, 0, false, 0);
				else new twilightforest.client.renderer.special.KeepsakeCasketSpecialRenderer(model, openness).submit(damage, new PoseStack(), capture.collector(), 0, 0, false, 0);
				String id = "special/item/" + key + "_" + damage;
				JsonObject scene = TFModelExporter.scene(id, capture.draws());
				JsonObject variant = new JsonObject(); variant.addProperty("threshold", damage); variant.add("model", TFModelExporter.itemScene(key + "_" + damage, scene, definition.get("base").getAsString())); variants.add(variant);
			}
			if (type.equals("skull_chest")) ITEMS.add(key, variants.get(0).getAsJsonObject().get("model"));
			else {
				JsonObject select = new JsonObject(); select.addProperty("type", "minecraft:range_dispatch"); select.addProperty("property", "minecraft:custom_model_data"); select.addProperty("index", 0);
				select.add("entries", variants); select.add("fallback", variants.get(0).getAsJsonObject().get("model")); ITEMS.add(key, select);
			}
			return;
		}
		TFRenderCapture capture;
		if (type.equals("mystic_crown") || type.equals("brazier") || type.equals("knightmetal_shield")) {
			capture = new TFRenderCapture();
			if (type.equals("mystic_crown")) {
				String context = definition.getAsJsonObject("model").get("display").getAsString();
				new twilightforest.client.renderer.special.MysticCrownSpecialRenderer(new LichModel(root("LICH_TROPHY")), context.equals("gui") ? ItemDisplayContext.GUI : ItemDisplayContext.NONE).submit(new PoseStack(), capture.collector(), 0, 0, false, 0);
			} else if (type.equals("brazier")) {
				new twilightforest.client.renderer.special.BrazierSpecialRenderer(new twilightforest.client.model.block.BrazierModel(root("BRAZIER"))).submit(new PoseStack(), capture.collector(), 0, 0, false, 0);
			} else {
				var model = new KnightmetalShieldModel(root("KNIGHTMETAL_SHIELD"));
				capture.collector().submitModel(model, net.minecraft.util.Unit.INSTANCE, new PoseStack(), model.renderType(net.minecraft.resources.Identifier.parse("twilightforest:textures/entity/knightmetal_shield.png")), 0, 0, 0);
			}
		} else if (type.equals("trophy")) {
			JsonObject parameters = definition.getAsJsonObject("model");
			String kind = parameters.get("kind").getAsString();
			String display = parameters.get("display").getAsString();
			ItemDisplayContext context = display.equals("twilightforest:jarred") ? ItemDisplayContext.FIXED
				: Arrays.stream(ItemDisplayContext.values()).filter(value -> value.getSerializedName().equals(display)).findFirst().orElseThrow(() -> new IllegalStateException("未处理的物品显示上下文：" + display));
			TrophyBlockModel trophy = trophy(kind);
			PoseStack pose = new PoseStack();
			if (context == ItemDisplayContext.GUI) {
				pose.translate(.5f, .5f, .5f);
				pose.rotate(new org.joml.Quaternionf().rotationY((float) Math.toRadians(-(parameters.has("fixed_rotation") ? parameters.get("fixed_rotation").getAsInt() : 45))));
				pose.translate(0, -.25f, 0);
			} else pose.translate(.5f, 0, .5f);
			pose.scale(-1, -1, 1);
			trophy.setupRotationsForTrophy(0, 180, context == ItemDisplayContext.GUI ? .35f : 0);
			capture = new TFRenderCapture();
			trophy.renderTrophy(pose, capture.collector(), 0, 0, null, context);
		} else capture = bug(type);
		String id = "special/item/" + key;
		JsonObject scene = TFModelExporter.scene(id, capture.draws());
		ITEMS.add(key, TFModelExporter.itemScene(key, scene, definition.get("base").getAsString()));
	}

	private static String exportTrophy(String kind, boolean wall) throws Exception {
		TrophyBlockModel trophy = trophy(kind);
		trophy.setupRotationsForTrophy(0, 0, wall ? .5f : 0);
		TFRenderCapture capture = new TFRenderCapture();
		trophy.renderTrophy(new PoseStack(), capture.collector(), 0, 0, null, ItemDisplayContext.NONE);
		String id = "special/block/" + kind + (wall ? "_wall_trophy" : "_trophy");
		TFModelExporter.scene(id, capture.draws());
		return id;
	}

	private static TrophyBlockModel trophy(String kind) throws Exception {
		String type = Objects.requireNonNull(TROPHIES.get(kind), "尚未转换的战利品：" + kind);
		return (TrophyBlockModel) Class.forName("twilightforest.client.model.entity." + type).getConstructor(ModelPart.class)
			.newInstance(factories.get(kind.toUpperCase(Locale.ROOT) + "_TROPHY").get().bakeRoot());
	}

	private static TFRenderCapture bug(String kind) {
		TFRenderCapture capture = new TFRenderCapture();
		PoseStack pose = new PoseStack();
		switch (kind) {
			case "firefly" -> FireflyRenderer.submitFirefly(new FireflyModel(root("FIREFLY")), 0, 1, 0, Direction.NORTH, pose, capture.collector(), 0, 0, null);
			case "cicada" -> CicadaRenderer.submitCicada(new CicadaModel(root("CICADA")), 0, 0, Direction.NORTH, pose, capture.collector(), 0, 0, 0, null);
			case "moonworm" -> {
				MoonwormRenderState state = new MoonwormRenderState(); state.facing = Direction.NORTH;
				MoonwormRenderer.submitMoonworm(new MoonwormModel(root("MOONWORM")), state, pose, capture.collector(), 0, 0, 0, null);
			}
			default -> throw new IllegalArgumentException("未知虫灯模型：" + kind);
		}
		return capture;
	}

	private static void exportChests() throws Exception {
		String source = Files.readString(Path.of("src/main/java/twilightforest/client/renderer/block/TFChestRenderer.java"));
		var registrations = java.util.regex.Pattern.compile("builder\\.put\\(TFBlocks\\.([A-Z_]+)\\.value\\(\\), chestMaterial\\(\"([^\"]+)\", \"([^\"]+)\"\\)\\)").matcher(source);
		int count = 0;
		while (registrations.find()) {
			String block = registrations.group(1).toLowerCase(Locale.ROOT);
			for (String half : List.of("single", "left", "right")) {
				LayerDefinition layer = switch (half) {
					case "single" -> net.minecraft.client.model.object.chest.ChestModel.createSingleBodyLayer();
					case "left" -> net.minecraft.client.model.object.chest.ChestModel.createDoubleBodyLeftLayer();
					default -> net.minecraft.client.model.object.chest.ChestModel.createDoubleBodyRightLayer();
				};
				String texture = "twilightforest:entity/chest/" + registrations.group(2) + "/" + registrations.group(3) + (half.equals("single") ? "" : "_" + half);
				TFRenderCapture capture = new TFRenderCapture();
				var model = new net.minecraft.client.model.object.chest.ChestModel(layer.bakeRoot());
				capture.collector().submitModel(model, 0f, new PoseStack(), model.renderType(net.minecraft.resources.Identifier.parse(texture.replace(":", ":textures/") + ".png")), 0, 0, 0);
				String id = "special/block/" + block + "_" + half;
				TFModelExporter.scene(id, capture.draws()); BLOCKS.addProperty(block + "#" + half, id);
				if (half.equals("single")) BLOCKS.addProperty(block, id);
			}
			count++;
		}
		if (count != 16) throw new IllegalStateException("木箱渲染目录数量变化，需要检查：" + count);
		for (String kind : List.of("skull_chest", "keepsake_casket")) {
			for (int damage = 0; damage < (kind.equals("skull_chest") ? 1 : 3); damage++) {
				TFRenderCapture capture = new TFRenderCapture();
				KeepsakeCasketModel model = new KeepsakeCasketModel(root(kind.equals("skull_chest") ? "SKULL_CHEST" : "KEEPSAKE_CASKET"));
				var texture = kind.equals("skull_chest") ? SkullChestRenderer.SKULL_CHEST_TEXTURE : KeepsakeCasketRenderer.getTextureLocation(damage);
				capture.collector().submitModel(model, 0f, new PoseStack(), model.renderType(texture), 0, 0, 0);
				String id = "special/block/" + kind + "_" + damage;
				TFModelExporter.scene(id, capture.draws()); BLOCKS.addProperty(kind + "#" + damage, id);
				if (damage == 0) BLOCKS.addProperty(kind, id);
			}
		}
	}

	private static JsonObject exportCandelabraItem(String base) throws Exception {
		JsonObject baseModel = TFModelExporter.originalModel(base);
		JsonArray slotModels = new JsonArray();
		for (int slot = 0; slot < 3; slot++) {
			// 与 CandelabraRenderer.submitCandles(Direction.NORTH, false, ...) 完全一致
			float offset = 0.315f - 0.315f * slot;
			org.joml.Matrix4f transform = new org.joml.Matrix4f().translation(-offset, 0.44f, 0.0f);
			JsonArray cases = new JsonArray();
			for (AbstractSkullCandleBlock.CandleColors color : AbstractSkullCandleBlock.CandleColors.values()) {
				String candleName = color == AbstractSkullCandleBlock.CandleColors.PLAIN
					? "candle" : color.getSerializedName() + "_candle";
				String wrapper = "polymer/special/candelabra/" + candleName;
				writeDisplayWrapper(wrapper, "minecraft:block/" + candleName + "_one_candle", baseModel);
				JsonObject modelNode = new JsonObject();
				modelNode.addProperty("type", "minecraft:model");
				modelNode.addProperty("model", "twilightforest:" + wrapper);
				modelNode.add("transformation", net.minecraft.util.ExtraCodecs.MATRIX4F.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, transform).getOrThrow());
				JsonObject entry = new JsonObject();
				entry.addProperty("when", candleName);
				entry.add("model", modelNode);
				cases.add(entry);
			}
			JsonObject select = new JsonObject();
			select.addProperty("type", "minecraft:select");
			select.addProperty("property", "minecraft:custom_model_data");
			select.addProperty("index", slot);
			select.add("cases", cases);
			JsonObject empty = new JsonObject();
			empty.addProperty("type", "minecraft:empty");
			select.add("fallback", empty);
			slotModels.add(select);
		}
		JsonObject composite = new JsonObject();
		composite.addProperty("type", "minecraft:composite");
		composite.add("models", slotModels);
		return composite;
	}

	private static JsonObject exportSkullCandleItem(String kind, String base) throws Exception {
		JsonObject baseModel = TFModelExporter.originalModel(base);
		JsonObject skullSpecial = new JsonObject();
		skullSpecial.addProperty("type", "minecraft:special");
		skullSpecial.addProperty("base", base);
		JsonObject skullModel = new JsonObject();
		if (kind.equals("player")) {
			skullModel.addProperty("type", "minecraft:player_head");
		} else {
			skullModel.addProperty("type", "minecraft:head");
			skullModel.addProperty("kind", kind);
		}
		skullSpecial.add("model", skullModel);

		// 与 SkullCandleRenderer.createGroundTransformation 完全一致
		org.joml.Matrix4f candleTransform = new org.joml.Matrix4f().translation(0.0f, 0.45f, 0.0f);
		JsonElement encodedTransform = net.minecraft.util.ExtraCodecs.MATRIX4F.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, candleTransform).getOrThrow();
		String[] countSuffix = {"one_candle", "two_candles", "three_candles", "four_candles"};
		JsonArray cases = new JsonArray();
		for (AbstractSkullCandleBlock.CandleColors color : AbstractSkullCandleBlock.CandleColors.values()) {
			String candlePrefix = color == AbstractSkullCandleBlock.CandleColors.PLAIN
				? "candle" : color.getSerializedName() + "_candle";
			for (int count = 1; count <= 4; count++) {
				String key = color.getSerializedName() + "_" + count;
				String wrapper = "polymer/special/skull_candle/" + key;
				writeDisplayWrapper(wrapper, "minecraft:block/" + candlePrefix + "_" + countSuffix[count - 1], baseModel);
				JsonObject modelNode = new JsonObject();
				modelNode.addProperty("type", "minecraft:model");
				modelNode.addProperty("model", "twilightforest:" + wrapper);
				modelNode.add("transformation", encodedTransform.deepCopy());
				JsonObject entry = new JsonObject();
				entry.addProperty("when", key);
				entry.add("model", modelNode);
				cases.add(entry);
			}
		}
		JsonObject candleSelect = new JsonObject();
		candleSelect.addProperty("type", "minecraft:select");
		candleSelect.addProperty("property", "minecraft:custom_model_data");
		candleSelect.addProperty("index", 0);
		candleSelect.add("cases", cases);
		JsonObject empty = new JsonObject();
		empty.addProperty("type", "minecraft:empty");
		candleSelect.add("fallback", empty);

		JsonArray models = new JsonArray();
		models.add(skullSpecial);
		models.add(candleSelect);
		JsonObject composite = new JsonObject();
		composite.addProperty("type", "minecraft:composite");
		composite.add("models", models);
		return composite;
	}

	private static JsonObject exportMasonJarItem(String defaultLidId) {
		JsonArray cases = new JsonArray();
		String fallbackModel = null;
		for (var entry : TFJarLids.ITEM_TO_MODEL.entrySet()) {
			String lidModel = "twilightforest:block/lid/" + entry.getValue();
			JsonObject modelNode = new JsonObject();
			modelNode.addProperty("type", "minecraft:model");
			modelNode.addProperty("model", lidModel);
			JsonObject selectCase = new JsonObject();
			selectCase.addProperty("when", entry.getValue());
			selectCase.add("model", modelNode);
			cases.add(selectCase);
			if (defaultLidId != null && entry.getKey().toString().equals(defaultLidId)) {
				fallbackModel = lidModel;
			}
		}
		JsonObject select = new JsonObject();
		select.addProperty("type", "minecraft:select");
		select.addProperty("property", "minecraft:custom_model_data");
		select.addProperty("index", 0);
		select.add("cases", cases);
		if (fallbackModel != null) {
			JsonObject fb = new JsonObject();
			fb.addProperty("type", "minecraft:model");
			fb.addProperty("model", fallbackModel);
			select.add("fallback", fb);
		} else {
			JsonObject empty = new JsonObject();
			empty.addProperty("type", "minecraft:empty");
			select.add("fallback", empty);
		}
		return select;
	}

	private static void writeDisplayWrapper(String wrapper, String parent, JsonObject baseModel) throws Exception {
		JsonObject model = new JsonObject();
		model.addProperty("parent", parent);
		if (baseModel.has("display")) model.add("display", baseModel.get("display"));
		if (baseModel.has("gui_light")) model.add("gui_light", baseModel.get("gui_light"));
		TFModelExporter.write("assets/twilightforest/models/" + wrapper + ".json", model);
	}

	private static void verifyJarLidCatalog() throws Exception {
		String source = Files.readString(Path.of("src/main/java/twilightforest/client/renderer/block/JarRenderer.java"));
		Map<net.minecraft.resources.Identifier, String> expected = new LinkedHashMap<>();
		var tfMatcher = java.util.regex.Pattern.compile("new LidResource\\(TFBlocks\\.([A-Z_]+)\\)").matcher(source);
		while (tfMatcher.find()) {
			String name = tfMatcher.group(1).toLowerCase(Locale.ROOT);
			expected.put(net.minecraft.resources.Identifier.fromNamespaceAndPath("twilightforest", name), name);
		}
		var mcMatcher = java.util.regex.Pattern.compile("new LidResource\\(Items\\.[A-Z_]+, \"([^\"]+)\"(?:, \"([^\"]+)\")?\\)").matcher(source);
		while (mcMatcher.find()) {
			String item = mcMatcher.group(1);
			String model = mcMatcher.group(2) != null ? mcMatcher.group(2) : item;
			expected.put(net.minecraft.resources.Identifier.withDefaultNamespace(item), model);
		}
		if (!expected.equals(TFJarLids.ITEM_TO_MODEL)) {
			throw new IllegalStateException("罐子盖子目录 TFJarLids 与 JarRenderer.LID_LOCATION_LIST 不一致：" + TFJarLids.ITEM_TO_MODEL.size() + " vs " + expected.size());
		}
	}

	private static ModelPart root(String layer) {return factories.get(layer).get().bakeRoot();}
}
