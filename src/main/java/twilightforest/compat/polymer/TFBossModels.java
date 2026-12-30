package twilightforest.compat.polymer;

import com.google.gson.*;
import net.minecraft.world.entity.Entity;
import twilightforest.entity.boss.*;
import java.util.*;

/** 服务端只读取已导出的骨骼数据，不引用客户端模型类。 */
public final class TFBossModels {
	public record Bone(String name, int parent, float[] position, float[] rotation, float[] scale, String model, float geometryScale, float[] transform, int color, boolean fullBright) {}
	public record Model(float scale, float origin, List<Bone> bones) {}
	private static final Map<String, Model> MODELS = new HashMap<>();
	private static JsonObject entities;
	private TFBossModels() {}
	public static void load() {
		entities = Objects.requireNonNull(TFResourcePack.read("assets/twilightforest/polymer_entities/entities.json"));
		JsonArray names = Objects.requireNonNull(TFResourcePack.read("assets/twilightforest/polymer_entities/index.json")).getAsJsonArray("models");
		for (JsonElement modelName : names) {
			String name = modelName.getAsString();
			JsonObject json=TFResourcePack.read("assets/twilightforest/polymer_entities/"+name+".json");
			if (json==null) throw new IllegalStateException("缺少构建生成的模型："+name);
			List<Bone> bones=new ArrayList<>();
			for(JsonElement element:json.getAsJsonArray("bones")) {
				JsonObject b=element.getAsJsonObject();
				bones.add(new Bone(b.get("name").getAsString(),b.get("parent").getAsInt(),vec(b,"position"),vec(b,"rotation"),vec(b,"scale"),
					b.has("model")?b.get("model").getAsString():null,b.has("geometry_scale")?b.get("geometry_scale").getAsFloat():1,
					b.has("transform") ? net.minecraft.util.ExtraCodecs.MATRIX4F.parse(com.mojang.serialization.JsonOps.INSTANCE, b.get("transform")).getOrThrow().get(new float[16]) : null,
					b.has("color") ? b.get("color").getAsInt() : -1, b.has("full_bright") && b.get("full_bright").getAsBoolean()));
			}
			MODELS.put(name,new Model(json.get("scale").getAsFloat(),json.get("origin").getAsFloat(),List.copyOf(bones)));
		}
	}
	private static float[] vec(JsonObject json,String key) {JsonArray a=json.getAsJsonArray(key);return new float[]{a.get(0).getAsFloat(),a.get(1).getAsFloat(),a.get(2).getAsFloat()};}
	public static Model get(String name) {return Objects.requireNonNull(MODELS.get(name),"模型尚未加载："+name);}
	public static boolean has(String name) {return MODELS.containsKey(name);}
	public static String mode(String entity) {return entities.has(entity) ? entities.getAsJsonObject(entity).get("mode").getAsString() : "missing";}
	public static String key(Entity entity) {
		if(entity instanceof Naga naga)return naga.isDazed()?"naga_dazed":naga.isCharging()||naga.isStunlessCharging()||naga.deathTime>0?"naga_charging":"naga";
		if(entity instanceof NagaSegment)return "naga_segment";
		if(entity instanceof twilightforest.entity.SpikeBlock)return "chain_block";
		if(entity instanceof Hydra)return "hydra";
		if(entity instanceof HydraHead)return "hydra_head";
		if(entity instanceof HydraNeck)return "hydra_neck";
		if(entity instanceof HydraMortar mortar)return mortar.fuse < 80 && (mortar.fuse / 5) % 2 == 0 ? "hydra_mortar_flash" : "hydra_mortar";
		if(entity instanceof Lich)return "lich";
		if(entity instanceof Minoshroom)return "minoshroom";
		if(entity instanceof KnightPhantom)return "knight_phantom";
		if(entity instanceof UrGhast ghast)return ghast.isCharging()||ghast.getAttackStatus()==2||ghast.deathTime>0?"ur_ghast_fire":ghast.getAttackStatus()==1?"ur_ghast_open":"ur_ghast";
		if(entity instanceof AlphaYeti)return "alpha_yeti";
		if(entity instanceof SnowQueen)return "snow_queen";
		if(entity instanceof twilightforest.entity.passive.QuestRam)return "quest_ram";
		// 部件继承父实体的注册类型；只有显式的部件模型可以进入渲染目录。
		if (entity instanceof twilightforest.entity.TFPart<?>) return null;
		var id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
		if (id != null && entities != null && entities.has(id.getPath())) {
			JsonObject entry = entities.getAsJsonObject(id.getPath());
			if (entry.get("mode").getAsString().equals("geometry")) {
				boolean baby = entity instanceof net.minecraft.world.entity.LivingEntity mob && mob.isBaby();
				String texture = texture(entity, id.getPath());
				if (texture != null) return textureModel(entry, texture, baby);
				return entry.get(baby && entry.has("baby_model") ? "baby_model" : "model").getAsString();
			}
		}
		return null;
	}
	static String textureModel(JsonObject entry, String texture, boolean baby) {
		String atlasId = texture.replace(":textures/", ":").replace(".png", "");
		JsonObject variants = entry.getAsJsonObject(baby && entry.has("baby_textures") ? "baby_textures" : "textures");
		return Objects.requireNonNull(variants.get(atlasId), "实体纹理尚未转换：" + texture).getAsString();
	}

	private static String texture(Entity entity, String id) {
		return switch (id) {
			case "tiny_bird" -> ((twilightforest.entity.passive.TinyBird) entity).getVariant().value().texture().toString();
			case "dwarf_rabbit" -> ((twilightforest.entity.passive.DwarfRabbit) entity).getVariant().value().texture().toString();
			case "hostile_wolf" -> ((twilightforest.entity.monster.HostileWolf) entity).getTexture().toString();
			case "helmet_crab" -> "twilightforest:entity/helmetcrab" + (((twilightforest.entity.monster.HelmetCrab) entity).isBlue() ? "blue" : "");
			case "carminite_ghastguard", "carminite_ghastling" -> {
				var ghast = (twilightforest.entity.monster.CarminiteGhastguard) entity;
				yield "twilightforest:entity/towerghast" + (ghast.isCharging() || ghast.getAttackStatus() == 2 || ghast.deathTime > 0 ? "_fire" : ghast.getAttackStatus() == 1 ? "_openeyes" : "");
			}
			default -> null;
		};
	}

	static String layer(Entity entity, String name) {
		return entity instanceof net.minecraft.world.entity.LivingEntity living && living.isBaby() && MODELS.containsKey(name + "_baby") ? name + "_baby" : name;
	}
	public static boolean custom(Entity entity) {return key(entity)!=null;}
}
