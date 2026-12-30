package twilightforest.compat.polymer;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.boat.ChestBoat;

/** 只有需要客户端原生操作的实体使用同类载体，其余外观由原模型绘制。 */
public final class TFEntityMappings {
	private TFEntityMappings() {}

	public static EntityType<?> map(Entity entity) {
		if (entity.getType() == EntityTypes.PALE_OAK_BOAT || entity.getType() == EntityTypes.PALE_OAK_CHEST_BOAT) return entity.getType();
		if (entity instanceof ChestBoat) return EntityTypes.PALE_OAK_CHEST_BOAT;
		if (entity instanceof AbstractBoat) return EntityTypes.PALE_OAK_BOAT;
		if (entity instanceof AbstractArrow) return EntityTypes.ARROW;
		if (entity instanceof twilightforest.entity.projectile.IceSnowball) return EntityTypes.SNOWBALL;
		return EntityTypes.ARMOR_STAND;
	}
}
