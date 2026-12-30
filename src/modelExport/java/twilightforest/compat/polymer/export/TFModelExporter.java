package twilightforest.compat.polymer.export;

import com.google.gson.*;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;

/** 构建时读取原模型；生成的资源和骨骼数据不需要服务端加载任何客户端类。 */
public final class TFModelExporter {
	private static final Gson JSON = new GsonBuilder().create();
	private static final Field CUBES = field("cubes"), CHILDREN = field("children");
	private static final Set<String> TEXTURES = new TreeSet<>();
	private static final Set<String> MODELS = new LinkedHashSet<>();
	private static Path output;
	private static java.util.zip.ZipFile vanilla;
	private TFModelExporter() {}

	public static void main(String[] args) throws Exception {
		output = Path.of(args[0]);
		vanilla = new java.util.zip.ZipFile(args[1]);
		if (Files.exists(output)) try (var files = Files.walk(output)) {
			for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
		}
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
		net.minecraft.client.color.item.ItemTintSources.bootstrap();
		JsonObject vanillaEntityIds = new JsonObject();
		for (var type : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE)
			vanillaEntityIds.addProperty(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(), net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getId(type));
		write("assets/twilightforest/polymer_entities/vanilla_entity_ids.json", vanillaEntityIds);
		var factories = TFModelFactories.create();
		System.out.println("已获取原始模型工厂：" + factories.size());
		exportBoatCarrier();
		model("naga", "NagaModel", "nagahead.png", 2.01f, .751f);
		model("naga_charging", "NagaModel", "nagahead_charging.png", 2.01f, .751f);
		model("naga_dazed", "NagaModel", "nagahead_dazed.png", 2.01f, .426f);
		model("naga_segment", "NagaModel", "nagasegment.png", 2, .251f);
		model("hydra", "HydraModel", "hydra4.png", 1, 1.501f);
		model("hydra_head", "HydraHeadModel", "hydra4.png", 1, 1.501f);
		model("hydra_neck", "HydraNeckModel", "hydra4.png", 1, 1.501f);
		model("hydra_mortar", "HydraMortarModel", "hydramortar.png", 1, 0);
		modelFullBright("hydra_mortar_flash", twilightforest.client.model.entity.HydraMortarModel.create().bakeRoot(),
			bakeOverlayTexture("twilightforest:entity/hydramortar", "hydra_mortar_flash", 0.65f, 1.0f), 1, 0);
		model("lich", "LichModel", "twilightlich64.png", 1, 1.501f);
		modelFullBright("lich_eyes", factories.get("LICH").get().bakeRoot(), "twilightforest:entity/twilightlich64_eyes", 1.015f, 1.4714f);
		model("minoshroom", "MinoshroomModel", "minoshroomtaur.png", 1, 1.501f);
		model("knight_phantom", "KnightPhantomModel", "phantomskeleton.png", 1.2f, 1.501f);
		model("knight_phantom_armor", "@armor", "equipment/humanoid/phantom.png", 1.2f, 1.501f);
		model("ur_ghast", "UrGhastModel", "towerboss.png", 12.5f, 1.501f);
		model("ur_ghast_open", "UrGhastModel", "towerboss_openeyes.png", 12.5f, 1.501f);
		model("ur_ghast_fire", "UrGhastModel", "towerboss_fire.png", 12.5f, 1.501f);
		model("alpha_yeti", "AlphaYetiModel", "yetialpha.png", 1, 1.501f);
		model("snow_queen", "SnowQueenModel", "snowqueen.png", 1.2f, 1.501f);
		model("quest_ram", "QuestRamModel", "questram.png", 1, 1.501f);
		modelFullBright("quest_ram_lines", factories.get("QUEST_RAM").get().bakeRoot(), "twilightforest:entity/questram_lines", 1.025f, 1.501f);
		model("maze_slime_outer", factories.get("MAZE_SLIME_OUTER").get().bakeRoot(), "twilightforest:entity/mazeslime", 1, 1.501f);
		model("slime_beetle_tail", factories.get("SLIME_BEETLE_TAIL").get().bakeRoot(), "twilightforest:entity/slimebeetle", 1, 1.501f);
		model("chain_link", factories.get("CHAIN").get().bakeRoot(), "twilightforest:entity/block_and_chain", 1, 0);
		JsonObject entities = new JsonObject();
		for (var entry : TFEntityModelCatalog.entries()) {
			JsonObject data = new JsonObject(); data.addProperty("mode", entry.mode()); entities.add(entry.id(), data);
			if (entry.mode().equals("geometry") || entry.mode().equals("boat")) {
				data.addProperty("model", entry.id());
				String entryTexture = entry.id().equals("ice_crystal")
					? bakeOverlayTexture(entry.texture(), "ice_crystal_translucent", 0.0f, 0.6f)
					: entry.texture();
				if (!MODELS.contains(entry.id())) model(entry.id(), factories.get(entry.layer()).get().bakeRoot(), entryTexture, entry.scale(), 1.501f);
				if (!entry.babyLayer().isEmpty()) {
					data.addProperty("baby_model", entry.id() + "_baby");
					model(entry.id() + "_baby", factories.get(entry.babyLayer()).get().bakeRoot(), entryTexture, entry.scale(), 1.501f);
				}
				exportVariants(entry, factories, data);
			}
		}
		model("bighorn_wool", net.minecraft.client.model.animal.sheep.SheepFurModel.createFurLayer().bakeRoot(), "minecraft:entity/sheep/sheep_wool", 1, 1.501f);
		model("bighorn_wool_baby", factories.get("BIGHORN_SHEEP_BABY_WOOL").get().bakeRoot(), "minecraft:entity/sheep/sheep_wool", 1, 1.501f);
		exportWearableArmorModels();
		exportEquipmentResources();
		exportTravellersModifierModels();
		exportMagicPaintings();
		exportRedThread();
		exportGiantBlocks();
		exportTintedBlockModels();
		exportCreativeMenuSkin();
		TFStaticModelExporter.export(factories);
		exportCompositeGeometry();
		write("assets/twilightforest/polymer_entities/entities.json", entities);
		JsonObject index = new JsonObject(); JsonArray names = new JsonArray(); MODELS.forEach(names::add); index.add("models", names);
		write("assets/twilightforest/polymer_entities/index.json", index);
		JsonObject shield = new JsonObject(); JsonObject reference = new JsonObject();
		reference.addProperty("type", "minecraft:model"); reference.addProperty("model", "twilightforest:item/shield"); shield.add("model", reference);
		write("assets/twilightforest/items/polymer/entity/lich_shield.json", shield);
		JsonObject bolt = new JsonObject(); bolt.addProperty("parent", "minecraft:item/generated");
		JsonObject textures = new JsonObject(); textures.addProperty("layer0", atlasTexture("twilightforest:particle/twilight_orb", "lich_bolt")); bolt.add("textures", textures);
		write("assets/twilightforest/models/polymer/entity/lich_bolt.json", bolt);
		JsonObject boltItem = new JsonObject(); JsonObject boltReference = new JsonObject();
		boltReference.addProperty("type", "minecraft:model"); boltReference.addProperty("model", "twilightforest:polymer/entity/lich_bolt"); boltItem.add("model", boltReference);
		write("assets/twilightforest/items/polymer/entity/lich_bolt.json", boltItem);
		JsonObject atlas = new JsonObject(); JsonArray texturesToStitch = new JsonArray(); atlas.add("textures", texturesToStitch);
		TEXTURES.forEach(texturesToStitch::add);
		// 构包时合并到原版图集，保留模组原有的盔甲纹饰等图集来源。
		write("assets/twilightforest/polymer_entities/textures.json", atlas);
	}

