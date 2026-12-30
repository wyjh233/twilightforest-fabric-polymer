package twilightforest.compat.polymer;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.renderer.item.ItemModels;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TFVanillaModelCodecTest {
	@BeforeAll static void registerVanillaModelCodecs() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
		ItemModels.bootstrap();
		net.minecraft.client.color.item.ItemTintSources.bootstrap();
		net.minecraft.client.renderer.special.SpecialModelRenderers.bootstrap();
		net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperties.bootstrap();
		net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperties.bootstrap();
		net.minecraft.client.renderer.item.properties.select.SelectItemModelProperties.bootstrap();
	}

	@Test void actualVanillaClientCodecsReadEveryConvertedItemDefinition() throws Exception {
		int count = 0;
		java.util.List<String> failures = new java.util.ArrayList<>();
		for (String root : List.of("src/main/resources", "src/generated/resources")) {
			Path directory = Path.of(root, "assets/twilightforest/items");
			if (!Files.exists(directory)) continue;
			try (var paths = Files.walk(directory)) {
				for (Path path : paths.filter(file -> file.toString().endsWith(".json")).toList()) {
					JsonObject source = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("model");
					var result = ItemModels.CODEC.parse(JsonOps.INSTANCE, TFResourcePack.vanillaItem(source));
					result.error().ifPresent(error -> failures.add(path + ": " + error.message()));
					count++;
				}
			}
		}
		assertTrue(failures.isEmpty(), () -> String.join("\n", failures));
		assertTrue(count > 200);
	}

	@Test void specialModelsRetainTheirDrawCallsAndNativeMatrixNodes() {
		JsonObject manifest = TFResourcePack.read("assets/twilightforest/polymer_entities/special.json");
		assertTrue(manifest.getAsJsonObject("items").size() > 100);
		assertTrue(manifest.getAsJsonObject("blocks").size() > 80);
		for (var entry : manifest.getAsJsonObject("items").entrySet()) {
			assertTrue(ItemModels.CODEC.parse(JsonOps.INSTANCE, entry.getValue()).isSuccess(), entry.getKey());
		}
		for (String name : List.of("naga_trophy", "hydra_wall_trophy", "firefly", "moonworm", "canopy_chest#left", "canopy_trapped_chest#right", "skull_chest", "keepsake_casket#2")) {
			String scene = manifest.getAsJsonObject("blocks").get(name).getAsString();
			JsonObject model = TFResourcePack.read("assets/twilightforest/polymer_entities/" + scene + ".json");
			assertFalse(model.getAsJsonArray("bones").isEmpty(), name);
			assertTrue(model.getAsJsonArray("bones").get(0).getAsJsonObject().has("transform"), name);
		}
	}
}
