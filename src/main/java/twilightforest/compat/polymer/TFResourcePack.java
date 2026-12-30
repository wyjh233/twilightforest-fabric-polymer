package twilightforest.compat.polymer;

import com.google.gson.*;
import eu.pb4.polymer.common.api.PolymerCommonUtils;
import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import eu.pb4.polymer.resourcepack.api.ResourcePackBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import twilightforest.TFCommon;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** 将 Java 模型加载器的扩展定义转换成原版资源包格式。 */
public final class TFResourcePack {
	private static final Map<String, JsonObject> GENERATED = new LinkedHashMap<>();
	private static final Set<String> EXTRA_ITEM_TEXTURES = new LinkedHashSet<>();
	private TFResourcePack() {}

	/**
	 * 为虚拟展示项生成一个只指向原始模型的原版物品定义。
	 *
	 * <p>展示实体只能发送原版已经认识的物品；把任意原版/模组模型包装成
	 * {@code minecraft:model} 物品定义，就能让原版客户端在不注册新物品的情况下
	 * 渲染同一份几何。资源包只在启动时生成一次，因此调用方必须在资源包创建前
	 * 注册所有需要展示的模型。</p>
	 */
	public static synchronized String displayItem(String model) {
		String key = "polymer/display/" + UUID.nameUUIDFromBytes(model.getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
		String path = "assets/twilightforest/items/" + key + ".json";
		if (!GENERATED.containsKey(path)) {
			JsonObject root = new JsonObject();
			JsonObject node = new JsonObject();
			node.addProperty("type", "minecraft:model");
			node.addProperty("model", model);
			root.add("model", node);
			GENERATED.put(path, root);
		}
		return "twilightforest:" + key;
	}

	/**
	 * 生成一个无挤压平面的双面发光精灵物品模型（用于罐内萤火虫等公告牌虚拟展示），
	 * 并自动把对应贴图注册进 {@code items} 图集。
	 */
	public static synchronized String glowingSpriteItem(String texture, int tintColor) {
		String key = "polymer/display/sprite_" + UUID.nameUUIDFromBytes((texture + "#" + tintColor).getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
		String itemPath = "assets/twilightforest/items/" + key + ".json";
		if (!GENERATED.containsKey(itemPath)) {
			JsonObject model = new JsonObject();
			JsonObject textures = new JsonObject();
			textures.addProperty("all", texture);
			model.add("textures", textures);
			JsonArray elements = new JsonArray();
			JsonObject quad = new JsonObject();
			quad.add("from", JsonParser.parseString("[0,0,8]"));
			quad.add("to", JsonParser.parseString("[16,16,8]"));
			quad.addProperty("shade", false);
			JsonObject faces = new JsonObject();
			for (String dir : List.of("north", "south")) {
				JsonObject face = new JsonObject();
				face.add("uv", JsonParser.parseString("[0,0,16,16]"));
				face.addProperty("texture", "#all");
				face.addProperty("tintindex", 0);
				faces.add(dir, face);
			}
			quad.add("faces", faces);
			elements.add(quad);
			model.add("elements", elements);
			GENERATED.put("assets/twilightforest/models/" + key + ".json", model);

			JsonObject root = new JsonObject();
			JsonObject node = new JsonObject();
			node.addProperty("type", "minecraft:model");
			node.addProperty("model", "twilightforest:" + key);
			JsonArray tints = new JsonArray();
			JsonObject tint = new JsonObject();
			tint.addProperty("type", "minecraft:constant");
			tint.addProperty("value", tintColor);
			tints.add(tint);
			node.add("tints", tints);
			root.add("model", node);
			GENERATED.put(itemPath, root);
			EXTRA_ITEM_TEXTURES.add(texture);
		}
		return "twilightforest:" + key;
	}

	static JsonObject generatedJson(String path) {
		return GENERATED.get(path);
	}

	static String blockItem(List<List<TFBlockModelParser.ModelRef>> groups) {
		String key = "polymer/block/" + UUID.nameUUIDFromBytes(groups.toString().getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
		String item = "assets/twilightforest/items/" + key + ".json";
		if (GENERATED.containsKey(item)) return "twilightforest:" + key;
		JsonArray layers = new JsonArray();
		for (int index = 0; index < groups.size(); index++) {
			var group = groups.get(index);
			JsonArray choices = new JsonArray(); int weight = 0;
			for (var ref : group) {
				String child = key + "/" + index + "_" + choices.size();
				JsonObject geometry = new JsonObject(); geometry.addProperty("parent", ref.model());
				var angles = new org.joml.Quaternionf().rotateY((float) Math.toRadians(-ref.y())).rotateX((float) Math.toRadians(-ref.x()))
					.getEulerAnglesXYZ(new org.joml.Vector3f());
				JsonObject transform = new JsonObject(); JsonArray rotation = new JsonArray();
				rotation.add(Math.toDegrees(angles.x)); rotation.add(Math.toDegrees(angles.y)); rotation.add(Math.toDegrees(angles.z));
				transform.add("rotation", rotation);
				transform.add("translation", JsonParser.parseString("[0,0,0]")); transform.add("scale", JsonParser.parseString("[1,1,1]"));
				JsonObject display = new JsonObject(); display.add("fixed", transform); geometry.add("display", display);
				GENERATED.put("assets/twilightforest/models/" + child + ".json", geometry);
				JsonObject node = new JsonObject(); node.addProperty("type", "minecraft:model"); node.addProperty("model", "twilightforest:" + child);
				JsonArray tints = new JsonArray();
				for (int tint = 0; tint < 4; tint++) {
					JsonObject color = new JsonObject(); color.addProperty("type", "minecraft:custom_model_data"); color.addProperty("index", tint); color.addProperty("default", -1); tints.add(color);
				}
				node.add("tints", tints);
				JsonObject entry = new JsonObject(); entry.addProperty("threshold", weight); entry.add("model", node); choices.add(entry);
				weight += ref.weight();
			}
			if (choices.size() == 1) layers.add(choices.get(0).getAsJsonObject().get("model"));
			else {
				JsonObject select = new JsonObject(); select.addProperty("type", "minecraft:range_dispatch"); select.addProperty("property", "minecraft:custom_model_data");
				select.addProperty("index", index); select.add("entries", choices); select.add("fallback", choices.get(0).getAsJsonObject().get("model")); layers.add(select);
			}
		}
		JsonObject composite = new JsonObject(); composite.addProperty("type", "minecraft:composite"); composite.add("models", layers);
		JsonObject root = new JsonObject(); root.add("model", composite); GENERATED.put(item, root);
		return "twilightforest:" + key;
	}

	public static void register() {
		PolymerResourcePackUtils.RESOURCE_PACK_AFTER_INITIAL_CREATION_EVENT.register(builder -> {
			List<String> itemTextures = new ArrayList<>();
			for (JsonElement texture : read("assets/twilightforest/polymer_entities/textures.json").getAsJsonArray("textures")) itemTextures.add(texture.getAsString());
			itemTextures.addAll(EXTRA_ITEM_TEXTURES);
			for (String atlas : List.of("items")) {
				String path = "assets/minecraft/atlases/" + atlas + ".json";
				String existing = builder.getStringData(path);
				JsonObject definition = existing == null ? new JsonObject() : JsonParser.parseString(existing).getAsJsonObject();
				builder.addStringData(path, appendAtlasTextures(definition, itemTextures).toString());
			}
			// 原版没有这些方块注册项，模型由 Polymer 的原版状态文件引用。
			builder.addResourceConverter((path, resource) -> path.startsWith("assets/twilightforest/blockstates/") ? null : resource);
			List<String> paths = new ArrayList<>();
			builder.forEachResource((path, resource) -> {
				if (path.startsWith("assets/twilightforest/") && path.endsWith(".json")) paths.add(path);
			});
			for (String path : paths) {
				if (path.equals("assets/twilightforest/equipment/arctic.json")) {
					JsonObject root = JsonParser.parseString(builder.getStringData(path)).getAsJsonObject();
					JsonObject layers = root.getAsJsonObject("layers");
					if (layers != null && layers.has("humanoid") && !layers.has("humanoid_baby")) {
						layers.add("humanoid_baby", layers.get("humanoid").deepCopy());
					}
					builder.addStringData(path, root.toString());
				} else if (path.equals("assets/twilightforest/equipment/travellers_gear.json")) {
					// 旅行者护腿贴图是 128x32 专用翼带 UV，直接套到原版护腿模型会错位，改由服务端 3D 虚拟附件渲染。
					JsonObject root = JsonParser.parseString(builder.getStringData(path)).getAsJsonObject();
					JsonObject layers = root.getAsJsonObject("layers");
					if (layers != null) layers.add("humanoid_leggings", new JsonArray());
					builder.addStringData(path, root.toString());
				} else if (path.contains("/items/")) {
					JsonObject root = JsonParser.parseString(builder.getStringData(path)).getAsJsonObject();
					root.add("model", vanillaItem(root.getAsJsonObject("model")));
					builder.addStringData(path, root.toString());
				} else if (path.contains("/models/")) {
					JsonObject root = JsonParser.parseString(builder.getStringData(path)).getAsJsonObject();
					if (root.has("loader")) {
						String converted = path.replace("assets/twilightforest/models/", "assets/twilightforest/polymer_converted/");
						root = Objects.requireNonNull(read(converted), "原始几何加载器尚未转换：" + path);
					}
					if (root.has("parent") && root.get("parent").getAsString().contains("builtin/entity")) {
						String id = path.substring(path.lastIndexOf('/') + 1, path.length() - 5);
						root = icon(id, builder);
					}
					sanitizeLegacyModelTextures(path, root);
					sanitizeNeoForgeLightData(root);
					builder.addStringData(path, root.toString());
				}
			}
			GENERATED.forEach((path, model) -> builder.addStringData(path, model.toString()));
			builder.addPreFinishTask(TFResourcePack::completeVanillaBlockstates);
		});
	}

	/**
	 * Polymer 0.18.8 的 {@code BlockResourceCreator} 在仅存在 {@code variants}、无 {@code multipart} 的原版方块状态文件上
	 * 不会回填未被占用的原版状态，会导致原版方块退化为紫黑缺失模型；在资源包封包前补全这些原版默认状态。
	 */
	private static void completeVanillaBlockstates(ResourcePackBuilder builder) {
		Path vanillaRoot = PolymerCommonUtils.getClientJarRoot();
		if (vanillaRoot == null) return;
		List<String> vanillaBlockstates = new ArrayList<>();
		builder.forEachResource((path, resource) -> {
			if (path.startsWith("assets/minecraft/blockstates/") && path.endsWith(".json")) {
				vanillaBlockstates.add(path);
			}
		});
		for (String path : vanillaBlockstates) {
			String name = path.substring("assets/minecraft/blockstates/".length(), path.length() - ".json".length());
			Block block = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name));
			if (block == Blocks.AIR) continue;
			String currentData = builder.getStringData(path);
			if (currentData == null) continue;
			JsonObject generated = JsonParser.parseString(currentData).getAsJsonObject();
			if (generated.has("multipart")) continue;
			Path vanillaPath = vanillaRoot.resolve(path);
			if (!Files.exists(vanillaPath)) continue;
			try {
				JsonObject vanilla = JsonParser.parseString(Files.readString(vanillaPath, StandardCharsets.UTF_8)).getAsJsonObject();
				JsonObject merged = mergeMissingVanillaBlockstate(block, generated, vanilla);
				if (merged != null) {
					builder.addStringData(path, merged.toString());
				}
			} catch (IOException e) {
				TFCommon.LOGGER.warn("补全原版方块状态失败：{}", path, e);
			}
		}
	}

	static JsonObject mergeMissingVanillaBlockstate(Block block, JsonObject generated, JsonObject vanilla) {
		JsonObject result = generated.deepCopy();
		JsonObject variants = result.has("variants") ? result.getAsJsonObject("variants") : new JsonObject();
		List<BlockState> allStates = block.getStateDefinition().getPossibleStates();
		Set<BlockState> covered = Collections.newSetFromMap(new IdentityHashMap<>());
		for (String key : variants.keySet()) {
			for (BlockState state : allStates) {
				if (matchesVariantKey(state, key)) {
					covered.add(state);
				}
			}
		}
		if (covered.size() >= allStates.size()) return null;

		if (vanilla.has("variants")) {
			JsonObject vanillaVariants = vanilla.getAsJsonObject("variants");
			for (BlockState state : allStates) {
				if (covered.contains(state)) continue;
				for (var entry : vanillaVariants.entrySet()) {
					if (matchesVariantKey(state, entry.getKey())) {
						variants.add(canonicalStateName(state), entry.getValue().deepCopy());
						covered.add(state);
						break;
					}
				}
			}
			result.add("variants", variants);
		}
		if (covered.size() < allStates.size() && vanilla.has("multipart")) {
			// MC 26.3 BlockStateModelDispatcher 先加载 variants，再以 putIfAbsent 应用 multipart，因此原版 multipart 仅覆盖剩余未占用状态。
			result.add("multipart", vanilla.getAsJsonArray("multipart").deepCopy());
		}
		return result;
	}

	private static boolean matchesVariantKey(BlockState state, String variantKey) {
		if (variantKey.isEmpty()) return true;
		var definition = state.getBlock().getStateDefinition();
		for (String pair : variantKey.split(",")) {
			String[] parts = pair.split("=", 2);
			if (parts.length != 2) return false;
			Property<?> prop = definition.getProperty(parts[0]);
			if (prop == null) return false;
			if (!propertyName(state, prop).equals(parts[1])) return false;
		}
		return true;
	}

	static String canonicalStateName(BlockState state) {
		List<Property<?>> props = new ArrayList<>(state.getProperties());
		props.sort(Comparator.comparing(Property::getName));
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < props.size(); i++) {
			if (i > 0) sb.append(',');
			Property<?> prop = props.get(i);
			sb.append(prop.getName()).append('=').append(propertyName(state, prop));
		}
		return sb.toString();
	}

