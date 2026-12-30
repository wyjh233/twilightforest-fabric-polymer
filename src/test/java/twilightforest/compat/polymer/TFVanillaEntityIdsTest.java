package twilightforest.compat.polymer;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TFVanillaEntityIdsTest {
	@Test void hidingVanillaBoatTypesReproducesSpiderBeingReadAsSpawnerMinecart() {
		var expected = TFResourcePack.read("assets/twilightforest/polymer_entities/vanilla_entity_ids.json");
		assertTrue(expected.size() > 100);
		Map<String, Integer> ids = new HashMap<>();
		for (var entry : expected.entrySet()) ids.put(entry.getKey(), entry.getValue().getAsInt());
		assertDoesNotThrow(() -> TFVanillaEntityIds.validate(expected, ids::get));
		Set<String> hidden = Set.of("minecraft:pale_oak_boat", "minecraft:pale_oak_chest_boat");
		List<String> order = ids.keySet().stream().sorted(Comparator.comparingInt(ids::get)).toList();
		List<String> reordered = new ArrayList<>(order.stream().filter(id -> !hidden.contains(id)).toList());
		reordered.addAll(order.stream().filter(hidden::contains).toList());
		Map<String, Integer> corrupted = new HashMap<>();
		for (int i = 0; i < reordered.size(); i++) corrupted.put(reordered.get(i), i);
		assertEquals(ids.get("minecraft:spawner_minecart"), corrupted.get("minecraft:spider"));
		assertThrows(IllegalStateException.class, () -> TFVanillaEntityIds.validate(expected, corrupted::get));
	}
}
