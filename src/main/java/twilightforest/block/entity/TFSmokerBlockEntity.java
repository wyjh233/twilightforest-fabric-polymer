package twilightforest.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import twilightforest.block.EncasedSmokerBlock;
import twilightforest.init.TFBlockEntities;
import twilightforest.init.TFBlocks;
import twilightforest.init.TFParticleType;

public class TFSmokerBlockEntity extends BlockEntity {

	private long counter = 0;

	public TFSmokerBlockEntity(BlockPos pos, BlockState state) {
		super(TFBlockEntities.SMOKER.value(), pos, state);
	}

	public static void tick(Level level, BlockPos pos, BlockState state, TFSmokerBlockEntity te) {
		if (level instanceof ServerLevel serverLevel && ++te.counter % 6 == 0) {
			if ((state.getBlock() == TFBlocks.ENCASED_SMOKER.value() && state.getValue(EncasedSmokerBlock.ACTIVE))
				|| state.getBlock() == TFBlocks.SMOKER.value()) {
				te.particles(serverLevel, pos, te);
			}
		}
	}

	public void particles(ServerLevel level, BlockPos pos, TFSmokerBlockEntity te) {
		level.sendParticles(TFParticleType.HUGE_SMOKE.value(), pos.getX() + 0.5, pos.getY() + 0.95, pos.getZ() + 0.5,
			1, Math.cos(te.counter / 10.0) * 0.05, 0.25D, Math.sin(te.counter / 10.0) * 0.05, 0.05D
		);
	}
}