	private static <T extends Comparable<T>> String propertyName(BlockState state, Property<T> prop) {
		return prop.getName(state.getValue(prop));
	}

	/**
	 * 将上游非 composite 模型元素上残留的 NeoForge {@code neoforge_data} 光照字段（如恶魂陷阱激活态
	 * {@code three_layer_device_active.json}）转为原版 {@code light_emission}，让原版客户端正常显示自发光。
	 */
	static void sanitizeNeoForgeLightData(JsonObject model) {
		if (!model.has("elements") || !model.get("elements").isJsonArray()) return;
		for (JsonElement elem : model.getAsJsonArray("elements")) {
			if (!elem.isJsonObject()) continue;
			JsonObject cube = elem.getAsJsonObject();
			int emission = cube.has("light_emission") && cube.get("light_emission").isJsonPrimitive()
				? cube.get("light_emission").getAsInt() : 0;
			emission = Math.max(emission, extractNeoForgeLight(cube));
			if (cube.has("faces") && cube.get("faces").isJsonObject()) {
				for (var face : cube.getAsJsonObject("faces").entrySet()) {
					if (face.getValue().isJsonObject()) {
						emission = Math.max(emission, extractNeoForgeLight(face.getValue().getAsJsonObject()));
					}
				}
			}
			if (emission > 0) cube.addProperty("light_emission", Math.min(15, emission));
		}
	}

