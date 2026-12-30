package twilightforest.compat.polymer;

import eu.pb4.polymer.autohost.api.AutoHostUtils;
import eu.pb4.polymer.core.api.block.PolymerBlockUtils;
import eu.pb4.polymer.core.api.entity.PolymerEntityUtils;
import eu.pb4.polymer.core.api.item.PolymerCreativeModeTabUtils;
import eu.pb4.polymer.core.api.other.*;
import eu.pb4.polymer.core.api.utils.PolymerSyncedObject;
import eu.pb4.polymer.core.api.utils.PolymerUtils;
import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import eu.pb4.polymer.rsm.api.RegistrySyncUtils;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import twilightforest.TFCommon;
import twilightforest.init.TFCreativeTabs;
import twilightforest.init.TFMenuTypes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.function.Consumer;

/** 服务端入口：只改网络表现，不替换世界里保存的模组对象。 */
public final class TFPolymer implements DedicatedServerModInitializer {

	public static boolean owns(Identifier id) {
		return id != null && (id.getNamespace().equals(TFCommon.ID) || id.getNamespace().equals("twilight"));
	}

	@Override
	public void onInitializeServer() {
		TFBlockOverlay.registerAll();
		TFItemOverlay.registerAll();
		TFBossModels.load();
		TFEntityOverlay.registerAll();
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server -> TFVanillaEntityIds.validate());
		TFVanillaControls.register();
		TFLivingVisual.register();
		TFEnvironmentEffects.register();
		PolymerCreativeModeTabUtils.LIST_EVENT.register((player, builder) -> {
			builder.add(TFCreativeTabs.BLOCKS.value());
			builder.add(TFCreativeTabs.ITEMS.value());
			builder.add(TFCreativeTabs.EQUIPMENT.value());
			builder.add(TFCreativeTabs.FOOD.value());
		});
		owned(BuiltInRegistries.BLOCK_ENTITY_TYPE, type -> PolymerBlockUtils.registerBlockEntity(type));
		owned(BuiltInRegistries.DATA_COMPONENT_TYPE, type -> PolymerComponent.registerDataComponent(type));
		owned(BuiltInRegistries.ENCHANTMENT_EFFECT_COMPONENT_TYPE, type -> PolymerComponent.registerEnchantmentEffectComponent(type));
		owned(BuiltInRegistries.CONSUME_EFFECT_TYPE, type -> PolymerConsumeEffect.registerConsumeEffect(type));
		owned(BuiltInRegistries.ATTRIBUTE, type -> PolymerEntityUtils.registerAttribute(BuiltInRegistries.ATTRIBUTE.wrapAsHolder(type)));
		owned(BuiltInRegistries.MOB_EFFECT, effect -> {
			Identifier key = BuiltInRegistries.MOB_EFFECT.getKey(effect);
			if (key != null && key.getPath().equals("frosted")) {
				// 客户端 handleUpdateMobEffect 仅显示图标与计时、不重复叠加移速惩罚，安全映射到原版缓慢图标
				PolymerMobEffect.registerOverlay(effect, (e, ctx) -> net.minecraft.world.effect.MobEffects.SLOWNESS.value());
			} else {
				PolymerMobEffect.registerOverlay(effect);
			}
		});
		owned(BuiltInRegistries.SOUND_EVENT, PolymerSoundEvent::registerOverlay);
		owned(BuiltInRegistries.PARTICLE_TYPE, TFPolymer::particle);
		owned(BuiltInRegistries.MAP_DECORATION_TYPE, TFPolymer::mapDecoration);
		PolymerMenuUtils.registerType(TFMenuTypes.UNCRAFTING.value());
		for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
			if (owns(registry.key().identifier())) {
				PolymerUtils.markAsServerOnlyRegistry(registry.key());
			}
			hideOwned(registry);
		}
		PolymerResourcePackUtils.addModAssets(TFCommon.ID);
		PolymerResourcePackUtils.markAsRequired();
		TFResourcePack.register();
		AutoHostUtils.requestPackGenerationWhenDisabled();
		configureHosting();
		TFCommon.LOGGER.info("暮色森林 26.3.0 服务端适配已注册，客户端使用服务器资源包。");
	}

	private static <T> void owned(Registry<T> registry, Consumer<T> consumer) {
		for (T object : registry) {
			if (owns(registry.getKey(object))) consumer.accept(object);
		}
	}

	private static <T> void hideOwned(Registry<T> registry) {
		owned(registry, object -> RegistrySyncUtils.setServerEntry(registry, object));
	}

	private static void mapDecoration(net.minecraft.world.level.saveddata.maps.MapDecorationType type) {
		var mapped = mapDecorationReplacement(BuiltInRegistries.MAP_DECORATION_TYPE.getKey(type).getPath());
		PolymerSyncedObject.setSyncedObject(BuiltInRegistries.MAP_DECORATION_TYPE, type, (object, context) -> mapped);
	}

	static net.minecraft.world.level.saveddata.maps.MapDecorationType mapDecorationReplacement(String name) {
		return (switch (name) {
			case "hedge_maze" -> MapDecorationTypes.GREEN_BANNER;
			case "small_hollow_hill" -> MapDecorationTypes.LIME_BANNER;
			case "medium_hollow_hill" -> MapDecorationTypes.YELLOW_BANNER;
			case "large_hollow_hill" -> MapDecorationTypes.ORANGE_BANNER;
			case "quest_grove" -> MapDecorationTypes.MAGENTA_BANNER;
			case "naga_courtyard" -> MapDecorationTypes.JUNGLE_TEMPLE;
			case "lich_tower" -> MapDecorationTypes.PURPLE_BANNER;
			case "labyrinth" -> MapDecorationTypes.TRIAL_CHAMBERS;
			case "hydra_lair" -> MapDecorationTypes.RED_BANNER;
			case "knight_stronghold" -> MapDecorationTypes.GRAY_BANNER;
			case "dark_tower" -> MapDecorationTypes.BLACK_BANNER;
			case "yeti_lair" -> MapDecorationTypes.LIGHT_BLUE_BANNER;
			case "aurora_palace" -> MapDecorationTypes.OCEAN_MONUMENT;
			case "troll_caves" -> MapDecorationTypes.BROWN_BANNER;
			case "final_castle" -> MapDecorationTypes.WOODLAND_MANSION;
			default -> MapDecorationTypes.TARGET_POINT;
		}).value();
	}

	private static <T extends ParticleOptions> void particle(ParticleType<T> type) {
		String name = BuiltInRegistries.PARTICLE_TYPE.getKey(type).getPath();
		PolymerParticleType.setOverlay(type, new PolymerParticleType<>() {
			@Override
			public ParticleOptions getPolymerParticleReplacement(T options, PacketContext context) {
				return particleReplacement(name, options);
			}
		});
	}

	static ParticleOptions particleReplacement(String name, ParticleOptions options) {
		if (options instanceof ColorParticleOption color) {
			if (name.equals("fallen_leaf")) {
				return ColorParticleOption.create(ParticleTypes.TINTED_LEAVES, color.getRed(), color.getGreen(), color.getBlue());
			}
			if (name.equals("magic_effect")) {
				return ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, color.getRed(), color.getGreen(), color.getBlue());
			}
		}
		return switch (name) {
			case "large_flame" -> ParticleTypes.FLAME;
			case "dim_flame" -> ParticleTypes.SMALL_FLAME;
			case "ominous_flame" -> ParticleTypes.SOUL_FIRE_FLAME;
			case "leaf_rune", "log_core_particle" -> ParticleTypes.ENCHANT;
			case "boss_tear" -> ParticleTypes.FALLING_OBSIDIAN_TEAR;
			case "ghast_trap" -> DustParticleOptions.REDSTONE;
			case "firefly", "wandering_firefly", "particle_spawner_firefly" -> ParticleTypes.FIREFLY;
			case "protection" -> ParticleTypes.GLOW;
			case "snow", "snow_warning", "extended_snow_warning", "snow_guardian", "ice_beam" -> ParticleTypes.SNOWFLAKE;
			case "annihilate" -> ParticleTypes.PORTAL;
			case "perfect_dodge" -> ParticleTypes.POOF;
			case "double_jump", "cloud_puff" -> ParticleTypes.CLOUD;
			case "huge_smoke" -> ParticleTypes.CAMPFIRE_COSY_SMOKE;
			case "fallen_leaf" -> ParticleTypes.CHERRY_LEAVES;
			case "sorting_particle" -> ParticleTypes.HAPPY_VILLAGER;
			case "transformation_particle", "twilight_orb" -> ParticleTypes.WITCH;
			case "angry_lich" -> ParticleTypes.ANGRY_VILLAGER;
			case "shield_break" -> ParticleTypes.CRIT;
			case "drying_rack" -> ParticleTypes.DRIPPING_WATER;
			default -> ParticleTypes.ENCHANT;
		};
	}

	private static void configureHosting() {
		var config = FabricLoader.getInstance().getConfigDir().resolve("polymer/auto-host.json");
		if (Files.exists(config)) return;
		try {
			Files.createDirectories(config.getParent());
			Files.writeString(config, "{\"enabled\":true,\"required\":true}", StandardOpenOption.CREATE_NEW);
		} catch (IOException exception) {
			throw new IllegalStateException("无法创建资源包托管配置：" + config, exception);
		}
	}
}
