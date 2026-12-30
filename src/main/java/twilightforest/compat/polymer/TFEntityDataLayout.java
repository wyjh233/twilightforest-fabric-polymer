package twilightforest.compat.polymer;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import java.lang.reflect.Modifier;
import java.util.*;

/** 保留对应原版基类的元数据，不依赖猜测的固定协议索引。 */
final class TFEntityDataLayout {
	private static final Map<Class<?>, Set<Integer>> IDS = new java.util.concurrent.ConcurrentHashMap<>();
	private TFEntityDataLayout() {}

	static Set<Integer> ids(Class<? extends Entity> type) {
		return IDS.computeIfAbsent(type, TFEntityDataLayout::read);
	}

	private static Set<Integer> read(Class<?> type) {
		Set<Integer> ids = new HashSet<>();
		try {
			for (Class<?> current = type; current != null; current = current.getSuperclass()) {
				for (var field : current.getDeclaredFields()) {
					if (Modifier.isStatic(field.getModifiers()) && EntityDataAccessor.class.isAssignableFrom(field.getType())) {
						field.setAccessible(true);
						ids.add(((EntityDataAccessor<?>) field.get(null)).id());
					}
				}
			}
		} catch (ReflectiveOperationException e) {throw new IllegalStateException("无法读取原版实体元数据定义：" + type.getName(), e);}
		return Set.copyOf(ids);
	}
}