	private static int extractNeoForgeLight(JsonObject target) {
		if (!target.has("neoforge_data") || !target.get("neoforge_data").isJsonObject()) return 0;
		JsonObject data = target.getAsJsonObject("neoforge_data");
		int light = 0;
		if (data.has("block_light") && data.get("block_light").isJsonPrimitive()) light = Math.max(light, data.get("block_light").getAsInt());
		if (data.has("sky_light") && data.get("sky_light").isJsonPrimitive()) light = Math.max(light, data.get("sky_light").getAsInt());
		target.remove("neoforge_data");
		return light;
	}

	/** 修正上游暮色森林残留的两个失效纹理引用，避免原版客户端加载资源包时刷缺失贴图告警。 */
	private static void sanitizeLegacyModelTextures(String path, JsonObject root) {
		if (!root.has("textures") || !root.get("textures").isJsonObject()) return;
		JsonObject textures = root.getAsJsonObject("textures");
		if (path.equals("assets/twilightforest/models/block/pillar/pillar_inventory.json")) {
			textures.remove("crown");
		} else if (path.equals("assets/twilightforest/models/block/spiral_bricks/spiral_quarter.json")) {
			for (String key : List.of("border", "particle")) {
				if (textures.has(key) && "block/stonebrick_carved".equals(textures.get(key).getAsString())) {
					textures.addProperty(key, "minecraft:block/chiseled_stone_bricks");
				}
			}
		}
	}