	/**
	 * 生成暮色森林创造物品浏览器的自定义字体 UI 皮肤（176x222，覆盖原版 6 行大箱子背景）：
	 * 5 个分类分页与 1 个搜索页各自带有独立的高亮激活标签，像素坐标与 {@code AbstractContainerScreen} 严格对齐。
	 */
	private static void exportCreativeMenuSkin() throws Exception {
		JsonObject font = new JsonObject();
		JsonArray providers = new JsonArray();

		JsonObject space = new JsonObject();
		space.addProperty("type", "space");
		JsonObject advances = new JsonObject();
		advances.addProperty("\uE000", -8);
		advances.addProperty("\uE001", -169);
		space.add("advances", advances);
		providers.add(space);

		for (int active = 0; active < 6; active++) {
			String relTex = "font/creative_tab_" + active + ".png";
			Path pngPath = output.resolve("assets/twilightforest/textures/" + relTex);
			Files.createDirectories(pngPath.getParent());
			javax.imageio.ImageIO.write(renderCreativeSkinImage(active), "png", pngPath.toFile());

			JsonObject bmp = new JsonObject();
			bmp.addProperty("type", "bitmap");
			bmp.addProperty("file", "twilightforest:" + relTex);
			bmp.addProperty("height", 222);
			bmp.addProperty("ascent", 13);
			JsonArray chars = new JsonArray();
			chars.add(String.valueOf((char) (0xE010 + active)));
			bmp.add("chars", chars);
			providers.add(bmp);
		}

		font.add("providers", providers);
		write("assets/twilightforest/font/gui.json", font);
		System.out.println("已导出暮色创造菜单自定义标签页 UI 皮肤：6 套");
	}

	private static java.awt.image.BufferedImage renderCreativeSkinImage(int activeTab) {
		int w = 176, h = 222;
		var img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		var g = img.createGraphics();
		try {
			// 外框与主背景（深暮色靛蓝石板风格）
			g.setColor(new java.awt.Color(0xFF121624, true));
			g.fillRect(0, 0, w, h);
			g.setColor(new java.awt.Color(0xFF394568, true));
			g.fillRect(1, 1, w - 2, h - 2);
			g.setColor(new java.awt.Color(0xFF22293F, true));
			g.fillRect(2, 2, w - 4, h - 4);

			// 顶部标题栏与暮色金绿边饰
			g.setColor(new java.awt.Color(0xFF171C2E, true));
			g.fillRect(4, 3, w - 8, 13);
			g.setColor(new java.awt.Color(0xFF47785E, true));
			g.fillRect(4, 3, w - 8, 1);
			g.setColor(new java.awt.Color(0xFFC5AE5C, true));
			g.fillRect(4, 15, w - 8, 1);
			// 四角金饰像素点
			g.fillRect(3, 3, 2, 2);
			g.fillRect(w - 5, 3, 2, 2);
			g.fillRect(3, h - 5, 2, 2);
			g.fillRect(w - 5, h - 5, 2, 2);

			// 顶部第一行（y=17..35）：0..5 标签页，6..8 翻页与说明控制栏
			for (int col = 0; col < 9; col++) {
				int sx = 7 + col * 18;
				int sy = 17;
				if (col == activeTab) {
					// 激活标签页：抬起金绿边框并与下方物品面板无缝连通
					g.setColor(new java.awt.Color(0xFFD9C265, true));
					g.fillRect(sx, sy - 1, 18, 19);
					g.setColor(new java.awt.Color(0xFF59A27B, true));
					g.fillRect(sx + 1, sy, 16, 18);
					g.setColor(new java.awt.Color(0xFF2B384C, true));
					g.fillRect(sx + 1, sy + 1, 16, 18);
				} else if (col < 6) {
					// 未激活分类/搜索标签
					drawRecessedSlot(g, sx, sy, 0xFF191F31, 0xFF0E121E, 0xFF34405E);
				} else {
					// 右侧翻页/说明按钮槽位
					drawRecessedSlot(g, sx, sy, 0xFF182034, 0xFF101524, 0xFF47577D);
				}
			}

			// 5x9 物品内容面板外框与分隔线（在激活标签下方断开，形成真实标签页视觉）
			g.setColor(new java.awt.Color(0xFF59A27B, true));
			g.fillRect(6, 34, w - 12, 1);
			int activeX = 7 + activeTab * 18;
			g.setColor(new java.awt.Color(0xFF2B384C, true));
			g.fillRect(activeX + 1, 34, 16, 2);

			// 5x9 内容格子（y=35..124）
			for (int row = 0; row < 5; row++) {
				for (int col = 0; col < 9; col++) {
					drawRecessedSlot(g, 7 + col * 18, 35 + row * 18, 0xFF161B2A, 0xFF0C101B, 0xFF354160);
				}
			}

			// 玩家物品栏标题浅色衬条（确保原版深灰“物品栏/Inventory”文字清晰可读）
			g.setColor(new java.awt.Color(0xFF47577D, true));
			g.fillRect(6, 126, w - 12, 11);
			g.setColor(new java.awt.Color(0xFFC8C7BF, true));
			g.fillRect(7, 127, w - 14, 9);

			// 玩家 3x9 背包格子（图标 y=139..191，18x18 槽位外框从 y=138 起）
			for (int row = 0; row < 3; row++) {
				for (int col = 0; col < 9; col++) {
					drawRecessedSlot(g, 7 + col * 18, 138 + row * 18, 0xFF181E2E, 0xFF0E121E, 0xFF364262);
				}
			}
			// 玩家 1x9 快捷栏格子（图标 y=197，18x18 槽位外框从 y=196 起）
			for (int col = 0; col < 9; col++) {
				drawRecessedSlot(g, 7 + col * 18, 196, 0xFF181E2E, 0xFF0E121E, 0xFF3F4E73);
			}
		} finally {
			g.dispose();
		}
		return img;
	}

	private static void drawRecessedSlot(java.awt.Graphics2D g, int x, int y, int fill, int dark, int light) {
		g.setColor(new java.awt.Color(dark, true));
		g.fillRect(x, y, 18, 18);
		g.setColor(new java.awt.Color(light, true));
		g.fillRect(x + 1, y + 17, 17, 1);
		g.fillRect(x + 17, y + 1, 1, 17);
		g.setColor(new java.awt.Color(fill, true));
		g.fillRect(x + 1, y + 1, 16, 16);
	}

	private static void exportWearableArmorModels() throws Exception {
		var outer = new net.minecraft.client.model.geom.builders.CubeDeformation(1.0f);
		model("armor_knightmetal_head",
			LayerDefinition.create(twilightforest.client.model.armor.KnightmetalArmorModel.addPieces(outer), 64, 32).bakeRoot(),
			"twilightforest:entity/equipment/humanoid/knightmetal", 1, 0);
		model("armor_phantom_head",
			LayerDefinition.create(twilightforest.client.model.armor.PhantomArmorModel.addPieces(outer), 64, 32).bakeRoot(),
			"twilightforest:entity/equipment/humanoid/phantom", 1, 0);
		model("armor_yeti_head",
			LayerDefinition.create(twilightforest.client.model.armor.YetiArmorModel.addPieces(outer), 64, 32).bakeRoot(),
			"twilightforest:entity/equipment/humanoid/yeti", 1, 0);
		model("armor_arctic_head",
			LayerDefinition.create(twilightforest.client.model.armor.ArcticArmorModel.addPieces(outer), 64, 32).bakeRoot(),
			"twilightforest:entity/equipment/humanoid/arctic", 1, 0);
		model("armor_travellers_wings",
			twilightforest.client.model.armor.TravellersWingsModel.createLayer(0.5f).bakeRoot(),
			"twilightforest:entity/equipment/humanoid_leggings/travellers", 1, 0);
		model("armor_travellers_belt",
			twilightforest.client.model.armor.TravellersWingsModel.createLayer(0.5f).bakeRoot(),
			"twilightforest:entity/equipment/humanoid_leggings/travellers", 1, 0);
		exportMobArmorModels();
	}

	private static void exportMobArmorModels() throws Exception {
		var outerLayer = LayerDefinition.create(net.minecraft.client.model.HumanoidModel.createMesh(new net.minecraft.client.model.geom.builders.CubeDeformation(1.0f), 0), 64, 32);
		var innerLayer = LayerDefinition.create(net.minecraft.client.model.HumanoidModel.createMesh(new net.minecraft.client.model.geom.builders.CubeDeformation(0.5f), 0), 64, 32);
		for (String mat : List.of("leather", "chainmail", "iron", "gold", "diamond", "netherite", "copper", "turtle_scute")) {
			model("mob_armor_mc_" + mat, outerLayer.bakeRoot(), "minecraft:entity/equipment/humanoid/" + mat, 1, 1.501f);
			if (!mat.equals("turtle_scute")) {
				model("mob_armor_legs_mc_" + mat, innerLayer.bakeRoot(), "minecraft:entity/equipment/humanoid_leggings/" + mat, 1, 1.501f);
			}
		}
		for (String mat : List.of("ironwood", "steeleaf", "knightmetal", "fiery", "naga_scale", "phantom", "arctic", "yeti", "travellers")) {
			model("mob_armor_tf_" + mat, outerLayer.bakeRoot(), "twilightforest:entity/equipment/humanoid/" + mat, 1, 1.501f);
			if (!mat.equals("phantom") && !mat.equals("travellers")) {
				model("mob_armor_legs_tf_" + mat, innerLayer.bakeRoot(), "twilightforest:entity/equipment/humanoid_leggings/" + mat, 1, 1.501f);
			}
		}
	}

