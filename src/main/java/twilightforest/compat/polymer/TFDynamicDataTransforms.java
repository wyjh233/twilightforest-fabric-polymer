package twilightforest.compat.polymer;

import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.BossEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * 转换服务端数据中仅供 Twilight Forest 使用的枚举/编解码值，
 * 使原版客户端能够解析同步出去的动态注册表与物品组件。
 *
 * <p>这里的逻辑全部保持无状态，方便单元测试。</p>
 */
public final class TFDynamicDataTransforms {
	private TFDynamicDataTransforms() {
	}

	/**
	 * Twilight Forest 通过 mixin 扩展了 {@code GrassColorModifier} 枚举。
	 * 原版客户端只认识 {@code none}/{@code dark_forest}/{@code swamp}。
	 */
	public static String mapGrassColorModifier(String value) {
		if (value == null) {
			return null;
		}
		return switch (value) {
			case "twilightforest:enchanted_forest" -> "none";
			case "twilightforest:swamp" -> "swamp";
			case "twilightforest:dark_forest", "twilightforest:dark_forest_center" -> "dark_forest";
			// 恐怖森林使用更暗的草色，原版最接近的是深色森林着色器。
			case "twilightforest:spooky_forest" -> "dark_forest";
			default -> value;
		};
	}

	/**
	 * Twilight Forest 扩展了 {@code DamageEffects} 枚举，原版客户端没有 pinch 值。
	 */
	public static String mapDamageEffects(String value) {
		if (value == null) {
			return null;
		}
		if (value.equals("twilightforest:pinch")) {
			return "hurt";
		}
		return value;
	}

	/**
	 * 在生物群系数据中替换原版无法识别的草色修正器、自定义环境粒子与模组音频引用。
	 */
	public static void sanitizeBiomeData(CompoundTag biome) {
		CompoundTag effects = biome.getCompoundOrEmpty("effects");
		if (!effects.isEmpty()) {
			effects.getString("grass_color_modifier").ifPresent(value -> {
				String mapped = mapGrassColorModifier(value);
				if (!mapped.equals(value)) {
					effects.putString("grass_color_modifier", mapped);
				}
			});
		}
		CompoundTag attributes = biome.getCompoundOrEmpty("attributes");
		if (!attributes.isEmpty()) {
			sanitizeEnvironmentAttributes(attributes);
		}
	}

	/**
	 * 维度类型中的 {@code minecraft:audio/background_music} 等属性若直接以字符串引用模组 {@code SoundEvent}，
	 * 原版客户端解码 {@code RegistryFileCodec} 时会因注册表不存在该键而断连；改为内联 {@code {sound_id}} 后
	 * 既通过原版校验，又能正常播放服务器资源包里的自定义音乐。
	 */
	public static void sanitizeDimensionTypeData(CompoundTag dimensionType) {
		CompoundTag attributes = dimensionType.getCompoundOrEmpty("attributes");
		if (!attributes.isEmpty()) {
			sanitizeEnvironmentAttributes(attributes);
		}
	}

	/**
	 * 唱片机曲目中的 {@code sound_event} 同理需要把模组音频字符串引用转为内联 {@code {sound_id}}。
	 */
	public static void sanitizeJukeboxSongData(CompoundTag song) {
		convertModSoundFieldToDirect(song, "sound_event");
	}

	private static void sanitizeEnvironmentAttributes(CompoundTag attributes) {
		Tag ambientParticles = attributes.get("minecraft:visual/ambient_particles");
		if (ambientParticles instanceof ListTag list) {
			for (int i = 0; i < list.size(); i++) {
				Tag entry = list.get(i);
				if (entry instanceof CompoundTag compound) {
					CompoundTag particle = compound.getCompoundOrEmpty("particle");
					particle.getString("type").ifPresent(type -> {
						if (isModId(type)) {
							String mapped = mapAmbientParticleId(type);
							for (String key : new ArrayList<>(particle.keySet())) {
								particle.remove(key);
							}
							particle.putString("type", mapped);
						}
					});
				}
			}
		}
		convertModSoundTagsRecursively(attributes);
	}

	public static String mapAmbientParticleId(String type) {
		if (type == null || !isModId(type)) return type;
		String name = type.substring(type.indexOf(':') + 1);
		return switch (name) {
			case "wandering_firefly", "firefly", "particle_spawner_firefly" -> "minecraft:firefly";
			case "protection" -> "minecraft:glow";
			case "snow", "snow_warning", "extended_snow_warning", "snow_guardian", "ice_beam" -> "minecraft:snowflake";
			case "fallen_leaf" -> "minecraft:cherry_leaves";
			case "large_flame" -> "minecraft:flame";
			case "dim_flame" -> "minecraft:small_flame";
			case "ominous_flame" -> "minecraft:soul_fire_flame";
			default -> "minecraft:enchant";
		};
	}