	static JsonObject appendAtlasTextures(JsonObject input, List<String> textures) {
		JsonObject atlas = input.deepCopy();
		JsonArray sources = atlas.has("sources") ? atlas.getAsJsonArray("sources") : new JsonArray();
		atlas.add("sources", sources);
		Set<String> present = new HashSet<>();
		for (JsonElement source : sources) {
			JsonObject entry = source.getAsJsonObject();
			if (entry.has("resource")) present.add(entry.get("resource").getAsString());
		}
		for (String texture : textures) if (present.add(texture)) {
			JsonObject source = new JsonObject(); source.addProperty("type", "minecraft:single"); source.addProperty("resource", texture); sources.add(source);
		}
		return atlas;
	}

	public static JsonObject read(String path) {
		try (InputStream stream = TFResourcePack.class.getResourceAsStream("/" + path)) {
			return stream == null ? null : JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (IOException exception) {
			throw new IllegalStateException("无法读取模型资源：" + path, exception);
		}
	}

	public static String inlineBlock(String id, JsonObject definition, Map<String, String> state) {
		String type = definition.get("fabric:type").getAsString();
		JsonObject model = new JsonObject();
		JsonObject textures = new JsonObject();
		if (type.endsWith("connected_texture_block")) {
			JsonObject srcTextures = definition.getAsJsonObject("textures");
			String overlay = srcTextures.has("overlay_texture") ? srcTextures.get("overlay_texture").getAsString()
				: srcTextures.entrySet().iterator().next().getValue().getAsString();
			String base = srcTextures.has("base_texture") ? srcTextures.get("base_texture").getAsString() : null;
			JsonObject ct = definition.has("connected_texture") ? definition.getAsJsonObject("connected_texture") : null;
			int overlayEmissivity = ct != null && ct.has("emissivity") ? ct.get("emissivity").getAsInt() : 0;
			int overlayTint = ct != null && ct.has("tint_index") ? ct.get("tint_index").getAsInt() : -1;

			// 四色城堡门使用预着色的发光符文覆层，免实体即可在原版区块呈现准确颜色与自发光。
			String doorColor = id.endsWith("_castle_door") ? id.substring(0, id.length() - "_castle_door".length()) : null;
			if (doorColor != null && Set.of("pink", "blue", "yellow", "violet").contains(doorColor)) {
				overlay = "twilightforest:block/polymer_tinted/" + doorColor + "_castle_door_rune";
				overlayTint = -1;
			}

			JsonArray from = new JsonArray(), to = new JsonArray();
			if (definition.has("element")) {
				JsonObject elem = definition.getAsJsonObject("element");
				from = elem.getAsJsonArray("from").deepCopy();
				to = elem.getAsJsonArray("to").deepCopy();
			} else {
				from.add(0); from.add(0); from.add(0);
				to.add(16); to.add(16); to.add(16);
			}
			boolean fullCube = from.get(0).getAsFloat() == 0 && from.get(1).getAsFloat() == 0 && from.get(2).getAsFloat() == 0
				&& to.get(0).getAsFloat() == 16 && to.get(1).getAsFloat() == 16 && to.get(2).getAsFloat() == 16;

			model.addProperty("parent", "minecraft:block/block");
			JsonArray elements = new JsonArray();
			if (base != null) {
				textures.addProperty("base", base);
				textures.addProperty("particle", "#base");
				elements.add(buildCuboidElement(from, to, "#base", -1, 0, fullCube));
			}
			textures.addProperty("overlay", overlay);
			if (!textures.has("particle")) textures.addProperty("particle", "#overlay");
			elements.add(buildCuboidElement(from, to, "#overlay", overlayTint, overlayEmissivity, fullCube));
			model.add("elements", elements);
			if (definition.has("ambient_occlusion")) model.add("ambientocclusion", definition.get("ambient_occlusion"));
		} else if (type.equals("twilightforest:force_field")) {
			String texture = definition.get("texture").getAsString();
			JsonArray elements = new JsonArray();
			for (JsonElement entry : definition.getAsJsonArray("elements")) {
				JsonObject element = entry.getAsJsonObject().deepCopy();
				JsonObject condition = element.getAsJsonObject("condition");
				if (condition != null) {
					boolean connected = Boolean.parseBoolean(state.get(condition.get("direction").getAsString()));
					boolean expected = !condition.has("if") || condition.get("if").getAsBoolean();
					if (connected != expected) continue;
					element.remove("condition");
				}
				for (var face : element.getAsJsonObject("faces").entrySet()) {
					JsonObject f = face.getValue().getAsJsonObject();
					f.addProperty("texture", "#all");
					if (!f.has("tintindex")) f.addProperty("tintindex", 0);
				}
				elements.add(element);
			}
			model.add("elements", elements);
			model.addProperty("ambientocclusion", false);
			textures.addProperty("all", texture);
			textures.addProperty("particle", "#all");
		} else if (type.equals("twilightforest:plant_patch")) {
			model.addProperty("parent", "minecraft:block/carpet");
			textures.addProperty("wool", definition.get("texture").getAsString());
		} else {
			throw new IllegalArgumentException("未支持的内联方块模型：" + type);
		}
		model.add("textures", textures);
		String location = "polymer/block/" + id + "_" + UUID.nameUUIDFromBytes(model.toString().getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
		GENERATED.put("assets/twilightforest/models/" + location + ".json", model);
		return "twilightforest:" + location;
	}

	private static JsonObject buildCuboidElement(JsonArray from, JsonArray to, String texRef, int tintIndex, int emission, boolean cull) {
		JsonObject elem = new JsonObject();
		elem.add("from", from.deepCopy());
		elem.add("to", to.deepCopy());
		if (emission > 0) elem.addProperty("light_emission", emission);
		JsonObject faces = new JsonObject();
		for (String dir : List.of("down", "up", "north", "south", "west", "east")) {
			JsonObject f = new JsonObject();
			f.addProperty("texture", texRef);
			if (cull) f.addProperty("cullface", dir);
			if (tintIndex >= 0) f.addProperty("tintindex", tintIndex);
			faces.add(dir, f);
		}
		elem.add("faces", faces);
		return elem;
	}

	public static JsonObject vanillaItem(JsonObject input) {
		JsonObject node = input.deepCopy();
		String type = node.has("type") ? node.get("type").getAsString() : "minecraft:model";
		if (type.equals("twilightforest:travellers_gear")) {
			return convertTravellersGearItem(node);
		}
		if (type.equals("twilightforest:trollsteinn")) {
			JsonObject condition = new JsonObject();
			condition.addProperty("type", "minecraft:condition");
			condition.addProperty("property", "minecraft:custom_model_data");
			condition.addProperty("index", TFItemOverlay.FLAG_TROLLSTEINN_LIGHT);
			condition.add("on_true", vanillaItem(node.getAsJsonObject("on_true")));
			condition.add("on_false", vanillaItem(node.getAsJsonObject("on_false")));
			return condition;
		}
		if (type.startsWith("twilightforest:")) {
			for (String key : List.of("base_model", "on_false", "fallback")) {
				if (node.has(key) && node.get(key).isJsonObject()) return vanillaItem(node.getAsJsonObject(key));
			}
			throw new IllegalArgumentException("未支持的自定义物品模型：" + type);
		}
		if (type.equals("minecraft:special") && node.getAsJsonObject("model").get("type").getAsString().startsWith("twilightforest:")) {
			JsonObject manifest = Objects.requireNonNull(read("assets/twilightforest/polymer_entities/special.json"));
			String key = TFSpecialModelKey.of(node);
			if (manifest.getAsJsonObject("items").has(key)) return manifest.getAsJsonObject("items").getAsJsonObject(key).deepCopy();
			JsonObject flat = new JsonObject();
			flat.addProperty("type", "minecraft:model");
			flat.add("model", node.get("base"));
			return flat;
		}
		if (node.has("property") && node.get("property").getAsString().equals("minecraft:has_component")
			&& node.has("component") && node.get("component").getAsString().startsWith("twilightforest:")) {
			int index = switch (node.get("component").getAsString()) {
				case "twilightforest:thrown_projectile" -> TFItemOverlay.FLAG_THROWN_PROJECTILE;
				case "twilightforest:has_travellers_gloves" -> TFItemOverlay.FLAG_HAS_TRAVELLERS_GLOVES;
				case "twilightforest:flask_contents" -> TFItemOverlay.FLAG_FLASK_CONTENTS;
				default -> throw new IllegalArgumentException("物品组件显示条件尚未转换：" + node.get("component"));
			};
			node.remove("component"); node.remove("ignore_default");
			node.addProperty("property", "minecraft:custom_model_data"); node.addProperty("index", index);
		}
		if (node.has("property") && node.get("property").getAsString().startsWith("twilightforest:")) {
			String prop = node.get("property").getAsString();
			switch (prop) {
				case "twilightforest:potion_flask_dosage" -> {
					node.addProperty("property", "minecraft:custom_model_data");
					node.addProperty("index", TFItemOverlay.FLOAT_POTION_FLASK_DOSAGE);
					node.remove("normalize");
				}
				case "twilightforest:potion_flask_damage" -> {
					node.addProperty("property", "minecraft:custom_model_data");
					node.addProperty("index", TFItemOverlay.FLOAT_POTION_FLASK_DAMAGE);
					node.remove("normalize");
				}
				case "twilightforest:moon_dial_phase" -> {
					node.addProperty("property", "minecraft:custom_model_data");
					node.addProperty("index", TFItemOverlay.FLOAT_MOON_DIAL_PHASE);
					node.remove("phases");
				}
				case "twilightforest:experiment_115_variant" -> {
					node.addProperty("property", "minecraft:custom_model_data");
					node.addProperty("index", TFItemOverlay.STRING_PRIMARY);
				}
				case "twilightforest:moonworm_queen_pulse" -> {
					node.addProperty("property", "minecraft:custom_model_data");
					node.addProperty("index", TFItemOverlay.FLAG_MOONWORM_PULSE);
				}
				case "twilightforest:ore_meter_flash" -> {
					node.addProperty("property", "minecraft:custom_model_data");
					node.addProperty("index", TFItemOverlay.FLAG_ORE_METER_FLASH);
				}
				default -> {
					if (node.has("on_false")) return vanillaItem(node.getAsJsonObject("on_false"));
					if (node.has("fallback")) return vanillaItem(node.getAsJsonObject("fallback"));
					String key = node.has("entries") ? "entries" : "cases";
					return vanillaItem(node.getAsJsonArray(key).get(0).getAsJsonObject().getAsJsonObject("model"));
				}
			}
		}
		if (node.has("property") && node.get("property").getAsString().equals("minecraft:display_context") && node.has("cases")) {
			JsonArray cases = new JsonArray();
			for (var entry : node.getAsJsonArray("cases")) {
				JsonObject option = entry.getAsJsonObject();
				if (option.get("when").isJsonPrimitive() && option.get("when").getAsString().startsWith("twilightforest:")) continue;
				cases.add(option);
			}
			node.add("cases", cases);
		}
		if (node.has("tints")) {
			for (JsonElement element : node.getAsJsonArray("tints")) {
				JsonObject tint = element.getAsJsonObject();
				String tintType = tint.get("type").getAsString();
				if (tintType.equals("twilightforest:potion_flask")) {
					int color = tint.has("default") ? tint.get("default").getAsInt() : -13083194;
					tint.entrySet().clear();
					tint.addProperty("type", "minecraft:custom_model_data");
					tint.addProperty("index", TFItemOverlay.COLOR_POTION_FLASK);
					tint.addProperty("default", color);
				} else if (tintType.startsWith("twilightforest:")) {
					int color = tint.has("default") ? tint.get("default").getAsInt() : -1;
					tint.entrySet().clear(); tint.addProperty("type", "minecraft:constant"); tint.addProperty("value", color);
				}
			}
		}
		for (String key : List.of("on_true", "on_false", "fallback", "model")) {
			if (node.has(key) && node.get(key).isJsonObject() && node.getAsJsonObject(key).has("type")) node.add(key, vanillaItem(node.getAsJsonObject(key)));
		}
		for (String key : List.of("entries", "cases")) {
			if (node.has(key)) for (JsonElement entry : node.getAsJsonArray(key)) {
				JsonObject object = entry.getAsJsonObject(); object.add("model", vanillaItem(object.getAsJsonObject("model")));
			}
		}
		if (node.has("models")) {
			JsonArray models = new JsonArray();
			for (JsonElement model : node.getAsJsonArray("models")) models.add(vanillaItem(model.getAsJsonObject()));
			node.add("models", models);
		}
		return node;
	}

	private static JsonObject convertTravellersGearItem(JsonObject node) {
		JsonObject base = vanillaItem(node.getAsJsonObject("base_model"));
		String dir = node.has("modifier_directory") ? node.get("modifier_directory").getAsString() : null;
		JsonObject manifest = dir == null ? null : read("assets/twilightforest/polymer_entities/travellers_modifiers.json");
		if (manifest == null || !manifest.has(dir)) return base;
		String subPath = dir.startsWith("twilightforest:travellers_modifiers/")
			? dir.substring("twilightforest:travellers_modifiers/".length()) : dir;
		JsonArray layers = new JsonArray();
		layers.add(base);
		for (JsonElement element : manifest.getAsJsonArray(dir)) {
			String modName = element.getAsString();
			int flagIndex = TFItemOverlay.travellersModifierFlagIndex(modName);
			if (flagIndex < 0) continue;
			JsonObject overlay = new JsonObject();
			overlay.addProperty("type", "minecraft:model");
			overlay.addProperty("model", "twilightforest:polymer/travellers_modifier/" + subPath + "/" + modName);
			JsonObject empty = new JsonObject();
			empty.addProperty("type", "minecraft:empty");
			JsonObject cond = new JsonObject();
			cond.addProperty("type", "minecraft:condition");
			cond.addProperty("property", "minecraft:custom_model_data");
			cond.addProperty("index", flagIndex);
			cond.add("on_true", overlay);
			cond.add("on_false", empty);
			layers.add(cond);
		}
		JsonObject composite = new JsonObject();
		composite.addProperty("type", "minecraft:composite");
		composite.add("models", layers);
		return composite;
	}

	private static JsonObject icon(String id, ResourcePackBuilder builder) {
		String texture = null;
		for (String folder : List.of("item", "block", "entity")) {
			String candidate = "twilightforest:" + folder + "/" + id;
			if (builder.getDataOrSource("assets/twilightforest/textures/" + folder + "/" + id + ".png") != null) { texture = candidate; break; }
		}
		if (texture == null) {
			TFCommon.LOGGER.debug("特殊模型 {} 使用原版图标表现", id);
			texture = "minecraft:item/name_tag";
		}
		JsonObject model = new JsonObject(); model.addProperty("parent", "minecraft:item/generated");
		JsonObject textures = new JsonObject(); textures.addProperty("layer0", texture); model.add("textures", textures);
		return model;
	}
}