	private static void modelFullBright(String id, ModelPart root, String texture, float scale, float origin) throws Exception {
		model(id, root, texture, scale, origin);
		Path jsonPath = output.resolve("assets/twilightforest/polymer_entities/" + id + ".json");
		JsonObject data = JsonParser.parseString(Files.readString(jsonPath)).getAsJsonObject();
		for (JsonElement elem : data.getAsJsonArray("bones")) {
			JsonObject bone = elem.getAsJsonObject();
			bone.addProperty("full_bright", true);
			if (bone.has("model")) {
				String mPath = "assets/" + bone.get("model").getAsString().replace(":", "/models/") + ".json";
				JsonObject geom = JsonParser.parseString(Files.readString(output.resolve(mPath))).getAsJsonObject();
				for (JsonElement e : geom.getAsJsonArray("elements")) e.getAsJsonObject().addProperty("light_emission", 15);
				write(mPath, geom);
			}
		}
		write("assets/twilightforest/polymer_entities/" + id + ".json", data);
	}

	private static void exportEquipmentResources() throws Exception {
		// 皇帝的新装隐藏装备资产
		JsonObject hidden = new JsonObject();
		hidden.add("layers", new JsonObject());
		write("assets/twilightforest/equipment/hidden.json", hidden);

		// 旅行者护目镜放大时拉下镜片的外观资产
		byte[] gogglesDown = resourceBytes("assets/twilightforest/textures/models/armor/travellers_layer_1_down.png");
		if (gogglesDown == null) throw new IllegalStateException("找不到旅行者护目镜拉下纹理");
		for (String folder : List.of("humanoid", "humanoid_baby")) {
			Path target = output.resolve("assets/twilightforest/textures/entity/equipment/" + folder + "/travellers_goggles_down.png");
			Files.createDirectories(target.getParent());
			Files.write(target, gogglesDown);
		}
		JsonObject gogglesJson = new JsonObject();
		JsonObject gogglesLayers = new JsonObject();
		for (String folder : List.of("humanoid", "humanoid_baby")) {
			JsonArray arr = new JsonArray();
			JsonObject entry = new JsonObject();
			entry.addProperty("texture", "twilightforest:travellers_goggles_down");
			arr.add(entry);
			gogglesLayers.add(folder, arr);
		}
		gogglesJson.add("layers", gogglesLayers);
		write("assets/twilightforest/equipment/travellers_goggles_down.json", gogglesJson);

		// 极地盔甲补齐幼年实体纹理，避免 arctic.json 引用 humanoid_baby 缺失贴图
		for (String name : List.of("arctic.png", "arctic_overlay.png")) {
			byte[] data = resourceBytes("assets/twilightforest/textures/entity/equipment/humanoid/" + name);
			if (data == null) throw new IllegalStateException("找不到极地盔甲纹理：" + name);
			Path target = output.resolve("assets/twilightforest/textures/entity/equipment/humanoid_baby/" + name);
			Files.createDirectories(target.getParent());
			Files.write(target, data);
		}
	}

	private static void exportTravellersModifierModels() throws Exception {
		Path baseDir = Path.of("src/main/resources/assets/twilightforest/textures/item/travellers_modifiers");
		if (!Files.exists(baseDir)) throw new IllegalStateException("找不到旅行者装备修饰符贴图目录");
		Map<String, List<String>> manifest = new TreeMap<>();
		try (var paths = Files.walk(baseDir)) {
			for (Path file : paths.filter(p -> p.toString().endsWith(".png")).sorted().toList()) {
				String rel = baseDir.relativize(file).toString().replace('\\', '/');
				int slash = rel.lastIndexOf('/');
				String dir = "twilightforest:travellers_modifiers/" + rel.substring(0, slash);
				String name = rel.substring(slash + 1, rel.length() - 4);
				// gloves 由 has_travellers_gloves 条件分支单独渲染，不纳入可插槽修饰符循环
				if (name.equals("gloves")) continue;
				manifest.computeIfAbsent(dir, _ -> new ArrayList<>()).add(name);
				String modelPath = "polymer/travellers_modifier/" + rel.substring(0, rel.length() - 4);
				JsonObject model = new JsonObject();
				model.addProperty("parent", "minecraft:item/generated");
				JsonObject textures = new JsonObject();
				textures.addProperty("layer0", "twilightforest:item/travellers_modifiers/" + rel.substring(0, rel.length() - 4));
				model.add("textures", textures);
				write("assets/twilightforest/models/" + modelPath + ".json", model);
			}
		}
		JsonObject root = new JsonObject();
		for (var entry : manifest.entrySet()) {
			JsonArray list = new JsonArray();
			entry.getValue().forEach(list::add);
			root.add(entry.getKey(), list);
		}
		write("assets/twilightforest/polymer_entities/travellers_modifiers.json", root);
	}

	private static void exportMagicPaintings() throws Exception {
		Path dir = Path.of("src/generated/resources/data/twilightforest/twilight/magic_paintings");
		if (!Files.exists(dir)) throw new IllegalStateException("找不到魔法画变体目录：" + dir);
		JsonObject manifest = new JsonObject();
		try (var files = Files.list(dir)) {
			for (Path file : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
				String id = file.getFileName().toString().replace(".json", "");
				JsonObject src = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
				int width = src.get("width").getAsInt();
				int height = src.get("height").getAsInt();
				String backTex = atlasTexture(src.get("back_texture").getAsString(), "magic_painting_" + id + "_back");

				float divisor = 1f;
				while (Math.max(width, height) / divisor > 32f) divisor *= 2f;
				float hw = width / (2f * divisor), hh = height / (2f * divisor), hz = 0.5f / divisor;

				// 导出画框背面与四周边框盒子
				String backModelId = "twilightforest:polymer/magic_painting/" + id + "/back";
				JsonObject backModel = new JsonObject();
				backModel.addProperty("ambientocclusion", false);
				JsonObject backTextures = new JsonObject();
				backTextures.addProperty("tex", backTex);
				backTextures.addProperty("particle", "#tex");
				backModel.add("textures", backTextures);
				JsonArray backElements = new JsonArray();
				JsonObject box = new JsonObject();
				box.add("from", array(8f - hw, 8f - hh, 8f - hz));
				box.add("to", array(8f + hw, 8f + hh, 8f + hz));
				box.addProperty("shade", false);
				JsonObject boxFaces = new JsonObject();
				for (String face : List.of("south", "up", "down", "west", "east")) {
					JsonObject f = new JsonObject();
					f.addProperty("texture", "#tex");
					f.add("uv", array(0, 0, 16, 16));
					boxFaces.add(face, f);
				}
				box.add("faces", boxFaces);
				backElements.add(box);
				backModel.add("elements", backElements);
				write("assets/twilightforest/models/polymer/magic_painting/" + id + "/back.json", backModel);
				writeTintableDisplayItem("polymer/magic_painting/" + id + "/back", backModelId);

				JsonObject entry = new JsonObject();
				entry.addProperty("width", width);
				entry.addProperty("height", height);
				entry.addProperty("scale", divisor);
				entry.addProperty("back_item", "twilightforest:polymer/magic_painting/" + id + "/back");

				JsonArray layersOut = new JsonArray();
				JsonArray layers = src.getAsJsonArray("layers");
				for (int i = 0; i < layers.size(); i++) {
					JsonObject layer = layers.get(i).getAsJsonObject();
					String path = layer.get("path").getAsString();
					boolean fullbright = layer.has("fullbright") && layer.get("fullbright").getAsBoolean();
					String tex = atlasTexture("twilightforest:magic_paintings/" + id + "/" + path, "magic_painting_" + id + "_" + i);

					String layerModelId = "twilightforest:polymer/magic_painting/" + id + "/layer_" + i;
					JsonObject layerModel = new JsonObject();
					layerModel.addProperty("ambientocclusion", false);
					JsonObject layerTextures = new JsonObject();
					layerTextures.addProperty("tex", tex);
					layerTextures.addProperty("particle", "#tex");
					layerModel.add("textures", layerTextures);
					JsonArray elements = new JsonArray();
					JsonObject quad = new JsonObject();
					// 正面朝向 -Z（与 MagicPaintingRenderer 相同），深度按图层微偏避免重叠闪烁
					float zFront = 8f - hz - (i + 1) * 0.01f;
					quad.add("from", array(8f - hw, 8f - hh, zFront));
					quad.add("to", array(8f + hw, 8f + hh, zFront + 0.005f));
					quad.addProperty("shade", false);
					if (fullbright) quad.addProperty("light_emission", 15);
					JsonObject faces = new JsonObject();
					JsonObject north = new JsonObject();
					north.addProperty("texture", "#tex");
					north.addProperty("tintindex", 0);
					// 若存在视差图幅大于画幅，默认取居中裁剪区域
					float u0 = 0, v0 = 0, u1 = 16, v1 = 16;
					if (layer.has("parallax")) {
						JsonObject par = layer.getAsJsonObject("parallax");
						float pw = Math.max(width, par.get("width").getAsFloat());
						float ph = Math.max(height, par.get("height").getAsFloat());
						float uw = 16f * (width / pw);
						float vh = 16f * (height / ph);
						u0 = (16f - uw) * 0.5f;
						u1 = u0 + uw;
						v0 = (16f - vh) * 0.5f;
						v1 = v0 + vh;
					}
					north.add("uv", array(u0, v0, u1, v1));
					faces.add("north", north);
					quad.add("faces", faces);
					elements.add(quad);
					layerModel.add("elements", elements);
					write("assets/twilightforest/models/polymer/magic_painting/" + id + "/layer_" + i + ".json", layerModel);
					writeTintableDisplayItem("polymer/magic_painting/" + id + "/layer_" + i, layerModelId);

					JsonObject layerMeta = new JsonObject();
					layerMeta.addProperty("item", "twilightforest:polymer/magic_painting/" + id + "/layer_" + i);
					layerMeta.addProperty("fullbright", fullbright);
					if (layer.has("parallax")) layerMeta.add("parallax", layer.get("parallax"));
					if (layer.has("opacity_modifier")) layerMeta.add("opacity_modifier", layer.get("opacity_modifier"));
					layersOut.add(layerMeta);
				}
				entry.add("layers", layersOut);
				manifest.add("twilightforest:" + id, entry);
			}
		}
		write("assets/twilightforest/polymer_entities/magic_paintings.json", manifest);
		System.out.println("已导出魔法画变体：" + manifest.size());
	}

