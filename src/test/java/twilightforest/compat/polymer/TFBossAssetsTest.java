package twilightforest.compat.polymer;

import com.google.gson.*;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TFBossAssetsTest {
	@Test void allExportedGeometryHasCompleteVanillaResources() {
		TFBossModels.load();
		java.util.Set<String> atlasTextures = new java.util.HashSet<>();
		for (var texture : TFResourcePack.read("assets/twilightforest/polymer_entities/textures.json").getAsJsonArray("textures"))
			atlasTextures.add(texture.getAsString());
		int meshes = 0;
		var names = TFResourcePack.read("assets/twilightforest/polymer_entities/index.json").getAsJsonArray("models");
		assertTrue(names.size() > 100, "必须覆盖普通生物、船与模型变体");
		for (var modelName : names) {
			String key = modelName.getAsString();
			var model = TFBossModels.get(key);
			assertTrue(model.scale() > 0);
			assertTrue(Float.isFinite(model.origin()));
			assertFalse(model.bones().isEmpty());
			for (int index = 0; index < model.bones().size(); index++) {
				var bone = model.bones().get(index);
				assertTrue(bone.parent() >= -1 && bone.parent() < index, key + ":" + bone.name());
				if (bone.parent() >= 0) assertTrue(bone.name().startsWith(model.bones().get(bone.parent()).name() + "/"));
				assertFinite(bone.position()); assertFinite(bone.rotation()); assertFinite(bone.scale());
				if (bone.model() == null) continue;
				assertTrue(bone.geometryScale() >= 1 && Float.isFinite(bone.geometryScale()));
				JsonObject geometry = resource("models", bone.model());
				JsonObject item = resource("items", bone.model()).getAsJsonObject("model");
				assertEquals("minecraft:model", item.get("type").getAsString());
				assertEquals(bone.model(), item.get("model").getAsString());
				String texture = geometry.getAsJsonObject("textures").get("body").getAsString();
				assertTrue(atlasTextures.contains(texture), "实体纹理必须进入物品图集：" + texture);
				try (var image = getClass().getResourceAsStream("/" + path("textures", texture, ".png"))) {
					assertNotNull(image, texture);
				} catch (java.io.IOException e) {throw new AssertionError(e);}
				assertFalse(geometry.has("loader"));
				assertFalse(geometry.getAsJsonArray("elements").isEmpty(), bone.model());
				for (JsonElement element : geometry.getAsJsonArray("elements")) {
					JsonObject cube = element.getAsJsonObject();
					JsonArray from = cube.getAsJsonArray("from"), to = cube.getAsJsonArray("to");
					for (int axis = 0; axis < 3; axis++) {
						float min = from.get(axis).getAsFloat(), max = to.get(axis).getAsFloat();
						assertTrue(Float.isFinite(min) && Float.isFinite(max));
						assertTrue(min >= -16 && max <= 32 && min <= max, bone.model());
					}
					JsonObject faces = cube.getAsJsonObject("faces");
					assertFalse(faces.isEmpty(), "导出的立方体元素不能出现空面集合：" + bone.model());
					for (var face : faces.entrySet()) {
						JsonObject definition = face.getValue().getAsJsonObject();
						for (var uv : definition.getAsJsonArray("uv")) assertTrue(Float.isFinite(uv.getAsFloat()));
						assertEquals("#body", definition.get("texture").getAsString());
						if (definition.has("rotation")) assertTrue(List.of(0, 90, 180, 270).contains(definition.get("rotation").getAsInt()));
					}
				}
				meshes++;
			}
		}
		assertTrue(meshes > 700, "应覆盖原生物、船、部件和贴图变体的完整几何");
	}

	@Test void entityCatalogUsesActualRegistryIdsRatherThanJavaFieldNames() throws Exception {
		JsonObject entities = TFResourcePack.read("assets/twilightforest/polymer_entities/entities.json");
		String source = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/twilightforest/init/TFEntities.java"));
		var ids = java.util.regex.Pattern.compile("(?m)^\\s*public static final .*?\\b([A-Z_]+)\\s*=\\s*\\w+\\(\"([^\"]+)\"").matcher(source);
		int count = 0;
		while (ids.find()) {assertTrue(entities.has(ids.group(2)), ids.group(1) + ":" + ids.group(2)); count++;}
		assertEquals(entities.size(), count);
		assertEquals("geometry", entities.getAsJsonObject("block_and_chain_goblin").get("mode").getAsString());
		assertEquals("item", entities.getAsJsonObject("thrown_weapon").get("mode").getAsString());
		assertEquals("item", entities.getAsJsonObject("slime_projectile").get("mode").getAsString());
		assertEquals("block", entities.getAsJsonObject("ice_bomb").get("mode").getAsString());
	}

	@Test void originalEntityTextureVariantsResolveToTheirOwnMeshes() {
		TFBossModels.load();
		JsonObject entries = TFResourcePack.read("assets/twilightforest/polymer_entities/entities.json");
		for (String id : List.of("tiny_bird", "dwarf_rabbit", "helmet_crab", "hostile_wolf", "carminite_ghastguard", "carminite_ghastling")) {
			JsonObject entry = entries.getAsJsonObject(id);
			assertTrue(entry.getAsJsonObject("textures").size() > 1, id);
			for (var texture : entry.getAsJsonObject("textures").entrySet()) {
				String file = texture.getKey().replace(":", ":textures/") + ".png";
				assertEquals(texture.getValue().getAsString(), TFBossModels.textureModel(entry, file, false));
				assertNotNull(TFBossModels.get(texture.getValue().getAsString()));
			}
		}
		assertEquals(4, entries.getAsJsonObject("tiny_bird").getAsJsonObject("textures").size());
		var rabbit = entries.getAsJsonObject("dwarf_rabbit");
		assertEquals(3, rabbit.getAsJsonObject("baby_textures").size());
		assertTrue(TFBossModels.textureModel(rabbit, "twilightforest:textures/entity/bunnywhite.png", true).endsWith("_baby"));
		assertNotEquals(TFBossModels.get("bighorn_wool").bones(), TFBossModels.get("bighorn_wool_baby").bones());
	}

	@Test void boatCarrierPreservesOriginalTexturesAndChestBoatUvLayout() throws Exception {
		for (String folder : List.of("boat", "chest_boat")) {
			String path = "entity/" + folder + "/pale_oak.png";
			try (var stream = getClass().getResourceAsStream("/assets/minecraft/textures/" + path)) {
				assertNotNull(stream);
				var transparent = javax.imageio.ImageIO.read(stream);
				for (int y = 0; y < transparent.getHeight(); y++) for (int x = 0; x < transparent.getWidth(); x++)
					assertEquals(0, transparent.getRGB(x, y) >>> 24, "原版载体应透明");
			}
			try (var stream = getClass().getResourceAsStream("/assets/twilightforest/textures/polymer/" + path)) {
				assertNotNull(stream);
				var original = javax.imageio.ImageIO.read(stream);
				assertTrue(java.util.Arrays.stream(original.getRGB(0, 0, original.getWidth(), original.getHeight(), null, 0, original.getWidth())).anyMatch(color -> (color >>> 24) > 0));
			}
		}
		TFBossModels.load();
		for (var bone : TFBossModels.get("canopy_chest_boat").bones()) if (bone.model() != null)
			assertEquals("twilightforest:polymer/entity_texture/twilightforest/entity/chest_boat/canopy", resource("models", bone.model()).getAsJsonObject("textures").get("body").getAsString());
	}

	@Test void hydraUsesRealHeadsAndPhantomArmorMatchesItsEquipment() {
		TFBossModels.load();
		for (var bone : TFBossModels.get("hydra").bones()) {
			assertFalse(bone.name().startsWith("root/head_"));
			assertFalse(bone.name().startsWith("root/neck_"));
		}
		for (var bone : TFBossModels.get("knight_phantom_armor").bones()) assertFalse(bone.name().contains("_leg"));
		assertEquals("twilightforest:item/shield", resource("items", "twilightforest:polymer/entity/lich_shield").getAsJsonObject("model").get("model").getAsString());
	}

	@Test void runtimeVisualClassesDoNotReferenceClientClasses() throws Exception {
		for (Class<?> type : List.of(
			TFBossModels.class, TFBossVisual.class, TFShieldVisual.class, TFProjectileVisual.class,
			TFMovingBlockVisual.class, TFBoatVisual.class, TFSpecialBlockVisual.class, TFExtraBlockVisual.class,
			TFMagicPaintingVisual.class, TFLivingVisual.class, TFCreativeMenu.class, TFEquipmentMenu.class,
			TFEnvironmentEffects.class, TFJarLids.class, TFPartHolder.class, TFBlockVisual.class,
			TFBlockOverlay.class, TFItemOverlay.class, TFEntityOverlay.class, TFResourcePack.class,
			TFPolymer.class, TFVanillaControls.class, TFVanillaNetworking.class,
			TFVanillaOreMeter.class, TFVanillaDialogs.class
		)) {
			try (var stream = type.getResourceAsStream(type.getSimpleName() + ".class")) {
				assertNotNull(stream, type.getName());
				String constants = new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.ISO_8859_1);
				assertFalse(constants.contains("net/minecraft/client/"), type.getName());
				assertFalse(constants.contains("twilightforest/client/"), type.getName());
			}
		}
	}

	@Test void bossTexturesAreMergedWithoutReplacingExistingAtlasSources() {
		JsonObject original = JsonParser.parseString("""
			{"sources":[{"type":"minecraft:paletted_permutations","textures":["minecraft:trims/items/helmet_trim"]},
			{"type":"minecraft:single","resource":"twilightforest:entity/hydra4"}]}
			""").getAsJsonObject();
		JsonObject merged = TFResourcePack.appendAtlasTextures(original, List.of("twilightforest:entity/hydra4", "twilightforest:entity/nagahead"));
		assertEquals(2, original.getAsJsonArray("sources").size());
		assertEquals(3, merged.getAsJsonArray("sources").size());
		assertEquals(original.getAsJsonArray("sources").get(0), merged.getAsJsonArray("sources").get(0));
		assertEquals("twilightforest:entity/nagahead", merged.getAsJsonArray("sources").get(2).getAsJsonObject().get("resource").getAsString());
	}

	private static void assertFinite(float[] values) {for (float value : values) assertTrue(Float.isFinite(value));}
	private static String path(String kind, String id, String suffix) {return "assets/" + id.replace(":", "/" + kind + "/") + suffix;}
	private static JsonObject resource(String kind, String id) {
		JsonObject object = TFResourcePack.read(path(kind, id, ".json"));
		assertNotNull(object, kind + ":" + id);
		return object;
	}
}