	private static void convertModSoundTagsRecursively(Tag tag) {
		if (tag instanceof CompoundTag compound) {
			convertModSoundFieldToDirect(compound, "sound");
			convertModSoundFieldToDirect(compound, "sound_event");
			for (String key : new ArrayList<>(compound.keySet())) {
				Tag child = compound.get(key);
				if (child != null) convertModSoundTagsRecursively(child);
			}
		} else if (tag instanceof ListTag list) {
			for (int i = 0; i < list.size(); i++) {
				Tag child = list.get(i);
				if (child != null) convertModSoundTagsRecursively(child);
			}
		}
	}

	private static void convertModSoundFieldToDirect(CompoundTag compound, String key) {
		compound.getString(key).ifPresent(value -> {
			if (isModId(value)) {
				CompoundTag direct = new CompoundTag();
				direct.putString("sound_id", value);
				compound.put(key, direct);
			}
		});
	}

	private static boolean isModId(String id) {
		return id.startsWith("twilightforest:") || id.startsWith("twilight:");
	}

	/**
	 * 伤害类型数据中的 {@code effects} 是枚举序列化名。
	 */
	public static void sanitizeDamageTypeData(CompoundTag damageType) {
		damageType.getString("effects").ifPresent(value -> {
			String mapped = mapDamageEffects(value);
			if (!mapped.equals(value)) {
				damageType.putString("effects", mapped);
			}
		});
	}

	/**
	 * 附魔数据里可能包含 Twilight Forest 自定义的 {@code EnchantmentEntityEffect} 编解码器。
	 * 原版客户端没有这些类型；把自定义效果节点替换成原版合法且无副作用的节点。
	 */
	public static void sanitizeEnchantmentData(Tag tag) {
		if (tag instanceof CompoundTag compound) {
			String type = compound.getStringOr("type", "");
			if (List.of("twilightforest:apply_frosted", "twilightforest:recharge_scepter", "twilightforest:smash_blocks").contains(type)) {
				for (String key : new ArrayList<>(compound.keySet())) {
					compound.remove(key);
				}
				compound.putString("type", "minecraft:all_of");
				compound.put("effects", new ListTag());
				return;
			}
			for (String key : new ArrayList<>(compound.keySet())) {
				Tag child = compound.get(key);
				if (child != null) {
					sanitizeEnchantmentData(child);
				}
			}
		} else if (tag instanceof ListTag list) {
			for (int i = 0; i < list.size(); i++) {
				Tag child = list.get(i);
				if (child != null) {
					sanitizeEnchantmentData(child);
				}
			}
		}
	}

	/**
	 * 把任意 RGB 颜色映射到最近的 {@link BossEvent.BossBarColor}，用于原版 Boss 条。
	 */
	public static BossEvent.BossBarColor mapBossBarColor(int rgb) {
		int r = (rgb >> 16) & 0xFF;
		int g = (rgb >> 8) & 0xFF;
		int b = rgb & 0xFF;
		int[] targets = {0xFF0000, 0xFFFF00, 0x00FF00, 0x00AAFF, 0xFF55CC, 0x9900FF, 0xFFFFFF};
		BossEvent.BossBarColor[] colors = {
			BossEvent.BossBarColor.RED,
			BossEvent.BossBarColor.YELLOW,
			BossEvent.BossBarColor.GREEN,
			BossEvent.BossBarColor.BLUE,
			BossEvent.BossBarColor.PINK,
			BossEvent.BossBarColor.PURPLE,
			BossEvent.BossBarColor.WHITE
		};
		int best = 0;
		long bestDistance = Long.MAX_VALUE;
		for (int i = 0; i < targets.length; i++) {
			int tr = (targets[i] >> 16) & 0xFF;
			int tg = (targets[i] >> 8) & 0xFF;
			int tb = targets[i] & 0xFF;
			long dr = r - tr;
			long dg = g - tg;
			long db = b - tb;
			long distance = dr * dr + dg * dg + db * db;
			if (distance < bestDistance) {
				bestDistance = distance;
				best = i;
			}
		}
		return colors[best];
	}

	/**
	 * 原版客户端只认识 0..3 的稀有度。模组稀有度降到 EPIC，避免物品栈编解码失败。
	 */
	public static int clampRarityId(int id) {
		return Math.max(0, Math.min(id, 3));
	}

	/**
	 * 从物品模型定义中移除原版无法解析的 tint 类型。
	 *
	 * @return 是否仍然至少保留了一个原版 tint 或原本就没有 tint
	 */
	public static boolean sanitizeTints(JsonObject model) {
		if (!model.has("tints") || !model.get("tints").isJsonArray()) {
			return true;
		}
		List<com.google.gson.JsonElement> keep = new ArrayList<>();
		for (com.google.gson.JsonElement element : model.getAsJsonArray("tints")) {
			if (element.isJsonObject()) {
				JsonObject tint = element.getAsJsonObject();
				String type = tint.has("type") ? tint.get("type").getAsString() : "minecraft:constant";
				if (type.startsWith("minecraft:")) {
					keep.add(tint);
				}
			}
		}
		com.google.gson.JsonArray array = new com.google.gson.JsonArray();
		keep.forEach(array::add);
		if (array.isEmpty()) {
			model.remove("tints");
		} else {
			model.add("tints", array);
		}
		return true;
	}
}
