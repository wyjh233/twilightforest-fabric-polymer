package twilightforest.compat.polymer;

import com.mojang.serialization.Lifecycle;
import io.netty.buffer.Unpooled;
import net.minecraft.core.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.*;

class TFClientTagTest {
	@Test void clientWithoutServerTagCanDecodeResolvedEntries() {
		ResourceKey<Registry<String>> key = ResourceKey.createRegistryKey(Identifier.parse("test:materials"));
		MappedRegistry<String> server = new MappedRegistry<>(key, Lifecycle.stable());
		MappedRegistry<String> client = new MappedRegistry<>(key, Lifecycle.stable());
		ResourceKey<String> iron = ResourceKey.create(key, Identifier.parse("minecraft:iron"));
		Holder<String> serverIron = server.register(iron, "iron", RegistrationInfo.BUILT_IN);
		client.register(iron, "iron", RegistrationInfo.BUILT_IN);
		TagKey<String> tag = TagKey.create(key, Identifier.parse("twilightforest:repair_materials"));
		server.bindTags(Map.of(tag, List.of(serverIron)));
		server.freeze(); client.freeze();
		var original = server.get(tag).orElseThrow();
		var codec = ByteBufCodecs.holderSet(key);
		RegistryFriendlyByteBuf encoded = new RegistryFriendlyByteBuf(Unpooled.buffer(), new RegistryAccess.ImmutableRegistryAccess(List.of(server)));
		RegistryFriendlyByteBuf decoded = new RegistryFriendlyByteBuf(encoded, new RegistryAccess.ImmutableRegistryAccess(List.of(client)));
		try {
			codec.encode(encoded, original);
			assertThrows(NoSuchElementException.class, () -> codec.decode(decoded), "重现原版客户端解码未同步标签时的断线异常");
			encoded.clear();
			codec.encode(encoded, TFClientItemComponents.inline(original));
			HolderSet<String> result = codec.decode(decoded);
			assertTrue(result.unwrapKey().isEmpty());
			assertEquals(List.of("iron"), result.stream().map(Holder::value).toList());
			assertEquals(0, decoded.readableBytes());
			assertEquals(tag, original.unwrapKey().orElseThrow());
			assertEquals(List.of("iron"), original.stream().map(Holder::value).toList());
		} finally {encoded.release();}
	}
}
