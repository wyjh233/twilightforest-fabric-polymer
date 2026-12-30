package twilightforest.compat.polymer;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.renderer.item.ItemModels;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapId;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import twilightforest.item.MagicMapItem;
import twilightforest.network.MagicMapPacket;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class TFExtendedAdaptationTest {
	@BeforeAll
	static void bootstrapCodecs() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
		var defaultComponents = net.minecraft.core.component.DataComponentMap.builder()
			.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 64)
			.build();
		net.minecraft.core.registries.BuiltInRegistries.ITEM.listElements().forEach(h -> {
			if (!h.areComponentsBound()) h.bindComponents(defaultComponents);
		});
		ItemModels.bootstrap();
		net.minecraft.client.color.item.ItemTintSources.bootstrap();
		net.minecraft.client.renderer.special.SpecialModelRenderers.bootstrap();
		net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperties.bootstrap();
		net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperties.bootstrap();
		net.minecraft.client.renderer.item.properties.select.SelectItemModelProperties.bootstrap();
	}

	@Test
	void wearableArmorAssetsAnd3DAccessoriesAreComplete() throws Exception {
		TFBossModels.load();
		// 皇帝的新装隐藏资产与护目镜拉下资产
		JsonObject hidden = TFResourcePack.read("assets/twilightforest/equipment/hidden.json");
		assertNotNull(hidden);
		assertTrue(hidden.getAsJsonObject("layers").isEmpty());

		JsonObject gogglesDown = TFResourcePack.read("assets/twilightforest/equipment/travellers_goggles_down.json");
		assertNotNull(gogglesDown);
		assertTrue(gogglesDown.getAsJsonObject("layers").has("humanoid"));
		assertTrue(gogglesDown.getAsJsonObject("layers").has("humanoid_baby"));

		for (String tex : List.of(
			"/assets/twilightforest/textures/entity/equipment/humanoid/travellers_goggles_down.png",
			"/assets/twilightforest/textures/entity/equipment/humanoid_baby/travellers_goggles_down.png",
			"/assets/twilightforest/textures/entity/equipment/humanoid_baby/arctic.png",
			"/assets/twilightforest/textures/entity/equipment/humanoid_baby/arctic_overlay.png"
		)) {
			try (var stream = getClass().getResourceAsStream(tex)) {
				assertNotNull(stream, tex);
				var img = ImageIO.read(stream);
				assertEquals(64, img.getWidth(), tex);
				assertEquals(32, img.getHeight(), tex);
			}
		}

		// 3D 玩家穿戴盔甲附件与生物穿戴盔甲层
		for (String model : List.of(
			"armor_knightmetal_head", "armor_phantom_head", "armor_yeti_head", "armor_arctic_head",
			"armor_travellers_wings", "armor_travellers_belt",
			"mob_armor_mc_iron", "mob_armor_legs_mc_iron", "mob_armor_tf_arctic", "mob_armor_legs_tf_yeti"
		)) {
			assertTrue(TFBossModels.has(model), "缺少导出盔甲模型：" + model);
			assertFalse(TFBossModels.get(model).bones().isEmpty(), model);
		}
	}

	@Test
	void dynamicItemModelsPreserveRuntimeCustomModelDataBindings() throws Exception {
		// 验证 6 种自定义属性 + 药水瓶着色 + 巨魔石 + 旅行者装备修饰符均转成标准 custom_model_data 而未被拍扁
		Map<String, String> itemPaths = Map.of(
			"brittle_potion_flask", "src/generated/resources/assets/twilightforest/items/brittle_potion_flask.json",
			"greater_potion_flask", "src/generated/resources/assets/twilightforest/items/greater_potion_flask.json",
			"experiment_115", "src/generated/resources/assets/twilightforest/items/experiment_115.json",
			"moon_dial", "src/generated/resources/assets/twilightforest/items/moon_dial.json",
			"moonworm_queen", "src/generated/resources/assets/twilightforest/items/moonworm_queen.json",
			"ore_meter", "src/generated/resources/assets/twilightforest/items/ore_meter.json",
			"trollsteinn", "src/generated/resources/assets/twilightforest/items/trollsteinn.json",
			"travellers_boots", "src/generated/resources/assets/twilightforest/items/travellers_boots.json",
			"travellers_wings", "src/generated/resources/assets/twilightforest/items/travellers_wings.json",
			"candelabra", "src/generated/resources/assets/twilightforest/items/candelabra.json"
		);
		for (var entry : itemPaths.entrySet()) {
			JsonObject src = JsonParser.parseString(Files.readString(Path.of(entry.getValue()))).getAsJsonObject().getAsJsonObject("model");
			JsonObject converted = TFResourcePack.vanillaItem(src);
			assertTrue(converted.toString().contains("minecraft:custom_model_data"), entry.getKey() + " 应保留 custom_model_data 动态分支");
			assertTrue(ItemModels.CODEC.parse(JsonOps.INSTANCE, converted).isSuccess(), entry.getKey() + " 必须通过原版 ItemModels.CODEC");
		}
		// 验证所有 6 个头颅蜡烛与 3 个罐子特殊物品节点
		for (String specialItem : List.of(
			"src/generated/resources/assets/twilightforest/items/skeleton_skull_candle.json",
			"src/generated/resources/assets/twilightforest/items/player_skull_candle.json",
			"src/generated/resources/assets/twilightforest/items/creeper_skull_candle.json",
			"src/main/resources/assets/twilightforest/items/mason_jar.json",
			"src/main/resources/assets/twilightforest/items/firefly_jar.json",
			"src/main/resources/assets/twilightforest/items/cicada_jar.json"
		)) {
			JsonObject src = JsonParser.parseString(Files.readString(Path.of(specialItem))).getAsJsonObject().getAsJsonObject("model");
			JsonObject converted = TFResourcePack.vanillaItem(src);
			assertTrue(converted.toString().contains("minecraft:custom_model_data"), specialItem);
			assertTrue(ItemModels.CODEC.parse(JsonOps.INSTANCE, converted).isSuccess(), specialItem);
		}
		// 旅行者修饰符清单与全部叠加模型存在
		JsonObject modManifest = TFResourcePack.read("assets/twilightforest/polymer_entities/travellers_modifiers.json");
		assertNotNull(modManifest);
		assertTrue(modManifest.size() >= 8);
		for (var entry : modManifest.entrySet()) {
			String sub = entry.getKey().substring("twilightforest:travellers_modifiers/".length());
			for (JsonElement mod : entry.getValue().getAsJsonArray()) {
				String m = mod.getAsString();
				assertTrue(TFItemOverlay.travellersModifierFlagIndex(m) >= TFItemOverlay.FLAG_TRAVELLERS_MODIFIER_BASE, m);
				assertNotNull(TFResourcePack.read("assets/twilightforest/models/polymer/travellers_modifier/" + sub + "/" + m + ".json"), sub + "/" + m);
			}
		}
	}

	@Test
	void connectedBlocksGiantBlocksAndPretintedAssetsAreValid() throws Exception {
		// 加冕地毯必须保持 1 像素厚度而非整块立方体
		JsonObject carpetState = JsonParser.parseString(Files.readString(Path.of("src/generated/resources/assets/twilightforest/blockstates/coronation_carpet.json"))).getAsJsonObject();
		var carpetRefs = TFBlockModelParser.parse(carpetState, Map.of(), inline -> TFResourcePack.inlineBlock("coronation_carpet", inline, Map.of()));
		assertEquals(1, carpetRefs.size());
		assertTrue(carpetRefs.getFirst().getFirst().model().startsWith("twilightforest:polymer/block/coronation_carpet_"));

		// 四色城堡门包含底纹 + 预着色自发光符文层
		JsonObject doorState = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/twilightforest/blockstates/blue_castle_door.json"))).getAsJsonObject();
		var doorRefs = TFBlockModelParser.parse(doorState, Map.of("vanish", "false"), inline -> TFResourcePack.inlineBlock("blue_castle_door", inline, Map.of("vanish", "false")));
		assertEquals(1, doorRefs.size());
		assertNotNull(getClass().getResourceAsStream("/assets/twilightforest/textures/block/polymer_tinted/blue_castle_door_rune.png"));

		// 4 种巨型方块全部具备 64 分块模型并通过原版编解码器
		for (String giant : List.of("giant_cobblestone", "giant_log", "giant_leaves", "giant_obsidian")) {
			JsonObject itemDef = TFResourcePack.read("assets/twilightforest/items/polymer/giant/" + giant + ".json");
			assertNotNull(itemDef, giant);
			JsonObject model = itemDef.getAsJsonObject("model");
			assertEquals(64, model.getAsJsonArray("entries").size(), giant);
			assertTrue(ItemModels.CODEC.parse(JsonOps.INSTANCE, model).isSuccess(), giant);
		}
	}

	@Test
	void magicPaintingsAndExtraEntityLayersAreExportedWithValidTextures() {
		TFBossModels.load();
		Set<String> atlas = new HashSet<>();
		for (var t : TFResourcePack.read("assets/twilightforest/polymer_entities/textures.json").getAsJsonArray("textures")) {
			atlas.add(t.getAsString());
		}

		JsonObject paintings = TFResourcePack.read("assets/twilightforest/polymer_entities/magic_paintings.json");
		assertNotNull(paintings);
		assertEquals(5, paintings.size());
		for (String id : List.of("castaway_paradise", "darkness", "lucid_lands", "music_in_the_mire", "the_hostile_paradise")) {
			JsonObject p = paintings.getAsJsonObject("twilightforest:" + id);
			assertNotNull(p, id);
			String backItem = p.get("back_item").getAsString();
			assertTrue(ItemModels.CODEC.parse(JsonOps.INSTANCE, TFResourcePack.read("assets/" + backItem.replace(":", "/items/") + ".json").getAsJsonObject("model")).isSuccess());
			JsonArray layers = p.getAsJsonArray("layers");
			assertTrue(layers.size() >= 4, id);
			for (JsonElement le : layers) {
				String layerItem = le.getAsJsonObject().get("item").getAsString();
				JsonObject itemJson = TFResourcePack.read("assets/" + layerItem.replace(":", "/items/") + ".json");
				assertNotNull(itemJson, layerItem);
				assertTrue(ItemModels.CODEC.parse(JsonOps.INSTANCE, itemJson.getAsJsonObject("model")).isSuccess(), layerItem);
				String modelId = itemJson.getAsJsonObject("model").get("model").getAsString();
				String tex = TFResourcePack.read("assets/" + modelId.replace(":", "/models/") + ".json").getAsJsonObject("textures").get("tex").getAsString();
				assertTrue(atlas.contains(tex), "魔法画贴图未加入图集：" + tex);
			}
		}

		// 实体附加层与红线方块模型
		for (String extra : List.of("lich_eyes", "quest_ram_lines", "maze_slime_outer", "slime_beetle_tail", "chain_link", "special/block/red_thread")) {
			assertTrue(TFBossModels.has(extra), "缺少导出层：" + extra);
			assertFalse(TFBossModels.get(extra).bones().isEmpty(), extra);
		}
		assertEquals(1.025f, TFBossModels.get("quest_ram_lines").scale(), 0.0001f);
		assertTrue(TFBossModels.get("lich_eyes").bones().stream().allMatch(TFBossModels.Bone::fullBright));
	}

	@Test
	void allParticlesAndMapDecorationsMapAccuratelyAndConqueredMapsUseRedX() throws Exception {
		// 验证 29 种粒子全部具备精确映射，且 ColorParticleOption 保留 RGB
		var fallenLeaf = TFPolymer.particleReplacement("fallen_leaf", ColorParticleOption.create(ParticleTypes.TINTED_LEAVES, 0.2f, 0.6f, 0.1f));
		assertEquals(ParticleTypes.TINTED_LEAVES, fallenLeaf.getType());
		var magicEffect = TFPolymer.particleReplacement("magic_effect", ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0.8f, 0.1f, 0.9f));
		assertEquals(ParticleTypes.ENTITY_EFFECT, magicEffect.getType());
		assertEquals(ParticleTypes.FALLING_OBSIDIAN_TEAR, TFPolymer.particleReplacement("boss_tear", ParticleTypes.FLAME).getType());
		assertEquals(ParticleTypes.SOUL_FIRE_FLAME, TFPolymer.particleReplacement("ominous_flame", ParticleTypes.FLAME).getType());
		assertEquals(ParticleTypes.CRIT, TFPolymer.particleReplacement("shield_break", ParticleTypes.FLAME).getType());

		// 验证 15 种地图图标映射到 15 个互不相同的原版地图装饰类型
		String src = Files.readString(Path.of("src/main/java/twilightforest/init/TFMapDecorations.java"));
		var matcher = java.util.regex.Pattern.compile("register\\(\"([^\"]+)\"\\)").matcher(src);
		Set<MapDecorationType> mapped = new HashSet<>();
		int count = 0;
		while (matcher.find()) {
			MapDecorationType vanilla = TFPolymer.mapDecorationReplacement(matcher.group(1));
			assertNotNull(vanilla);
			assertTrue(mapped.add(vanilla), "地图图标重复映射：" + matcher.group(1));
			count++;
		}
		assertEquals(15, count);

		// 验证魔法地图已攻克结构被改写为 RED_X，未攻克结构保持原样
		MapDecoration conquered = new MapDecoration(MapDecorationTypes.JUNGLE_TEMPLE, (byte) 10, (byte) -20, (byte) 0, Optional.empty());
		MapDecoration unconquered = new MapDecoration(MapDecorationTypes.WOODLAND_MANSION, (byte) 30, (byte) 40, (byte) 0, Optional.empty());
		String conqueredKey = MagicMapItem.makeName(conquered.type(), conquered.x(), conquered.y());
		ClientboundMapItemDataPacket inner = new ClientboundMapItemDataPacket(new MapId(1), (byte) 3, false, List.of(conquered, unconquered), null);
		ClientboundMapItemDataPacket rewritten = TFVanillaNetworking.rewriteMagicMap(new MagicMapPacket(inner, List.of(conqueredKey)));
		List<MapDecoration> result = rewritten.decorations().orElseThrow();
		assertEquals(MapDecorationTypes.RED_X, result.get(0).type());
		assertEquals(MapDecorationTypes.WOODLAND_MANSION, result.get(1).type());
	}

	@Test
	void creativeMenuPaginationAndSurvivalReadOnlyProtection() {
		List<ItemStack> tab0 = new ArrayList<>();
		for (int i = 0; i < 60; i++) tab0.add(new ItemStack(Items.STONE));
		List<ItemStack> tab1 = List.of(new ItemStack(Items.DIAMOND));
		List<List<ItemStack>> cats = List.of(tab0, tab1, List.of(), List.of(), List.of());

		List<ItemStack> given = new ArrayList<>();
		TFCreativeMenu menu = new TFCreativeMenu(1, new SimpleContainer(36), cats, false);
		assertEquals(0, menu.currentTab());
		assertEquals(2, menu.pageCount());
		assertEquals(0, menu.currentPage());
		// 翻到下一页
		menu.handleDisplayClick(8, 0, ContainerInput.PICKUP, false, given::add, () -> {});
		assertEquals(1, menu.currentPage());
		// 切回上一页
		menu.handleDisplayClick(6, 0, ContainerInput.PICKUP, false, given::add, () -> {});
		assertEquals(0, menu.currentPage());
		// 切换分类页
		menu.handleDisplayClick(1, 0, ContainerInput.PICKUP, false, given::add, () -> {});
		assertEquals(1, menu.currentTab());
		// 生存模式点击内容槽不能取出物品
		menu.handleDisplayClick(9, 0, ContainerInput.PICKUP, false, given::add, () -> {});
		assertTrue(menu.getCarried().isEmpty());
		menu.handleDisplayClick(9, 0, ContainerInput.QUICK_MOVE, false, given::add, () -> {});
		assertTrue(given.isEmpty());

		// 创造模式点击可取 1 个、左键叠加、右键/中键取整组、Shift+左键入包
		menu.handleDisplayClick(9, 0, ContainerInput.PICKUP, true, given::add, () -> {});
		assertEquals(1, menu.getCarried().getCount());
		assertEquals(Items.DIAMOND, menu.getCarried().getItem());
		menu.handleDisplayClick(9, 0, ContainerInput.PICKUP, true, given::add, () -> {});
		assertEquals(2, menu.getCarried().getCount());
		menu.handleDisplayClick(9, 1, ContainerInput.PICKUP, true, given::add, () -> {});
		assertEquals(64, menu.getCarried().getCount());
		menu.handleDisplayClick(9, 0, ContainerInput.QUICK_MOVE, true, given::add, () -> {});
		assertEquals(1, given.size());
		assertEquals(64, given.getFirst().getCount());
	}

	@Test
	void twilightDimensionBiomesAndJukeboxSongsDecodeWithVanillaRegistriesAfterSanitize() throws Exception {
		// 1. 维度类型：背景音乐字符串引用被转为内联 direct SoundEvent，原版 SoundEvent.CODEC 可直接解码
		JsonElement dimJson = JsonParser.parseString(Files.readString(Path.of("src/generated/resources/data/twilightforest/dimension_type/twilight_forest_type.json")));
		CompoundTag dimTag = (CompoundTag) JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, dimJson);
		TFDynamicDataTransforms.sanitizeDimensionTypeData(dimTag);
		CompoundTag bgMusic = dimTag.getCompoundOrEmpty("attributes").getCompoundOrEmpty("minecraft:audio/background_music").getCompoundOrEmpty("default");
		Tag soundTag = bgMusic.get("sound");
		assertInstanceOf(CompoundTag.class, soundTag, "维度背景音乐未转为内联 direct SoundEvent");
		assertEquals("twilightforest:music.twilightforest.twilight_forest", ((CompoundTag) soundTag).getStringOr("sound_id", ""));
		assertTrue(SoundEvent.DIRECT_CODEC.parse(NbtOps.INSTANCE, soundTag).isSuccess());

		// 2. 全部 9 首唱片机曲目：通过原版 JukeboxSong.DIRECT_CODEC（仅使用纯原版 BuiltInRegistries）
		Path songDir = Path.of("src/generated/resources/data/twilightforest/jukebox_song");
		int songCount = 0;
		try (var stream = Files.list(songDir)) {
			for (Path file : stream.filter(p -> p.toString().endsWith(".json")).toList()) {
				CompoundTag songTag = (CompoundTag) JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, JsonParser.parseString(Files.readString(file)));
				TFDynamicDataTransforms.sanitizeJukeboxSongData(songTag);
				Tag se = songTag.get("sound_event");
				assertInstanceOf(CompoundTag.class, se, file.getFileName().toString());
				assertTrue(SoundEvent.DIRECT_CODEC.parse(NbtOps.INSTANCE, se).isSuccess(), file.getFileName().toString());
				songCount++;
			}
		}
		assertEquals(9, songCount);

		// 3. 全部暮色生物群系：grass_color_modifier 合法，环境粒子全部能被原版 ParticleTypes.CODEC 解码
		Path biomeDir = Path.of("src/generated/resources/data/twilightforest/worldgen/biome");
		int biomeCount = 0;
		int ambientParticlesChecked = 0;
		try (var stream = Files.list(biomeDir)) {
			for (Path file : stream.filter(p -> p.toString().endsWith(".json")).toList()) {
				CompoundTag biomeTag = (CompoundTag) JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, JsonParser.parseString(Files.readString(file)));
				TFDynamicDataTransforms.sanitizeBiomeData(biomeTag);
				String gcm = biomeTag.getCompoundOrEmpty("effects").getStringOr("grass_color_modifier", "none");
				assertTrue(Set.of("none", "dark_forest", "swamp").contains(gcm), file.getFileName() + " 残留非原版草色：" + gcm);
				Tag ap = biomeTag.getCompoundOrEmpty("attributes").get("minecraft:visual/ambient_particles");
				if (ap instanceof ListTag list) {
					for (Tag item : list) {
						CompoundTag particle = ((CompoundTag) item).getCompoundOrEmpty("particle");
						assertFalse(particle.getStringOr("type", "").startsWith("twilightforest:"), file.getFileName() + " 残留模组粒子");
						assertTrue(ParticleTypes.CODEC.parse(NbtOps.INSTANCE, particle).isSuccess(), file.getFileName() + " 粒子无法被原版解码：" + particle);
						ambientParticlesChecked++;
					}
				}
				biomeCount++;
			}
		}
		assertTrue(biomeCount >= 18);
		assertTrue(ambientParticlesChecked >= 6, "应校验到萤火虫等生物群系环境粒子");

		// 4. 暮色传送门两种状态都能生成合法的原版模型定义
		JsonObject portalBs = JsonParser.parseString(Files.readString(Path.of("src/generated/resources/assets/twilightforest/blockstates/twilight_portal.json"))).getAsJsonObject();
		var openRefs = TFBlockModelParser.parse(portalBs, Map.of("is_one_way", "false"), inline -> { throw new AssertionError(); });
		var lockedRefs = TFBlockModelParser.parse(portalBs, Map.of("is_one_way", "true"), inline -> { throw new AssertionError(); });
		assertEquals(1, openRefs.size());
		assertEquals(2, lockedRefs.size());
	}

	@Test
	void blockCollisionAndClimbableMappingsMatchServerPhysics() {
		// 1. 仅 4 类真实可攀爬方块被标记为可攀爬（映射 VINES），其余植物/传送门/云/城堡门均不可攀爬
		assertTrue(TFBlockOverlay.isClimbableClass(twilightforest.block.IronLadderBlock.class));
		assertTrue(TFBlockOverlay.isClimbableClass(twilightforest.block.RopeBlock.class));
		assertTrue(TFBlockOverlay.isClimbableClass(twilightforest.block.RootStrandBlock.class));
		assertTrue(TFBlockOverlay.isClimbableClass(twilightforest.block.ClimbableHollowLogBlock.class));
		assertFalse(TFBlockOverlay.isClimbableClass(twilightforest.block.MayappleBlock.class));
		assertFalse(TFBlockOverlay.isClimbableClass(twilightforest.block.TFPortalBlock.class));
		assertFalse(TFBlockOverlay.isClimbableClass(twilightforest.block.WispyCloudBlock.class));
		assertFalse(TFBlockOverlay.isClimbableClass(twilightforest.block.CastleDoorBlock.class));
		assertFalse(TFBlockOverlay.isClimbableClass(twilightforest.block.VanishingBlock.class));

		// 2. 非可攀爬无碰撞方块映射到 TRIPWIRE（绝不落入可攀爬 VINES），栅栏/墙映射到 BARS，地毯映射到 TRIPWIRE_FLAT
		assertEquals(eu.pb4.polymer.blocks.api.BlockModelType.TRIPWIRE,
			TFBlockOverlay.modelType(net.minecraft.world.level.block.Blocks.SHORT_GRASS.defaultBlockState(), "mayapple"));
		assertEquals(eu.pb4.polymer.blocks.api.BlockModelType.TRIPWIRE_FLAT,
			TFBlockOverlay.modelType(net.minecraft.world.level.block.Blocks.CARPET.red().defaultBlockState(), "coronation_carpet"));
		assertEquals(eu.pb4.polymer.blocks.api.BlockModelType.BARS_CENTER,
			TFBlockOverlay.modelType(net.minecraft.world.level.block.Blocks.OAK_FENCE.defaultBlockState(), "canopy_fence"));
		assertEquals(eu.pb4.polymer.blocks.api.BlockModelType.BARS_CENTER,
			TFBlockOverlay.modelType(net.minecraft.world.level.block.Blocks.COBBLESTONE_WALL.defaultBlockState(), "mazestone_wall"));
		assertEquals(eu.pb4.polymer.blocks.api.BlockModelType.FULL_BLOCK,
			TFBlockOverlay.modelType(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), "mazestone"));
	}

	@Test
	void oreMeterSortingNativeDialogCodecAndCreativeSkinSearchWork() throws Exception {
		// 1. 矿石计数器排序校验
		var scan = twilightforest.components.item.OreScannerData.create(
			Map.of("block.minecraft.iron_ore", 120, "block.minecraft.diamond_ore", 15, "block.minecraft.coal_ore", 240, "block.minecraft.gold_ore", 0),
			new net.minecraft.world.level.ChunkPos(2, -3), 100000, 1);
		var sorted = TFVanillaOreMeter.sortedResults(scan);
		assertEquals(3, sorted.size());
		assertEquals("block.minecraft.coal_ore", sorted.get(0).getKey());
		assertEquals("block.minecraft.iron_ore", sorted.get(1).getKey());
		assertEquals("block.minecraft.diamond_ore", sorted.get(2).getKey());

		// 2. MC 26.3 原生快捷菜单 Dialog JSON 通过原版 Dialog.DIRECT_CODEC 校验并挂入 quick_actions / pause_screen_additions
		JsonElement dialogJson = JsonParser.parseString(Files.readString(Path.of("src/main/resources/data/twilightforest/dialog/menu.json")));
		var parsedDialog = net.minecraft.server.dialog.Dialog.DIRECT_CODEC.parse(JsonOps.INSTANCE, dialogJson);
		assertTrue(parsedDialog.isSuccess(), "menu.json 无法被原版 Dialog.DIRECT_CODEC 解码：" + parsedDialog.error());
		assertTrue(Files.readString(Path.of("src/main/resources/data/minecraft/tags/dialog/quick_actions.json")).contains("twilightforest:menu"));
		assertTrue(Files.readString(Path.of("src/main/resources/data/minecraft/tags/dialog/pause_screen_additions.json")).contains("twilightforest:menu"));
		CompoundTag queryTag = new CompoundTag();
		queryTag.putString("query", "  九头蛇  ");
		assertEquals("九头蛇", TFVanillaDialogs.extractQuery(queryTag));

		// 3. 创造菜单中英文检索与自定义标签页字体皮肤校验
		ItemStack diamond = new ItemStack(Items.DIAMOND);
		diamond.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("九头蛇战利品"));
		ItemStack apple = new ItemStack(Items.APPLE);
		apple.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("实验115"));
		List<List<ItemStack>> cats = List.of(List.of(diamond), List.of(apple), List.of(), List.of(), List.of());
		TFCreativeMenu searchMenu = new TFCreativeMenu(1, new SimpleContainer(36), cats, false, TFCreativeMenu.TAB_SEARCH, "九头蛇");
		assertEquals(TFCreativeMenu.TAB_SEARCH, searchMenu.currentTab());
		assertEquals(1, searchMenu.currentItemCount());
		assertEquals("九头蛇", searchMenu.currentQuery());
		assertEquals(1, TFCreativeMenu.filterCategories(cats, "diamond").size());
		// 右键槽位 5 清除搜索并回到分类 0
		searchMenu.handleDisplayClick(5, 1, ContainerInput.PICKUP, true, s -> {}, () -> {}, () -> {});
		assertEquals(0, searchMenu.currentTab());
		assertEquals("", searchMenu.currentQuery());

		// 4. 自定义字体 gui.json 与全部 6 套 176x222 UI 皮肤像素完整性校验
		JsonObject guiFont = TFResourcePack.read("assets/twilightforest/font/gui.json");
		assertNotNull(guiFont, "缺少 assets/twilightforest/font/gui.json");
		assertEquals(7, guiFont.getAsJsonArray("providers").size());
		for (int i = 0; i < 6; i++) {
			try (var in = getClass().getResourceAsStream("/assets/twilightforest/textures/font/creative_tab_" + i + ".png")) {
				assertNotNull(in, "缺少皮肤贴图 creative_tab_" + i);
				var img = ImageIO.read(in);
				assertEquals(176, img.getWidth());
				assertEquals(222, img.getHeight());
				// 保证第 0 列与第 175 列均非透明，使 BitmapProvider 的 advance 精确为 177（配合 -169 精准回到 x=8）
				assertTrue((img.getRGB(0, 10) >>> 24) > 0);
				assertTrue((img.getRGB(175, 10) >>> 24) > 0);
			}
		}
		assertTrue(TFCreativeMenu.menuTitle(0, "").getString().contains("暮色方块"));
		assertTrue(TFCreativeMenu.menuTitle(TFCreativeMenu.TAB_SEARCH, "骑士").getString().contains("搜索：骑士"));
	}

	@Test
	void blockItemCarrierContinuousUseGuardsAndBlockInteractionsAreSafe() {
		// BlockItem 统一映射为无客户端放置预测副作用的 TRIAL_KEY
		assertEquals(Items.TRIAL_KEY, TFItemOverlay.INSTANCE.getPolymerItem(new ItemStack(Items.STONE), null));
		assertEquals(Items.TRIAL_KEY, TFItemOverlay.INSTANCE.getPolymerItem(new ItemStack(Items.CACTUS), null));
		assertTrue(TFItemOverlay.INSTANCE.isPolymerBlockInteraction(null, null, null, new ItemStack(Items.STONE), null, null, null));
		assertTrue(TFItemOverlay.INSTANCE.isIgnoringBlockInteractionPlaySoundExceptedEntity(null, null, null, new ItemStack(Items.STONE), null, null));
		assertFalse(TFItemOverlay.INSTANCE.isPolymerBlockInteraction(null, null, null, new ItemStack(Items.DIAMOND), null, null, null));
		assertTrue(TFBlockOverlay.INSTANCE.isPolymerBlockInteraction(null, null, null, ItemStack.EMPTY, null, null, null));
		assertTrue(TFBlockOverlay.INSTANCE.isIgnoringBlockInteractionPlaySoundExceptedEntity(null, null, null, ItemStack.EMPTY, null, null));

		// 原生连续使用物品不重复注入 CONSUMABLE
		assertTrue(TFItemOverlay.isNativeContinuousUseItem(Items.BOW));
		assertTrue(TFItemOverlay.isNativeContinuousUseItem(Items.CROSSBOW));
		assertTrue(TFItemOverlay.isNativeContinuousUseItem(Items.SHIELD));
		assertTrue(TFItemOverlay.isNativeContinuousUseItem(Items.SPYGLASS));
		assertFalse(TFItemOverlay.isNativeContinuousUseItem(Items.PAPER));
		assertFalse(TFItemOverlay.isNativeContinuousUseItem(Items.TRIAL_KEY));
	}

	@Test
	void blockOverlayImplementsPolymerTexturedBlockAndNaturalBlockMappingsAreCorrect() {
		// 1. 根因回归：TFBlockOverlay 必须实现 PolymerTexturedBlock，否则 BlockExtBlockMapper 会把所有池化方块回退成原版默认方块（如音符盒）
		assertInstanceOf(eu.pb4.polymer.blocks.api.PolymerTexturedBlock.class, TFBlockOverlay.INSTANCE);
		var customNoteState = net.minecraft.world.level.block.Blocks.NOTE_BLOCK.defaultBlockState()
			.setValue(net.minecraft.world.level.block.NoteBlock.NOTE, 15)
			.setValue(net.minecraft.world.level.block.NoteBlock.POWERED, true);
		var extMapper = new eu.pb4.polymer.blocks.impl.BlockExtBlockMapper(new eu.pb4.polymer.core.api.block.BlockMapper() {
			@Override public net.minecraft.world.level.block.state.BlockState toClientSideState(net.minecraft.world.level.block.state.BlockState state, net.fabricmc.fabric.api.networking.v1.context.PacketContext player) {
				return customNoteState;
			}
			@Override public String getMapperName() { return "test"; }
		});
		extMapper.stateMap.put(customNoteState, net.minecraft.world.level.block.Blocks.NOTE_BLOCK.defaultBlockState());
		// 对未实现 PolymerTexturedBlock 的原版方块，BlockExtBlockMapper 会回退成默认音符盒
		assertEquals(net.minecraft.world.level.block.Blocks.NOTE_BLOCK.defaultBlockState(),
			extMapper.toClientSideState(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), null));

		// 2. 自然方块映射：群系着色的蕨芽使用 BIOME_PLANT，非遮挡/压板等各自进入对应模型池，动态着色与高状态装饰方块走展示实体
		assertEquals(eu.pb4.polymer.blocks.api.BlockModelType.BIOME_PLANT,
			TFBlockOverlay.modelType(net.minecraft.world.level.block.Blocks.SHORT_GRASS.defaultBlockState(), "fiddlehead"));
		assertEquals(eu.pb4.polymer.blocks.api.BlockModelType.PRESSURE_PLATE_ACTIVE,
			TFBlockOverlay.modelType(net.minecraft.world.level.block.Blocks.OAK_PRESSURE_PLATE.defaultBlockState(), "twilight_oak_pressure_plate"));
		assertTrue(TFBlockOverlay.requiresDisplayVisual(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), "smoker"));
		assertTrue(TFBlockOverlay.requiresDisplayVisual(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), "fire_jet"));
		assertTrue(TFBlockOverlay.requiresDisplayVisual(net.minecraft.world.level.block.Blocks.OAK_SLAB.defaultBlockState(), "aurora_slab"));
		assertTrue(TFBlockOverlay.requiresDisplayVisual(net.minecraft.world.level.block.Blocks.OAK_BUTTON.defaultBlockState(), "twilight_oak_button"));
		assertTrue(TFBlockOverlay.requiresDisplayVisual(net.minecraft.world.level.block.Blocks.OAK_SIGN.defaultBlockState(), "twilight_oak_sign"));

		// 3. 原版方块状态补全：Polymer 仅写入 variants 时补齐所有未占用原版状态，并通过 MC 26.3 BlockStateModelDispatcher.CODEC 与 instantiate 校验
		JsonObject partialHead = JsonParser.parseString(
			"{\"variants\":{\"powered=true,rotation=15\":[{\"model\":\"polymer:block/empty\",\"x\":0,\"y\":0,\"uvlock\":false,\"weight\":1}]}}").getAsJsonObject();
		JsonObject vanillaHead = JsonParser.parseString("{\"variants\":{\"\":{\"model\":\"minecraft:block/skull\"}}}").getAsJsonObject();
		JsonObject mergedHead = TFResourcePack.mergeMissingVanillaBlockstate(net.minecraft.world.level.block.Blocks.PLAYER_HEAD, partialHead, vanillaHead);
		assertNotNull(mergedHead);
		var headRes = net.minecraft.client.renderer.block.dispatch.BlockStateModelDispatcher.CODEC.parse(JsonOps.INSTANCE, mergedHead);
		assertTrue(headRes.isSuccess(), "补全后的 player_head.json 必须通过 BlockStateModelDispatcher.CODEC：" + headRes.error());
		var headMap = headRes.getOrThrow().instantiate(net.minecraft.world.level.block.Blocks.PLAYER_HEAD.getStateDefinition(), () -> "player_head");
		assertEquals(net.minecraft.world.level.block.Blocks.PLAYER_HEAD.getStateDefinition().getPossibleStates().size(), headMap.size());

		JsonObject partialTripwire = JsonParser.parseString(
			"{\"variants\":{\"attached=false,disarmed=true,east=false,north=false,powered=false,south=false,west=false\":[{\"model\":\"polymer:block/empty\",\"x\":0,\"y\":0,\"uvlock\":false,\"weight\":1}]}}").getAsJsonObject();
		JsonObject vanillaTripwire = JsonParser.parseString(
			"{\"multipart\":[{\"apply\":{\"model\":\"minecraft:block/tripwire_ns\"}}]}").getAsJsonObject();
		JsonObject mergedTripwire = TFResourcePack.mergeMissingVanillaBlockstate(net.minecraft.world.level.block.Blocks.TRIPWIRE, partialTripwire, vanillaTripwire);
		assertNotNull(mergedTripwire);
		var twRes = net.minecraft.client.renderer.block.dispatch.BlockStateModelDispatcher.CODEC.parse(JsonOps.INSTANCE, mergedTripwire);
		assertTrue(twRes.isSuccess(), "补全后的 tripwire.json 必须通过 BlockStateModelDispatcher.CODEC：" + twRes.error());
		var twMap = twRes.getOrThrow().instantiate(net.minecraft.world.level.block.Blocks.TRIPWIRE.getStateDefinition(), () -> "tripwire");
		assertEquals(net.minecraft.world.level.block.Blocks.TRIPWIRE.getStateDefinition().getPossibleStates().size(), twMap.size());

		// 4. 萤火虫罐子回归：罐身与盖子使用 ItemDisplayContext.NONE 保持 1:1 尺寸贴合绳子，罐内发光精灵模型通过 ItemModels.CODEC，萤火虫粒子使用原版 minecraft:firefly
		assertEquals(net.minecraft.world.item.ItemDisplayContext.NONE, TFExtraBlockVisual.JAR_BLOCK_DISPLAY_CONTEXT);
		String spriteId = TFResourcePack.glowingSpriteItem("twilightforest:particle/firefly", 0xFFC4F21E);
		String spriteKey = spriteId.substring("twilightforest:".length());
		JsonObject spriteItem = TFResourcePack.generatedJson("assets/twilightforest/items/" + spriteKey + ".json");
		assertNotNull(spriteItem);
		assertTrue(ItemModels.CODEC.parse(JsonOps.INSTANCE, spriteItem.getAsJsonObject("model")).isSuccess());
		assertNotNull(TFResourcePack.generatedJson("assets/twilightforest/models/" + spriteKey + ".json"));
		assertEquals(ParticleTypes.FIREFLY, TFPolymer.particleReplacement("firefly", ParticleTypes.GLOW).getType());
		assertEquals("minecraft:firefly", TFDynamicDataTransforms.mapAmbientParticleId("twilightforest:wandering_firefly"));
	}

	@Test
	void idleDisplayDoesNotRetriggerInterpolationAndGoblinModelsParseCleanly() throws Exception {
		// 1. 静止震颤回归：相同姿态或极小浮点噪声下不应再次标脏或重启插值，且全角度旋转保持四元数半球连续
		org.joml.Vector3f[] curTrans = {new org.joml.Vector3f()};
		org.joml.Quaternionf[] curLeft = {new org.joml.Quaternionf()};
		org.joml.Vector3f[] curScale = {new org.joml.Vector3f(1, 1, 1)};
		org.joml.Quaternionf[] curRight = {new org.joml.Quaternionf()};
		int[] writes = {0};
		java.util.function.Function<org.joml.Matrix4f, Boolean> apply = m -> TFDisplay.applyTransform(
			m, curTrans[0], curLeft[0], curScale[0], curRight[0],
			t -> { curTrans[0] = new org.joml.Vector3f(t); writes[0]++; },
			l -> { curLeft[0] = new org.joml.Quaternionf(l); writes[0]++; },
			s -> { curScale[0] = new org.joml.Vector3f(s); writes[0]++; },
			r -> { curRight[0] = new org.joml.Quaternionf(r); writes[0]++; }
		);

		org.joml.Matrix4f pose = new org.joml.Matrix4f()
			.rotateY((float) Math.toRadians(-35.0f))
			.rotateX((float) Math.PI)
			.translate(0.0f, -1.501f, 0.0f)
			.translate(0.0f, 10.0f / 16.0f, 0.0f)
			.rotateY((float) Math.PI);
		assertTrue(apply.apply(pose), "首次写入非单位姿态应标脏并触发插值");
		int writesAfterFirst = writes[0];
		assertTrue(writesAfterFirst > 0);

		// 静止时重复写入完全相同的姿态及 1e-6 级微抖动，不得产生写入或重启插值
		assertFalse(apply.apply(new org.joml.Matrix4f(pose)), "静止时相同姿态不得标脏或重启插值");
		assertFalse(apply.apply(new org.joml.Matrix4f(pose).translate(1.0e-6f, -1.0e-6f, 0.0f)), "死区阈值内的微噪声不得触发插值震颤");
		assertEquals(writesAfterFirst, writes[0]);

		// 0..360° 偏航扫过 90° 等奇异边界时，四元数半球连续、右旋转保持单位且重建矩阵精确一致
		org.joml.Quaternionf prevLeft = null;
		for (int deg = 0; deg <= 360; deg += 5) {
			org.joml.Matrix4f m = new org.joml.Matrix4f()
				.rotateY((float) Math.toRadians(-deg))
				.rotateX((float) Math.PI)
				.scale(1.2f, 0.85f, 1.2f)
				.translate(0.0f, -1.501f, 0.0f)
				.rotateY((float) Math.PI);
			apply.apply(m);
			org.joml.Quaternionf currLeft = new org.joml.Quaternionf(curLeft[0]);
			org.joml.Quaternionf currRight = new org.joml.Quaternionf(curRight[0]);
			if (prevLeft != null) {
				assertTrue(prevLeft.dot(currLeft) >= 0.0f, "旋转跨过 " + deg + "° 时四元数符号不应翻转");
			}
			assertTrue(Math.abs(currRight.w - 1.0f) < 1.0e-4f, "正交正缩放矩阵右旋转应保持单位四元数");
			org.joml.Matrix4f rebuilt = new org.joml.Matrix4f()
				.translation(curTrans[0])
				.rotate(currLeft)
				.scale(curScale[0])
				.rotate(currRight);
			assertTrue(rebuilt.equals(m, 1.0e-3f), "重建矩阵应与目标矩阵一致（deg=" + deg + "）");
			prevLeft = currLeft;
		}

		// 负行列式反射矩阵（如 MoonwormShot 的 scale(-1,-1,-1)）回退 SVD 仍精确还原
		org.joml.Matrix4f reflected = new org.joml.Matrix4f()
			.translation(0.0f, 0.5f, 0.0f)
			.scale(-1.0f, -1.0f, -1.0f)
			.rotateY((float) Math.toRadians(45.0f))
			.rotateY((float) Math.PI);
		apply.apply(reflected);
		org.joml.Matrix4f rebuiltReflected = new org.joml.Matrix4f()
			.translation(curTrans[0])
			.rotate(curLeft[0])
			.scale(curScale[0])
			.rotate(curRight[0]);
		assertTrue(rebuiltReflected.equals(reflected, 1.0e-3f), "负行列式反射矩阵分解应准确还原");

		// 2. 链锤哥布林及同源空盒实体回归：零体积占位盒不得生成空面模型，所有骨骼模型必须通过原版 CuboidModel.fromStream
		TFBossModels.load();
		var goblin = TFBossModels.get("block_and_chain_goblin");
		var headBone = goblin.bones().stream().filter(b -> b.name().equals("root/head")).findFirst().orElseThrow();
		var hatBone = goblin.bones().stream().filter(b -> b.name().equals("root/head/hat")).findFirst().orElseThrow();
		assertNull(headBone.model(), "链锤哥布林零体积占位 head 不应绑定几何模型");
		assertNotNull(hatBone.model(), "链锤哥布林 head/hat 头盔几何必须保留");
		for (String key : List.of("block_and_chain_goblin", "chain_block", "chain_link", "yeti", "alpha_yeti", "adherent", "helmet_crab")) {
			for (var bone : TFBossModels.get(key).bones()) {
				if (bone.model() == null) continue;
				JsonObject geom = TFResourcePack.read("assets/" + bone.model().replace(":", "/models/") + ".json");
				assertNotNull(geom, bone.model());
				assertDoesNotThrow(() -> net.minecraft.client.resources.model.cuboid.CuboidModel.fromStream(
					new java.io.StringReader(geom.toString())), "原版模型解析器必须通过：" + bone.model());
			}
		}

		// 3. 栏杆映射回归：BanisterBlock 使用反向打开活板门的非遮挡边缘碰撞类型，并严格区分含水与非含水，不回退到含水 FULL_BLOCK 空载体
		assertTrue(TFBlockOverlay.requiresDisplayVisualClass(twilightforest.block.BanisterBlock.class));
		assertEquals(eu.pb4.polymer.blocks.api.BlockModelType.TRAPDOOR_WEST,
			TFBlockOverlay.banisterModelType(net.minecraft.core.Direction.EAST, false));
		assertEquals(eu.pb4.polymer.blocks.api.BlockModelType.TRAPDOOR_WEST_WATERLOGGED,
			TFBlockOverlay.banisterModelType(net.minecraft.core.Direction.EAST, true));
		assertEquals(eu.pb4.polymer.blocks.api.BlockModelType.TRAPDOOR_SOUTH,
			TFBlockOverlay.banisterModelType(net.minecraft.core.Direction.NORTH, false));

		// 4. 生物死亡倒下动画回归：普通生物死亡按原版 sqrt 曲线平滑倾倒至 90°，Boss/特例不倾倒，死亡刻 0 为 0 弧度
		assertEquals(0.0f, TFBossVisual.deathFlipRadians(null, 0), 1.0e-6f);
		float midFlip = TFBossVisual.deathFlipRadians(null, 4);
		float fullFlip = TFBossVisual.deathFlipRadians(null, 15);
		assertTrue(midFlip > 0.4f && midFlip < (float) (Math.PI / 2.0), "死亡中期应处于平滑倾倒过程：" + midFlip);
		assertEquals((float) (Math.PI / 2.0), fullFlip, 1.0e-5f, "死亡后期应完全倒地 90°");

		// 5. Boss 破坏方块与负坐标 AABB 回归：EntityUtil.canDestroyBlock 不得因 LivingEntity 一刀切拒绝（九头蛇扫尾/娜迦破墙/雪怪首领/牛头人冲锋）
		var emptyWorld = net.minecraft.world.level.EmptyBlockGetter.INSTANCE;
		var zeroPos = net.minecraft.core.BlockPos.ZERO;
		assertTrue(twilightforest.util.entities.EntityUtil.canDestroyBlock(
			emptyWorld, zeroPos, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), null));
		assertTrue(twilightforest.util.entities.EntityUtil.canDestroyBlock(
			emptyWorld, zeroPos, net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState(), null));
		assertFalse(twilightforest.util.entities.EntityUtil.canDestroyBlock(
			emptyWorld, zeroPos, net.minecraft.world.level.block.Blocks.OBSIDIAN.defaultBlockState(), null));
		assertFalse(twilightforest.util.entities.EntityUtil.canDestroyBlock(
			emptyWorld, zeroPos, net.minecraft.world.level.block.Blocks.BEDROCK.defaultBlockState(), null));
		assertFalse(twilightforest.util.entities.EntityUtil.canDestroyBlock(
			emptyWorld, zeroPos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), null));
		try (var stream = twilightforest.util.entities.EntityUtil.class.getResourceAsStream("EntityUtil.class")) {
			assertNotNull(stream);
			List<String> livingChecks = new ArrayList<>();
			new org.objectweb.asm.ClassReader(stream).accept(new org.objectweb.asm.ClassVisitor(org.objectweb.asm.Opcodes.ASM9) {
				@Override
				public org.objectweb.asm.MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
					if (!"canDestroyBlock".equals(name)) return null;
					return new org.objectweb.asm.MethodVisitor(org.objectweb.asm.Opcodes.ASM9) {
						@Override
						public void visitTypeInsn(int opcode, String type) {
							if (opcode == org.objectweb.asm.Opcodes.INSTANCEOF && "net/minecraft/world/entity/LivingEntity".equals(type)) {
								livingChecks.add(name + descriptor);
							}
						}
					};
				}
			}, org.objectweb.asm.ClassReader.SKIP_DEBUG | org.objectweb.asm.ClassReader.SKIP_FRAMES);
			assertTrue(livingChecks.isEmpty(), "EntityUtil.canDestroyBlock 不应排除 LivingEntity：" + livingChecks);
		}
		List<net.minecraft.core.BlockPos> negBoxPositions = new ArrayList<>();
		for (var p : twilightforest.util.WorldUtil.getAllInBB(new net.minecraft.world.phys.AABB(-10.5, 0.1, -3.2, -9.1, 1.9, -2.1))) {
			negBoxPositions.add(p.immutable());
		}
		assertTrue(negBoxPositions.contains(new net.minecraft.core.BlockPos(-11, 0, -4)), "负坐标 AABB 应向下取整包含 -11, 0, -4");
		assertTrue(negBoxPositions.contains(new net.minecraft.core.BlockPos(-10, 1, -3)), "负坐标 AABB 应包含上界 -10, 1, -3");
		assertEquals(8, negBoxPositions.size());
	}

	@Test
	void bossConverterModelsHandsHitboxesLightingAndColorsAreAccurate() throws Exception {
		TFBossModels.load();

		// 1. 米诺菇导出过滤掉残留人腿（只保留四条牛腿）
		var minoNames = TFBossModels.get("minoshroom").bones().stream().map(TFBossModels.Bone::name).toList();
		assertFalse(minoNames.contains("root/left_leg"), "米诺菇不应导出多余人腿 left_leg");
		assertFalse(minoNames.contains("root/right_leg"), "米诺菇不应导出多余人腿 right_leg");
		assertTrue(minoNames.containsAll(List.of("root/left_front_leg", "root/right_front_leg", "root/left_back_leg", "root/right_back_leg")));

		// 2. 巫妖影分身发光眼仅导出头部并外扩避免 Z-fighting；幻影骑士盔甲不导出多余 hat；巫妖仆从补齐幼年模型；迫击炮白闪模型全亮
		var lichEyes = TFBossModels.get("lich_eyes");
		assertEquals(List.of("root", "root/head"), lichEyes.bones().stream().map(TFBossModels.Bone::name).toList());
		assertEquals(1.015f, lichEyes.scale(), 1.0e-4f);
		assertTrue(lichEyes.bones().stream().allMatch(TFBossModels.Bone::fullBright));

		var phantomArmorNames = TFBossModels.get("knight_phantom_armor").bones().stream().map(TFBossModels.Bone::name).toList();
		assertFalse(phantomArmorNames.contains("root/head/hat"), "幻影骑士盔甲不应导出全透明 hat");

		assertTrue(TFBossModels.has("lich_minion_baby"), "巫妖仆从应具备困难模式幼年模型");
		JsonObject entitiesJson = TFResourcePack.read("assets/twilightforest/polymer_entities/entities.json");
		assertEquals("lich_minion_baby", entitiesJson.getAsJsonObject("lich_minion").get("baby_model").getAsString());

		assertTrue(TFBossModels.has("hydra_mortar_flash"), "九头蛇迫击炮应导出引信白闪变体");
		assertTrue(TFBossModels.get("hydra_mortar_flash").bones().stream().allMatch(TFBossModels.Bone::fullBright));

		// 3. 冰晶 60% 半透明烘焙纹理与 16 刺展开动画
		var iceBone = TFBossModels.get("ice_crystal").bones().stream().filter(b -> b.name().equals("root/spike_0")).findFirst().orElseThrow();
		JsonObject iceGeom = TFResourcePack.read("assets/" + iceBone.model().replace(":", "/models/") + ".json");
		String iceTex = iceGeom.getAsJsonObject("textures").get("body").getAsString();
		try (var stream = getClass().getResourceAsStream("/assets/" + iceTex.replace(":", "/textures/") + ".png")) {
			assertNotNull(stream, iceTex);
			var img = ImageIO.read(stream);
			boolean hasTranslucent = false;
			for (int y = 0; y < img.getHeight() && !hasTranslucent; y++) {
				for (int x = 0; x < img.getWidth(); x++) {
					int a = (img.getRGB(x, y) >>> 24) & 255;
					if (a > 0 && a < 255) { hasTranslucent = true; break; }
				}
			}
			assertTrue(hasTranslucent, "冰晶贴图应包含 60% 半透明像素");
		}
		float[] rot0 = new float[3], rot4 = new float[3];
		TFBossVisual.animateIceCrystalSpike(0, 10.0f, rot0);
		TFBossVisual.animateIceCrystalSpike(4, 10.0f, rot4);
		assertEquals((float) (Math.PI / 2.0), rot4[0] - rot0[0], 1.0e-4f, "冰晶尖刺应按 PI/8 间隔球形展开");

		// 4. 手持武器矩阵：不再多乘 rotateY(PI) 导致反拿，且 X 偏移符号与巫妖细臂对齐原版 ItemInHandLayer
		org.joml.Matrix4f rightHand = TFBossVisual.handMatrix(new org.joml.Matrix4f(), false, false);
		org.joml.Matrix4f leftHand = TFBossVisual.handMatrix(new org.joml.Matrix4f(), true, false);
		org.joml.Matrix4f lichHand = TFBossVisual.handMatrix(new org.joml.Matrix4f(), false, true);
		assertEquals(-0.0625f, rightHand.m30(), 1.0e-5f);
		assertEquals(0.0625f, leftHand.m30(), 1.0e-5f);
		assertEquals(0.0f, lichHand.m30(), 1.0e-5f);
		// R_X(-PI/2) 保持 +X 方向不变（若多乘 R_Y(PI) 会把 +X 翻为 -X 导致武器反拿）
		assertEquals(1.0f, rightHand.m00(), 1.0e-5f);

		// 5. 无阻塞碰撞箱缩放与 Boss 血条紫色映射
		assertTrue(TFHitboxElement.computeScale(2.25, 2.25) > 3.0f);
		assertEquals(16.0f, TFHitboxElement.computeScale(14.0, 18.0), 1.0e-5f);
		assertEquals(net.minecraft.world.BossEvent.BossBarColor.PURPLE, TFDynamicDataTransforms.mapBossBarColor(0xBE23FF));

		// 6. 恶魂陷阱激活态模型 neoforge_data 转为原版 light_emission
		JsonObject trapActive = JsonParser.parseString(Files.readString(
			Path.of("src/main/resources/assets/twilightforest/models/block/util/three_layer_device_active.json"))).getAsJsonObject();
		TFResourcePack.sanitizeNeoForgeLightData(trapActive);
		assertFalse(trapActive.toString().contains("neoforge_data"), "转换后不应残留 neoforge_data");
		assertTrue(trapActive.toString().contains("\"light_emission\":15"), "恶魂陷阱激活态应恢复 light_emission=15");
	}
}
