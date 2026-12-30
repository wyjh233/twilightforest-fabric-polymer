package twilightforest.compat.polymer;

import com.google.gson.*;
import net.minecraft.core.RegistrySynchronization.PackedRegistryEntry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TFCompatibilityTest {
	@Test void networkingMixinMatchesTheActualMinecraftMethod() throws Exception {
		assertNotNull(net.minecraft.server.network.ServerCommonPacketListenerImpl.class.getDeclaredMethod(
			"send", net.minecraft.network.protocol.Packet.class, io.netty.channel.ChannelFutureListener.class));
		assertNotNull(Class.forName("twilightforest.compat.polymer.TFPolymer", false, getClass().getClassLoader()));
	}

	@Test void menuSlotsAreBijectiveAndControlsNeverExposeInventory() {
		Set<Integer> used = new HashSet<>();
		for (int server = 0; server < 56; server++) {
			int client = TFMenuLayout.clientSlot(server);
			assertTrue(used.add(client)); assertEquals(server, TFMenuLayout.serverSlot(client));
			assertEquals(-1, TFMenuLayout.operation(client));
		}
		for (int i = 0; i < 6; i++) {
			assertEquals(-1, TFMenuLayout.serverSlot(TFMenuLayout.BUTTONS[i]));
			assertEquals(i, TFMenuLayout.operation(TFMenuLayout.BUTTONS[i]));
		}
		assertEquals(-1, TFMenuLayout.serverSlot(-999)); assertEquals(-1, TFMenuLayout.serverSlot(90));
	}

	@Test void variantsPreserveDirectionRotationAndWeights() {
		JsonObject json = JsonParser.parseString("""
			{"variants":{"facing=north":{"model":"test:north","y":90,"uvlock":true},
			"facing=south":[{"model":"test:south","weight":3},{"model":"test:other"}]}}
			""").getAsJsonObject();
		var north = TFBlockModelParser.parse(json, Map.of("facing", "north"));
		assertEquals("test:north", north.getFirst().getFirst().model());
		assertEquals(90, north.getFirst().getFirst().y()); assertTrue(north.getFirst().getFirst().uvLock());
		var south = TFBlockModelParser.parse(json, Map.of("facing", "south"));
		assertEquals(2, south.getFirst().size()); assertEquals(3, south.getFirst().getFirst().weight());
	}

	@Test void multipartCombinesOnlyMatchingParts() {
		JsonObject json = JsonParser.parseString("""
			{"multipart":[{"apply":{"model":"test:center"}},
			{"when":{"OR":[{"north":"true"},{"east":"true"}]},"apply":{"model":"test:side"}},
			{"when":{"AND":[{"north":"false"},{"axis":"x|z"}]},"apply":{"model":"test:axis"}}]}
			""").getAsJsonObject();
		assertEquals(2, TFBlockModelParser.parse(json, Map.of("north","true","east","false","axis","x")).size());
		assertEquals("test:axis", TFBlockModelParser.parse(json, Map.of("north","false","east","false","axis","z")).get(1).getFirst().model());
	}

	@Test void compositeLayersAreCombinedInsteadOfRandomlySelected() {
		JsonObject json = JsonParser.parseString("""
			{"variants":{"":{"fabric:type":"fabric:composite","models":[
			{"model":"test:bush"},[{"model":"test:snow","weight":2},{"model":"test:ice"}]]}}}
			""").getAsJsonObject();
		var layers = TFBlockModelParser.parse(json, Map.of());
		assertEquals(2, layers.size());
		assertEquals("test:bush", layers.getFirst().getFirst().model());
		assertEquals(2, layers.get(1).size());
		assertEquals(2, layers.get(1).getFirst().weight());
	}

	@Test void shippedBlockVariantsSupportEveryInlineModelType() throws Exception {
		int count = 0;
		for (String root : List.of("src/main/resources", "src/generated/resources")) {
			Path dir = Path.of(root, "assets/twilightforest/blockstates");
			if (!Files.exists(dir)) continue;
			try (var paths = Files.walk(dir)) {
				for (Path path : paths.filter(p -> p.toString().endsWith(".json")).toList()) {
					JsonObject definition = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
					List<Map<String, String>> states = new ArrayList<>();
					if (definition.has("variants")) for (String variant : definition.getAsJsonObject("variants").keySet()) {
						Map<String, String> state = new HashMap<>();
						if (!variant.isEmpty()) for (String property : variant.split(",")) {
							String[] parts = property.split("=", 2);
							state.put(parts[0], parts[1].split("\\|", 2)[0]);
						}
						states.add(state);
					}
					states.add(Map.of("west", "true", "east", "true", "north", "true", "south", "true", "up", "true", "down", "true"));
					states.add(Map.of());
					for (var state : states) assertDoesNotThrow(() -> TFBlockModelParser.parse(definition, state,
						inline -> TFResourcePack.inlineBlock(path.getFileName().toString().replace(".json", ""), inline, state)), path.toString());
					count++;
				}
			}
		}
		assertTrue(count > 400);
	}

	@Test void allShippedItemModelsConvertWithoutCustomClientCodecs() throws Exception {
		int count = 0;
		for (String root : List.of("src/main/resources", "src/generated/resources")) {
			Path dir = Path.of(root, "assets/twilightforest/items");
			if (!Files.exists(dir)) continue;
			try (var paths = Files.walk(dir)) {
				for (Path path : paths.filter(p -> p.toString().endsWith(".json")).toList()) {
					JsonObject model = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("model");
					assertVanilla(TFResourcePack.vanillaItem(model), path.toString()); count++;
				}
			}
		}
		assertTrue(count > 200, "应覆盖实际发布的所有物品模型");
	}

	private static void assertVanilla(JsonElement element, String path) {
		if (element.isJsonObject()) for (var entry : element.getAsJsonObject().entrySet()) {
			if (Set.of("type", "property").contains(entry.getKey()) && entry.getValue().isJsonPrimitive())
				assertFalse(entry.getValue().getAsString().startsWith("twilightforest:"), path + ":" + entry);
			assertVanilla(entry.getValue(), path);
		} else if (element.isJsonArray()) for (JsonElement child : element.getAsJsonArray()) assertVanilla(child, path);
	}

	@Test void registryConversionLeavesServerDataUnchanged() {
		CompoundTag biome = new CompoundTag(); CompoundTag effects = new CompoundTag();
		effects.putString("grass_color_modifier", "twilightforest:dark_forest"); biome.put("effects", effects);
		var packet = new ClientboundRegistryDataPacket(Registries.BIOME,
			List.of(new PackedRegistryEntry(Identifier.parse("twilightforest:dark_forest"), Optional.of(biome))));
		var converted = (ClientboundRegistryDataPacket) TFVanillaNetworking.registryPacket(packet);
		var output = (CompoundTag) converted.entries().getFirst().data().orElseThrow();
		assertEquals("dark_forest", output.getCompoundOrEmpty("effects").getStringOr("grass_color_modifier", ""));
		assertEquals("twilightforest:dark_forest", effects.getStringOr("grass_color_modifier", ""));
		CompoundTag damage = new CompoundTag(); damage.putString("effects", "twilightforest:pinch");
		TFDynamicDataTransforms.sanitizeDamageTypeData(damage); assertEquals("hurt", damage.getStringOr("effects", ""));
	}
}
