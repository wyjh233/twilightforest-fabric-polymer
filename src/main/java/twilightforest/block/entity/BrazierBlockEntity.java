package twilightforest.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import twilightforest.block.BrazierBlock;
import twilightforest.init.TFBlockEntities;

public class BrazierBlockEntity extends BlockEntity {

	private int tick = 0;

	public BrazierBlockEntity(BlockPos pos, BlockState blockState) {
		super(TFBlockEntities.BRAZIER.value(), pos, blockState);
	}

	public static void tick(Level level, BlockPos pos, BlockState state, BrazierBlockEntity entity) {
		if (level instanceof ServerLevel serverLevel) {
			if (state.getValue(BrazierBlock.LIGHT).isLit() && state.getValue(BrazierBlock.LIGHT).getSmokeRate() > 0) {
				if (entity.tick % state.getValue(BrazierBlock.LIGHT).getSmokeRate() == 0) {
					BlockPos above = pos.above();
					serverLevel.sendParticles(ParticleTypes.SMOKE, above.getX() + level.getRandom().nextFloat() * 0.4F + 0.3F, above.getY() + 0.9F, above.getZ() + level.getRandom().nextFloat() * 0.4F + 0.3F,
						1, 0.0D, 0.05D, 0.0D, 0.01D);
				}
			}
			entity.tick++;
		}
	}
}