	private static void writeTintableDisplayItem(String key, String modelId) throws Exception {
		JsonObject item = new JsonObject();
		JsonObject ref = new JsonObject();
		ref.addProperty("type", "minecraft:model");
		ref.addProperty("model", modelId);
		JsonArray tints = new JsonArray();
		JsonObject tint = new JsonObject();
		tint.addProperty("type", "minecraft:custom_model_data");
		tint.addProperty("index", 0);
		tint.addProperty("default", -1);
		tints.add(tint);
		ref.add("tints", tints);
		item.add("model", ref);
		write("assets/twilightforest/items/" + key + ".json", item);
	}

	private static void exportRedThread() throws Exception {
		model("special/block/red_thread",
			twilightforest.client.model.entity.RedThreadModel.create().bakeRoot(),
			"twilightforest:entity/red_thread", 1f, 0f);
	}

	private static void exportGiantBlocks() throws Exception {
		record GiantSpec(String name, String sideTex, String topTex, boolean tinted) {}
		List<GiantSpec> specs = List.of(
			new GiantSpec("giant_cobblestone", "minecraft:block/cobblestone", "minecraft:block/cobblestone", false),
			new GiantSpec("giant_log", "minecraft:block/oak_log", "minecraft:block/oak_log_top", false),
			new GiantSpec("giant_leaves", "minecraft:block/oak_leaves", "minecraft:block/oak_leaves", true),
			new GiantSpec("giant_obsidian", "minecraft:block/obsidian", "minecraft:block/obsidian", false)
		);
		for (GiantSpec spec : specs) {
			JsonArray entries = new JsonArray();
			for (int index = 0; index < 64; index++) {
				var indexedPos = twilightforest.block.GiantBlock.unpackCoords(index);
				JsonObject model = new JsonObject();
				model.addProperty("parent", "minecraft:block/block");
				JsonObject textures = new JsonObject();
				textures.addProperty("side", spec.sideTex());
				textures.addProperty("end", spec.topTex());
				textures.addProperty("particle", "#side");
				model.add("textures", textures);

				JsonObject elem = new JsonObject();
				elem.add("from", array(0, 0, 0));
				elem.add("to", array(16, 16, 16));
				JsonObject faces = new JsonObject();
				for (Direction side : Direction.values()) {
					var shifted = indexedPos.offset(giantMagicOffset(side));
					int[] uv = giantUvOffset(side, shifted.getX(), shifted.getY(), shifted.getZ());
					JsonObject face = new JsonObject();
					face.addProperty("texture", side.getAxis().isVertical() ? "#end" : "#side");
					face.add("uv", array(uv[0], uv[1], uv[0] + 4, uv[1] + 4));
					face.addProperty("cullface", side.getSerializedName());
					if (spec.tinted()) face.addProperty("tintindex", 0);
					faces.add(side.getSerializedName(), face);
				}
				elem.add("faces", faces);
				JsonArray elements = new JsonArray();
				elements.add(elem);
				model.add("elements", elements);

				String subModel = "polymer/giant/" + spec.name() + "/" + index;
				write("assets/twilightforest/models/" + subModel + ".json", model);

				JsonObject node = new JsonObject();
				node.addProperty("type", "minecraft:model");
				node.addProperty("model", "twilightforest:" + subModel);
				if (spec.tinted()) {
					JsonArray tints = new JsonArray();
					JsonObject tint = new JsonObject();
					tint.addProperty("type", "minecraft:custom_model_data");
					tint.addProperty("index", 0);
					tint.addProperty("default", -1);
					tints.add(tint);
					node.add("tints", tints);
				}
				JsonObject entry = new JsonObject();
				entry.addProperty("threshold", index);
				entry.add("model", node);
				entries.add(entry);
			}
			JsonObject dispatch = new JsonObject();
			dispatch.addProperty("type", "minecraft:range_dispatch");
			dispatch.addProperty("property", "minecraft:custom_model_data");
			dispatch.addProperty("index", 0);
			dispatch.add("entries", entries);
			dispatch.add("fallback", entries.get(0).getAsJsonObject().get("model"));
			JsonObject itemRoot = new JsonObject();
			itemRoot.add("model", dispatch);
			write("assets/twilightforest/items/polymer/giant/" + spec.name() + ".json", itemRoot);
		}
	}

	private static net.minecraft.core.BlockPos giantMagicOffset(Direction side) {
		return switch (side) {
			case DOWN -> new net.minecraft.core.BlockPos(0, 0, 2);
			case NORTH, SOUTH -> new net.minecraft.core.BlockPos(0, 1, 0);
			case WEST, EAST -> new net.minecraft.core.BlockPos(0, 1, -1);
			default -> new net.minecraft.core.BlockPos(0, 0, -1);
		};
	}

	private static int[] giantUvOffset(Direction side, int x, int y, int z) {
		int ox, oy;
		if (side.getAxis().isVertical()) {
			ox = x % 4;
			oy = (side.getStepY() * z + 1) % 4;
		} else if (side.getAxis() == Direction.Axis.Z) {
			ox = x % 4;
			oy = -y % 4;
		} else {
			ox = (z + 1) % 4;
			oy = -y % 4;
		}
		if (side == Direction.NORTH || side == Direction.EAST) ox = (4 - ox - 1) % 4;
		if (ox < 0) ox += 16;
		if (oy < 0) oy += 16;
		return new int[]{(ox % 4) * 4, (oy % 4) * 4};
	}

