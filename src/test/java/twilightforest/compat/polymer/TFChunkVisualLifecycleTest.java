package twilightforest.compat.polymer;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TFChunkVisualLifecycleTest {
	private record Call(String owner, String name, String descriptor) {}

	@Test void constructionAndAttachmentCannotReloadTheUnpublishedWorldChunk() throws Exception {
		for (Class<?> type : List.of(TFBlockVisual.class, TFSpecialBlockVisual.class, TFExtraBlockVisual.class)) {
			String owner = type.getName().replace('.', '/');
			Map<String, List<Call>> calls = new HashMap<>();
			try (var stream = type.getResourceAsStream(type.getSimpleName() + ".class")) {
				assertNotNull(stream);
				new ClassReader(stream).accept(new ClassVisitor(Opcodes.ASM9) {
					@Override public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
						List<Call> method = new ArrayList<>(); calls.put(name + descriptor, method);
						return new MethodVisitor(Opcodes.ASM9) {
							@Override public void visitMethodInsn(int opcode, String target, String name, String descriptor, boolean isInterface) {
								method.add(new Call(target, name, descriptor));
							}
						};
					}
				}, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			}
			Deque<String> pending = new ArrayDeque<>();
			for (String method : calls.keySet()) if (method.startsWith("<init>(") || method.startsWith("onAttachmentSet(")) pending.add(method);
			Set<String> visited = new HashSet<>();
			while (!pending.isEmpty()) {
				String method = pending.removeFirst();
				if (!visited.add(method)) continue;
				for (Call call : calls.getOrDefault(method, List.of())) {
					boolean liveWorld = Set.of("net/minecraft/server/level/ServerLevel", "net/minecraft/world/level/Level").contains(call.owner());
					assertFalse(liveWorld && Set.of("getBiome", "getBlockEntity", "getChunk", "getChunkAt", "getBlockState").contains(call.name()),
						type.getName() + " 初始化会反向加载区块：" + method + " -> " + call);
					if (call.owner().equals(owner)) pending.add(call.name() + call.descriptor());
				}
			}
		}
	}
}