	/**
	 * 为使用纯原版方块池渲染的常色/特征色方块预烘焙着色纹理，避免实体开销并还原原版发色与发光符文。
	 */
	private static void exportTintedBlockModels() throws Exception {
		// 1. 城堡符文砖（4 色 x 8 符文）与城堡门发光符文覆层（4 色）
		Map<String, Integer> castleColors = Map.of(
			"pink", 0xFFFF00FF,
			"blue", 0xFF00FFFF,
			"yellow", 0xFFFFFF00,
			"violet", 0xFF4B0082
		);
		JsonObject runeTemplate = new JsonObject();
		runeTemplate.addProperty("parent", "minecraft:block/block");
		JsonObject tmplTex = new JsonObject();
		tmplTex.addProperty("particle", "#all");
		runeTemplate.add("textures", tmplTex);
		JsonArray tmplElems = new JsonArray();
		tmplElems.add(fullCubeElement("#all", 0));
		tmplElems.add(fullCubeElement("#rune", 15));
		runeTemplate.add("elements", tmplElems);
		write("assets/twilightforest/models/polymer/tinted_block/castle_rune_template.json", runeTemplate);

		for (var entry : castleColors.entrySet()) {
			String colorName = entry.getKey();
			int rgb = entry.getValue();
			writeTintedBlockTexture("twilightforest:block/castle_door_rune_corners", "block/polymer_tinted/" + colorName + "_castle_door_rune", rgb);
			for (int i = 0; i < 8; i++) {
				String texPath = "block/polymer_tinted/" + colorName + "_castle_rune_" + i;
				writeTintedBlockTexture("twilightforest:block/castleblock_magic_" + i, texPath, rgb);
				JsonObject m = new JsonObject();
				m.addProperty("parent", "twilightforest:polymer/tinted_block/castle_rune_template");
				JsonObject t = new JsonObject();
				t.addProperty("all", "twilightforest:block/castle_brick");
				t.addProperty("rune", "twilightforest:" + texPath);
				m.add("textures", t);
				write("assets/twilightforest/models/polymer/tinted_block/" + colorName + "_castle_rune_brick_" + i + ".json", m);
			}
		}

		// 2. 极光方块 16 变体（按极光色相渐变）与极光柱（柔和极光色）
		for (int i = 0; i < 16; i++) {
			float hue = 0.37f + (i / 15.0f) * 0.30f;
			int rgb = 0xFF000000 | twilightforest.util.ColorUtil.hsvToRGB(hue, 1.0f, 1.0f);
			String texPath = "block/polymer_tinted/aurora_block_" + i;
			writeTintedBlockTexture("twilightforest:block/aurora_block_" + i, texPath, rgb);
			writeSimpleCubeModel("polymer/tinted_block/aurora_block_" + i, "twilightforest:" + texPath);
		}
		int auroraBase = twilightforest.util.ColorUtil.hsvToRGB(0.45f, 1.0f, 1.0f);
		float[] hsb = twilightforest.util.ColorUtil.rgbToHSV((auroraBase >> 16) & 255, (auroraBase >> 8) & 255, auroraBase & 255);
		int auroraPastel = 0xFF000000 | twilightforest.util.ColorUtil.hsvToRGB(hsb[0], hsb[1] * 0.5f, Math.min(hsb[2] + 0.4f, 0.9f));
		writeTintedBlockTexture("twilightforest:block/aurora_pillar", "block/polymer_tinted/aurora_pillar", auroraPastel);
		writeTintedBlockTexture("twilightforest:block/aurora_pillar_top", "block/polymer_tinted/aurora_pillar_top", auroraPastel);
		JsonObject pillar = new JsonObject();
		pillar.addProperty("parent", "minecraft:block/cube_column");
		JsonObject pillarTex = new JsonObject();
		pillarTex.addProperty("end", "twilightforest:block/polymer_tinted/aurora_pillar_top");
		pillarTex.addProperty("side", "twilightforest:block/polymer_tinted/aurora_pillar");
		pillar.add("textures", pillarTex);
		write("assets/twilightforest/models/polymer/tinted_block/aurora_pillar.json", pillar);

		// 3. 魔法树叶、常青豆茎/荆棘树叶与 6 色彩虹橡木树叶（不依赖原版生物群系单一绿染）
		Map<String, Object[]> specialLeaves = new LinkedHashMap<>();
		specialLeaves.put("time_leaves", new Object[]{"twilightforest:block/time_leaves", 0xFF6A9C17});
		specialLeaves.put("transformation_leaves", new Object[]{"twilightforest:block/transformation_leaves", 0xFF6CCCEA});
		specialLeaves.put("mining_leaves", new Object[]{"twilightforest:block/mining_leaves", 0xFFFCF144});
		specialLeaves.put("sorting_leaves", new Object[]{"twilightforest:block/sorting_leaves", 0xFF364C03});
		specialLeaves.put("beanstalk_leaves", new Object[]{"minecraft:block/azalea_leaves", 0xFF619961});
		specialLeaves.put("thorn_leaves", new Object[]{"minecraft:block/spruce_leaves", 0xFF619961});
		for (var e : specialLeaves.entrySet()) {
			String name = e.getKey();
			String srcTex = (String) e.getValue()[0];
			int rgb = (Integer) e.getValue()[1];
			String texPath = "block/polymer_tinted/" + name;
			writeTintedBlockTexture(srcTex, texPath, rgb);
			writeSimpleCubeModel("polymer/tinted_block/" + name, "twilightforest:" + texPath);
		}
		int[] rainbowPalette = {0xFFE84A5F, 0xFFF7A046, 0xFFF2E252, 0xFF52D16F, 0xFF4CA8F5, 0xFFA463F2};
		for (int i = 0; i < rainbowPalette.length; i++) {
			String texPath = "block/polymer_tinted/rainbow_oak_leaves_" + i;
			writeTintedBlockTexture("minecraft:block/oak_leaves", texPath, rainbowPalette[i]);
			writeSimpleCubeModel("polymer/tinted_block/rainbow_oak_leaves_" + i, "twilightforest:" + texPath);
		}
	}

	private static JsonObject fullCubeElement(String textureRef, int emission) {
		JsonObject elem = new JsonObject();
		elem.add("from", array(0, 0, 0));
		elem.add("to", array(16, 16, 16));
		if (emission > 0) elem.addProperty("light_emission", emission);
		JsonObject faces = new JsonObject();
		for (Direction d : Direction.values()) {
			JsonObject f = new JsonObject();
			f.addProperty("cullface", d.getSerializedName());
			f.addProperty("texture", textureRef);
			faces.add(d.getSerializedName(), f);
		}
		elem.add("faces", faces);
		return elem;
	}

	private static void writeSimpleCubeModel(String modelPath, String texture) throws Exception {
		JsonObject m = new JsonObject();
		m.addProperty("parent", "minecraft:block/cube_all");
		JsonObject t = new JsonObject();
		t.addProperty("all", texture);
		m.add("textures", t);
		write("assets/twilightforest/models/" + modelPath + ".json", m);
	}

	private static void writeTintedBlockTexture(String srcTextureId, String destRelPath, int tintRgb) throws Exception {
		String srcRes = "assets/" + srcTextureId.replace(":", "/textures/") + ".png";
		byte[] bytes = resourceBytes(srcRes);
		if (bytes == null) throw new IllegalStateException("预着色源纹理不存在：" + srcRes);
		var img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
		var out = new java.awt.image.BufferedImage(img.getWidth(), img.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
		int tr = (tintRgb >> 16) & 255, tg = (tintRgb >> 8) & 255, tb = tintRgb & 255;
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				int argb = img.getRGB(x, y);
				int a = (argb >>> 24) & 255;
				int r = ((argb >> 16) & 255) * tr / 255;
				int g = ((argb >> 8) & 255) * tg / 255;
				int b = (argb & 255) * tb / 255;
				out.setRGB(x, y, (a << 24) | (r << 16) | (g << 8) | b);
			}
		}
		Path dest = output.resolve("assets/twilightforest/textures/" + destRelPath + ".png");
		Files.createDirectories(dest.getParent());
		javax.imageio.ImageIO.write(out, "png", dest.toFile());
		byte[] mcmeta = resourceBytes(srcRes + ".mcmeta");
		if (mcmeta != null) Files.write(Path.of(dest + ".mcmeta"), mcmeta);
	}

	/** 预烘焙透明或白闪实体贴图（例如冰晶 60% 半透明与九头蛇迫击炮引信白闪）。 */
	private static String bakeOverlayTexture(String srcTextureId, String destName, float whiteMix, float alphaScale) throws Exception {
		String srcRes = "assets/" + srcTextureId.replace(":", "/textures/") + ".png";
		byte[] bytes = resourceBytes(srcRes);
		if (bytes == null) throw new IllegalStateException("实体烘焙源纹理不存在：" + srcRes);
		var img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
		var out = new java.awt.image.BufferedImage(img.getWidth(), img.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				int argb = img.getRGB(x, y);
				int a = Math.clamp(Math.round(((argb >>> 24) & 255) * alphaScale), 0, 255);
				int r = Math.clamp(Math.round(((argb >> 16) & 255) * (1.0f - whiteMix) + 255.0f * whiteMix), 0, 255);
				int g = Math.clamp(Math.round(((argb >> 8) & 255) * (1.0f - whiteMix) + 255.0f * whiteMix), 0, 255);
				int b = Math.clamp(Math.round((argb & 255) * (1.0f - whiteMix) + 255.0f * whiteMix), 0, 255);
				out.setRGB(x, y, (a << 24) | (r << 16) | (g << 8) | b);
			}
		}
		String destId = "twilightforest:polymer/baked/" + destName;
		Path dest = output.resolve("assets/twilightforest/textures/polymer/baked/" + destName + ".png");
		Files.createDirectories(dest.getParent());
		javax.imageio.ImageIO.write(out, "png", dest.toFile());
		byte[] mcmeta = resourceBytes(srcRes + ".mcmeta");
		if (mcmeta != null) Files.write(Path.of(dest + ".mcmeta"), mcmeta);
		return destId;
	}

	private static void exportCompositeGeometry() throws Exception {
		Path root = Path.of("src/main/resources/assets/twilightforest/models");
		try (var paths = Files.walk(root)) {
			for (Path path : paths.filter(file -> file.toString().endsWith(".json")).toList()) {
				JsonObject source = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
				if (!source.has("loader")) continue;
				if (!source.get("loader").getAsString().equals("neoforge:composite")) throw new IllegalStateException("未处理的原始几何加载器：" + path);
				JsonObject result = source.deepCopy(); result.remove("loader"); result.remove("children");
				JsonObject textures = result.has("textures") ? result.getAsJsonObject("textures") : new JsonObject();
				JsonArray elements = new JsonArray(); result.add("textures", textures); result.add("elements", elements);
				for (var child : source.getAsJsonObject("children").entrySet()) {
					JsonObject definition = child.getValue().getAsJsonObject();
					JsonObject geometry = originalModel(definition.get("parent").getAsString());
					for (var property : definition.entrySet()) geometry.add(property.getKey(), property.getValue());
					for (var texture : geometry.getAsJsonObject("textures").entrySet()) {
						if (textures.has(texture.getKey()) && !textures.get(texture.getKey()).equals(texture.getValue()) && !texture.getKey().equals("particle")) throw new IllegalStateException("组合模型存在不明确的纹理覆盖：" + path);
						if (!textures.has(texture.getKey())) textures.add(texture.getKey(), texture.getValue());
					}
					for (var element : geometry.getAsJsonArray("elements")) {
						JsonObject cube = element.getAsJsonObject().deepCopy(); int emission = 0;
						for (var face : cube.getAsJsonObject("faces").entrySet()) {
							JsonObject data = face.getValue().getAsJsonObject();
							if (data.has("neoforge_data")) {
								JsonObject light = data.getAsJsonObject("neoforge_data");
								if (light.has("block_light")) emission = Math.max(emission, light.get("block_light").getAsInt());
								data.remove("neoforge_data");
							}
						}
						if (emission > 0) cube.addProperty("light_emission", emission);
						elements.add(cube);
					}
				}
				write("assets/twilightforest/polymer_converted/" + root.relativize(path).toString().replace('\\', '/'), result);
			}
		}
	}

	private static void exportBoatCarrier() throws Exception {
		for (boolean chest : List.of(false, true)) {
			String path = "entity/" + (chest ? "chest_boat" : "boat") + "/pale_oak.png";
			byte[] original;
			try (var stream = vanilla.getInputStream(vanilla.getEntry("assets/minecraft/textures/" + path))) {original = stream.readAllBytes();}
			Path copy = output.resolve("assets/twilightforest/textures/polymer/" + path);
			Files.createDirectories(copy.getParent()); Files.write(copy, original);
			var image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(original));
			Path transparent = output.resolve("assets/minecraft/textures/" + path); Files.createDirectories(transparent.getParent());
			javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(image.getWidth(), image.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", transparent.toFile());
			LayerDefinition factory = chest ? net.minecraft.client.model.object.boat.BoatModel.createChestBoatModel() : net.minecraft.client.model.object.boat.BoatModel.createBoatModel();
			model("polymer_pale_oak_" + (chest ? "chest_boat" : "boat"), factory.bakeRoot(), "twilightforest:polymer/" + path.replace(".png", ""), 1, 0);
		}
	}

	private static void exportVariants(TFEntityModelCatalog.Entry entry, Map<String, java.util.function.Supplier<LayerDefinition>> factories, JsonObject data) throws Exception {
		Set<String> textures = new TreeSet<>();
		if (entry.id().equals("tiny_bird") || entry.id().equals("dwarf_rabbit")) {
			Path directory = Path.of("src/generated/resources/data/twilightforest/twilight/" + entry.id() + "_variant");
			try (var files = Files.list(directory)) {
				for (Path file : files.filter(path -> path.toString().endsWith(".json")).sorted().toList())
					textures.add(textureId(JsonParser.parseString(Files.readString(file)).getAsJsonObject().get("texture").getAsString()));
			}
		} else if (entry.id().equals("hostile_wolf")) {
			for (var file : Collections.list(vanilla.entries())) {
				if (!file.getName().startsWith("data/minecraft/wolf_variant/") || !file.getName().endsWith(".json")) continue;
				try (var reader = new java.io.InputStreamReader(vanilla.getInputStream(file), java.nio.charset.StandardCharsets.UTF_8)) {
					JsonObject variant = JsonParser.parseReader(reader).getAsJsonObject();
					for (String assets : List.of("assets", "baby_assets")) for (String state : List.of("wild", "angry"))
						textures.add(variant.getAsJsonObject(assets).get(state).getAsString());
				}
			}
		} else if (entry.id().equals("helmet_crab")) {
			textures.addAll(List.of(entry.texture(), "twilightforest:entity/helmetcrabblue"));
		} else if (entry.id().equals("carminite_ghastguard") || entry.id().equals("carminite_ghastling")) {
			textures.addAll(List.of(entry.texture(), "twilightforest:entity/towerghast_openeyes", "twilightforest:entity/towerghast_fire"));
		}
		if (textures.isEmpty()) return;
		JsonObject adult = new JsonObject(), baby = new JsonObject();
		data.add("textures", adult);
		if (!entry.babyLayer().isEmpty()) data.add("baby_textures", baby);
		for (String texture : textures) {
			String id = texture.equals(entry.texture()) ? entry.id() : entry.id() + "_" + texture.replace(':', '_').replace('/', '_');
			adult.addProperty(texture, id);
			if (!MODELS.contains(id)) model(id, factories.get(entry.layer()).get().bakeRoot(), texture, entry.scale(), 1.501f);
			if (!entry.babyLayer().isEmpty()) {
				baby.addProperty(texture, id + "_baby");
				if (!MODELS.contains(id + "_baby")) model(id + "_baby", factories.get(entry.babyLayer()).get().bakeRoot(), texture, entry.scale(), 1.501f);
			}
		}
	}

	private static String textureId(String texture) {
		return texture.replace(":textures/", ":").replace(".png", "");
	}

	private static Field field(String name) {
		try { Field field = ModelPart.class.getDeclaredField(name); field.setAccessible(true); return field; }
		catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
	}

	private static void model(String id, String clazz, String texture, float scale, float origin) throws Exception {
		ModelPart root;
		if (clazz.equals("@armor")) {
			var method = Class.forName("twilightforest.client.model.armor.PhantomArmorModel").getMethod("addPieces", net.minecraft.client.model.geom.builders.CubeDeformation.class);
			var mesh = (net.minecraft.client.model.geom.builders.MeshDefinition) method.invoke(null, new net.minecraft.client.model.geom.builders.CubeDeformation(1));
			root = LayerDefinition.create(mesh,64,32).bakeRoot();
		} else {
			var method = Class.forName("twilightforest.client.model.entity." + clazz).getMethod("create");
			root = ((LayerDefinition) method.invoke(null)).bakeRoot();
		}
		model(id, root, texture, scale, origin);
	}

	private static void model(String id, ModelPart root, String texture, float scale, float origin) throws Exception {
		texture = texture.contains(":") ? texture : "twilightforest:entity/" + texture.substring(0, texture.length()-4);
		texture = atlasTexture(texture, id);
		MODELS.add(id);
		JsonObject data = new JsonObject(); data.addProperty("scale", scale); data.addProperty("origin", origin);
		JsonArray bones = new JsonArray(); data.add("bones", bones);
		bone(id, "root", -1, root, texture, bones);
		write("assets/twilightforest/polymer_entities/" + id + ".json", data);
		System.out.println("已导出模型 " + id + "，骨骼数 " + bones.size());
	}

	private static String atlasTexture(String texture, String id) throws Exception {
		String resource = "assets/" + texture.replace(":", "/textures/") + ".png";
		byte[] image = resourceBytes(resource);
		if (image == null) throw new IllegalStateException("纹理不存在：" + texture + "，模型：" + id);
		// 转换网格使用独立的精灵名，避免与原版胸箱、粒子等图集争用同名精灵。
		String alias = "twilightforest:polymer/entity_texture/" + texture.replace(':', '/');
		Path target = output.resolve("assets/" + alias.replace(":", "/textures/") + ".png");
		if (!Files.exists(target)) {
			Files.createDirectories(target.getParent()); Files.write(target, image);
			byte[] metadata = resourceBytes(resource + ".mcmeta");
			if (metadata != null) Files.write(Path.of(target + ".mcmeta"), metadata);
		}
		TEXTURES.add(alias);
		return alias;
	}

	private static byte[] resourceBytes(String resource) throws Exception {
		for (Path root : List.of(Path.of("src/main/resources"), Path.of("src/generated/resources"), output)) {
			Path file = root.resolve(resource);
			if (Files.exists(file)) return Files.readAllBytes(file);
		}
		var entry = vanilla.getEntry(resource);
		if (entry == null) return null;
		try (var stream = vanilla.getInputStream(entry)) {return stream.readAllBytes();}
	}

	static JsonObject scene(String id, List<TFRenderCapture.Draw> draws) throws Exception {
		JsonObject data = new JsonObject(); data.addProperty("scale", 1); data.addProperty("origin", 0);
		JsonArray bones = new JsonArray(); data.add("bones", bones);
		int drawIndex = 0;
		for (var draw : draws) {
			String texture = atlasTexture(draw.texture(), id);
			int start = bones.size();
			bone(id, "draw_" + drawIndex++, -1, draw.part(), texture, bones);
			if (start == bones.size()) continue;
			bones.get(start).getAsJsonObject().add("transform", matrix(draw.matrix()));
			for (int i = start; i < bones.size(); i++) {
				JsonObject bone = bones.get(i).getAsJsonObject();
				bone.addProperty("color", draw.color()); bone.addProperty("full_bright", draw.fullBright());
				if (draw.fullBright() && bone.has("model")) {
					String path = "assets/" + bone.get("model").getAsString().replace(":", "/models/") + ".json";
					JsonObject geometry = JsonParser.parseString(Files.readString(output.resolve(path))).getAsJsonObject();
					for (var element : geometry.getAsJsonArray("elements")) element.getAsJsonObject().addProperty("light_emission", 15);
					write(path, geometry);
				}
			}
		}
		if (bones.isEmpty()) throw new IllegalStateException("原始渲染器没有提交几何：" + id);
		MODELS.add(id);
		write("assets/twilightforest/polymer_entities/" + id + ".json", data);
		return data;
	}

	static JsonObject itemScene(String id, JsonObject scene, String base) throws Exception {
		JsonArray bones = scene.getAsJsonArray("bones"), models = new JsonArray();
		List<org.joml.Matrix4f> matrices = new ArrayList<>();
		JsonObject baseModel = originalModel(base);
		for (int i = 0; i < bones.size(); i++) {
			JsonObject bone = bones.get(i).getAsJsonObject();
			int parent = bone.get("parent").getAsInt();
			org.joml.Matrix4f pose = parent < 0 ? new org.joml.Matrix4f() : new org.joml.Matrix4f(matrices.get(parent));
			if (bone.has("transform")) pose.mul(net.minecraft.util.ExtraCodecs.MATRIX4F.parse(com.mojang.serialization.JsonOps.INSTANCE, bone.get("transform")).getOrThrow());
			float[] position = vector(bone, "position"), rotation = vector(bone, "rotation"), scale = vector(bone, "scale");
			pose.translate(position[0] / 16, position[1] / 16, position[2] / 16).rotateZYX(rotation[2], rotation[1], rotation[0]).scale(scale[0], scale[1], scale[2]);
			matrices.add(pose);
			if (!bone.has("model")) continue;
			String wrapper = "polymer/special/" + id + "/" + i;
			JsonObject model = new JsonObject(); model.add("parent", bone.get("model"));
			if (baseModel.has("display")) model.add("display", baseModel.get("display"));
			if (baseModel.has("gui_light")) model.add("gui_light", baseModel.get("gui_light"));
			write("assets/twilightforest/models/" + wrapper + ".json", model);
			JsonObject node = new JsonObject(); node.addProperty("type", "minecraft:model"); node.addProperty("model", "twilightforest:" + wrapper);
			org.joml.Matrix4f transform = new org.joml.Matrix4f(pose).scale(bone.has("geometry_scale") ? bone.get("geometry_scale").getAsFloat() : 1).translate(-.5f, -.5f, -.5f);
			node.add("transformation", matrix(transform));
			JsonObject tint = new JsonObject(); tint.addProperty("type", "minecraft:constant"); tint.addProperty("value", bone.get("color").getAsInt());
			JsonArray tints = new JsonArray(); tints.add(tint); node.add("tints", tints);
			// 使用目标版本的原版编解码器验证矩阵字段，禁止输出客户端不能读取的节点。
			var decoded = net.minecraft.client.renderer.item.CuboidItemModelWrapper.Unbaked.MAP_CODEC.codec().parse(com.mojang.serialization.JsonOps.INSTANCE, node).getOrThrow();
			if (!decoded.transformation().orElseThrow().getMatrix().equals(transform, .00001f)) throw new IllegalStateException("物品矩阵转换改变了几何：" + id);
			models.add(node);
		}
		JsonObject composite = new JsonObject(); composite.addProperty("type", "minecraft:composite"); composite.add("models", models);
		return composite;
	}

	static JsonObject originalModel(String id) throws Exception {
		if (!id.contains(":")) id = "minecraft:" + id;
		String resource = "assets/" + id.replace(":", "/models/") + ".json";
		JsonObject result = null;
		for (String root : List.of("src/main/resources", "src/generated/resources")) {
			Path file = Path.of(root, resource);
			if (Files.exists(file)) result = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		}
		if (result == null && vanilla.getEntry(resource) != null) try (var reader = new java.io.InputStreamReader(vanilla.getInputStream(vanilla.getEntry(resource)), java.nio.charset.StandardCharsets.UTF_8)) {
			result = JsonParser.parseReader(reader).getAsJsonObject();
		}
		if (result == null) throw new IllegalStateException("找不到原始基础模型：" + id);
		if (result.has("parent") && !result.get("parent").getAsString().contains("builtin/")) {
			JsonObject parent = originalModel(result.get("parent").getAsString());
			for (var entry : result.entrySet()) parent.add(entry.getKey(), entry.getValue());
			result = parent;
		}
		return result;
	}

	private static float[] vector(JsonObject data, String name) {
		JsonArray values = data.getAsJsonArray(name);
		return new float[]{values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat()};
	}

	private static JsonElement matrix(org.joml.Matrix4f matrix) {
		return net.minecraft.util.ExtraCodecs.MATRIX4F.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, matrix).getOrThrow();
	}

	@SuppressWarnings("unchecked")
	private static void bone(String id, String name, int parent, ModelPart part, String texture, JsonArray bones) throws Exception {
		if (id.startsWith("special/") && !part.visible) return;
		if (id.equals("knight_phantom_armor") && (name.contains("_leg") || name.equals("root/head/hat"))) return;
		if (id.equals("minoshroom") && (name.equals("root/left_leg") || name.equals("root/right_leg"))) return;
		if (id.equals("lich_eyes") && !name.equals("root") && !name.equals("root/head")) return;
		if (id.equals("hydra") && (name.startsWith("root/head_") || name.startsWith("root/neck_"))) return;
		// 3D 盔甲外置附件模型只保留突出装饰骨骼，避免与原版实体盔甲层重叠闪烁。
		if (id.startsWith("armor_") && !keepArmorPart(id, name)) return;
		int index = bones.size();
		JsonObject bone = new JsonObject(); bone.addProperty("name", name); bone.addProperty("parent", parent);
		bone.add("position", array(part.x, part.y, part.z)); bone.add("rotation", array(part.xRot, part.yRot, part.zRot));
		bone.add("scale", array(part.xScale, part.yScale, part.zScale));
		List<ModelPart.Cube> cubes = (List<ModelPart.Cube>) CUBES.get(part);
		if (id.startsWith("special/") && part.skipDraw) cubes = List.of();
		if (id.equals("snow_guardian")) cubes = List.of(); // 原渲染器使用 NoopModel，只绘制装备。
		if (id.startsWith("armor_") && (name.equals("root") || name.equals("root/head") || name.equals("root/body"))) cubes = List.of();
		if (!cubes.isEmpty()) {
			float divisor = 1;
			for (var cube : cubes) for (var polygon : cube.polygons) if (polygon != null) {
				var vertices = polygon.vertices();
				Vector3f edgeA = new Vector3f(vertices[1].x()-vertices[0].x(), vertices[1].y()-vertices[0].y(), vertices[1].z()-vertices[0].z());
				Vector3f edgeB = new Vector3f(vertices[2].x()-vertices[0].x(), vertices[2].y()-vertices[0].y(), vertices[2].z()-vertices[0].z());
				if (edgeA.cross(edgeB).lengthSquared() < .000001f) continue;
				for (var v : vertices)
					while (Math.max(Math.max(Math.abs(v.x()), Math.abs(v.y())), Math.abs(v.z())) / divisor > 16) divisor *= 2;
			}
			JsonArray elements = new JsonArray();
			for (var cube : cubes) {
				JsonObject element = cube(cube, divisor);
				if (element != null) elements.add(element);
			}
			if (!elements.isEmpty()) {
				String modelId = "twilightforest:polymer/entity/" + id + "/" + name;
				bone.addProperty("model", modelId); bone.addProperty("geometry_scale", divisor);
				JsonObject model = new JsonObject(); model.addProperty("ambientocclusion", false);
				JsonObject textures = new JsonObject(); textures.addProperty("body", texture);
				textures.addProperty("particle", "#body"); model.add("textures", textures);
				model.add("elements", elements);
				// 用原版客户端模型解析器校验导出的每个骨骼模型，杜绝空面或非法元素进入资源包。
				net.minecraft.client.resources.model.cuboid.CuboidModel.fromStream(new java.io.StringReader(JSON.toJson(model)));
				write("assets/twilightforest/models/polymer/entity/" + id + "/" + name + ".json", model);
				JsonObject item = new JsonObject(); JsonObject ref = new JsonObject(); ref.addProperty("type", "minecraft:model"); ref.addProperty("model", modelId);
				JsonArray tints = new JsonArray(); JsonObject tint = new JsonObject(); tint.addProperty("type", "minecraft:custom_model_data"); tint.addProperty("index", 0); tint.addProperty("default", -1); tints.add(tint); ref.add("tints", tints); item.add("model", ref);
				write("assets/twilightforest/items/polymer/entity/" + id + "/" + name + ".json", item);
			}
		}
		bones.add(bone);
		for (var child : ((Map<String, ModelPart>) CHILDREN.get(part)).entrySet()) bone(id, name + "/" + child.getKey(), index, child.getValue(), texture, bones);
	}

	private static JsonObject cube(ModelPart.Cube cube, float divisor) {
		Vector3f min = new Vector3f(Float.POSITIVE_INFINITY), max = new Vector3f(Float.NEGATIVE_INFINITY);
		for (var polygon : cube.polygons) if (polygon != null) for (var v : polygon.vertices()) {
			min.min(new Vector3f(v.x(), v.y(), v.z())); max.max(new Vector3f(v.x(), v.y(), v.z()));
		}
		JsonObject faces = new JsonObject();
		for (var polygon : cube.polygons) if (polygon != null) {
			var vertices = polygon.vertices();
			Vector3f edgeA = new Vector3f(vertices[1].x()-vertices[0].x(), vertices[1].y()-vertices[0].y(), vertices[1].z()-vertices[0].z());
			Vector3f edgeB = new Vector3f(vertices[2].x()-vertices[0].x(), vertices[2].y()-vertices[0].y(), vertices[2].z()-vertices[0].z());
			if (edgeA.cross(edgeB).lengthSquared() < .000001f) continue;
			var n = polygon.normal(); Direction direction = n.x() > .5 ? Direction.EAST : n.x() < -.5 ? Direction.WEST : n.y() > .5 ? Direction.UP : n.y() < -.5 ? Direction.DOWN : n.z() > .5 ? Direction.SOUTH : Direction.NORTH;
			float[][] uv = new float[4][2];
			for (int i=0; i<4; i++) {
				Vector3f corner = FaceInfo.fromFacing(direction).getVertexInfo(i).select(min,max);
				ModelPart.Vertex nearest = null; float distance = Float.POSITIVE_INFINITY;
				for (var v : polygon.vertices()) {
					float d = corner.distanceSquared(v.x(), v.y(), v.z());
					if (d < distance) { nearest=v; distance=d; }
				}
				if (nearest == null || distance > .001) throw new IllegalStateException("无法匹配模型面顶点");
				uv[i][0]=nearest.u()*16; uv[i][1]=nearest.v()*16;
			}
			JsonObject face = new JsonObject(); face.addProperty("texture", "#body"); face.addProperty("tintindex", 0);
			boolean found=false;
			for (int rotation=0; rotation<4; rotation++) {
				float[] a=uv[(4-rotation)%4], b=uv[(5-rotation)%4], c=uv[(6-rotation)%4], d=uv[(7-rotation)%4];
				if (near(a[0],b[0]) && near(c[0],d[0]) && near(a[1],d[1]) && near(b[1],c[1])) {
					face.add("uv", array(a[0],a[1],c[0],c[1])); if (rotation!=0) face.addProperty("rotation",rotation*90); found=true; break;
				}
			}
			if (!found) throw new IllegalStateException("不能无损转换模型面 UV");
			faces.add(direction.getSerializedName(),face);
		}
		// 跳过零体积/零面积占位立方体（例如 BlockChainGoblin/Yeti/Adherent/HelmetCrab 的空盒），
		// 原版 26.3 CuboidModelElement 要求每个元素至少包含 1 个有效面。
		if (faces.isEmpty()) return null;
		JsonObject element = new JsonObject(); element.add("from", array(min.x/divisor+8, min.y/divisor+8, min.z/divisor+8));
		element.add("to", array(max.x/divisor+8, max.y/divisor+8, max.z/divisor+8)); element.addProperty("shade", false);
		element.add("faces", faces);
		return element;
	}
	private static boolean keepArmorPart(String id, String name) {
		if (name.equals("root")) return true;
		return switch (id) {
			case "armor_knightmetal_head", "armor_phantom_head" -> name.equals("root/head") || name.startsWith("root/head/left_horn") || name.startsWith("root/head/right_horn");
			case "armor_yeti_head" -> name.equals("root/head") || name.startsWith("root/head/horn_");
			case "armor_arctic_head" -> name.equals("root/head") || name.endsWith("_hood");
			case "armor_travellers_wings" -> name.equals("root/body") || name.startsWith("root/body/wingBase");
			case "armor_travellers_belt" -> name.equals("root/body") || Set.of("root/body/buckle", "root/body/frontRight", "root/body/frontLeft", "root/body/sideRight", "root/body/sideLeft", "root/body/back").contains(name);
			default -> true;
		};
	}

	private static boolean near(float a,float b) {return Math.abs(a-b)<.0001;}
	private static JsonArray array(float... values) { JsonArray array = new JsonArray(); for(float v:values) array.add(v); return array; }
	static void write(String path, JsonObject value) throws Exception { Path file=output.resolve(path); Files.createDirectories(file.getParent()); Files.writeString(file,JSON.toJson(value)); }
}
