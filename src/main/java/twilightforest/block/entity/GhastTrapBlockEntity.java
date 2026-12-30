package twilightforest.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import twilightforest.block.GhastTrapBlock;
import twilightforest.entity.boss.UrGhast;
import twilightforest.entity.monster.CarminiteGhastling;
import twilightforest.init.TFBlockEntities;
import twilightforest.init.TFParticleType;
import twilightforest.init.TFSounds;

import java.util.ArrayList;
import java.util.List;

public class GhastTrapBlockEntity extends BlockEntity {

	private final List<CarminiteGhastling> dyingGhasts = new ArrayList<>();
	private final RandomSource rand = RandomSource.create();
	private int counter = 0;

	public GhastTrapBlockEntity(BlockPos pos, BlockState state) {
		super(TFBlockEntities.GHAST_TRAP.value(), pos, state);
	}

	public static void tick(Level level, BlockPos pos, BlockState state, GhastTrapBlockEntity te) {
		if (!level.isDebug()) {
			if (state.getValue(GhastTrapBlock.ACTIVE))
				te.tickActive(level, pos, state, te);
			else
				te.tickInactive(level, pos, state, te);
		}
	}

	private void tickInactive(Level level, BlockPos pos, BlockState state, GhastTrapBlockEntity te) {
		// check to see if there are any dying mini ghasts within our scan range
		AABB aabb = new AABB(pos).inflate(10D, 16D, 10D);
		List<CarminiteGhastling> nearbyGhasts = level.getEntitiesOfClass(CarminiteGhastling.class, aabb);

		for (CarminiteGhastling ghast : nearbyGhasts) {
			if (ghast.deathTime > 0) {
				te.makeParticlesTo(level, ghast.getEyePosition());
				if (!te.dyingGhasts.contains(ghast))
					te.dyingGhasts.add(ghast);
			}
		}

		// display charge level, up to 3
		int chargeLevel = Math.min(3, te.dyingGhasts.size());
		te.counter++;

		if (level instanceof ServerLevel serverLevel) {
			// occasionally make a redstone line to a mini ghast
			if (te.counter % 20 == 0 && !nearbyGhasts.isEmpty()) {
				te.makeParticlesTo(serverLevel, nearbyGhasts.get(te.rand.nextInt(nearbyGhasts.size())).getEyePosition());
			}
			if (chargeLevel >= 1 && te.counter % 10 == 0) {
				serverLevel.sendParticles(TFParticleType.GHAST_TRAP.value(), pos.getX() + 0.5D, pos.getY() + 1.1D, pos.getZ() + 0.5D, 4, 0.35D, 0.15D, 0.35D, 0.0D);
				level.playSound(null, pos, TFSounds.GHAST_TRAP_AMBIENT.value(), SoundSource.BLOCKS, 1.0F, 1.0F);
			}
			if (chargeLevel >= 2 && te.counter % 4 == 0) {
				serverLevel.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 2, 0.3, 0.05, 0.3, 0.02);
				if (te.counter % 12 == 0) {
					level.playSound(null, pos, TFSounds.GHAST_TRAP_AMBIENT.value(), SoundSource.BLOCKS, 1.2F, 0.8F);
				}
			}
			if (chargeLevel == 3 && te.counter % 4 == 0) {
				serverLevel.sendParticles(ParticleTypes.LARGE_SMOKE, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 2, 0.3, 0.1, 0.3, 0.03);
				if (te.counter % 8 == 0) {
					level.playSound(null, pos, TFSounds.GHAST_TRAP_AMBIENT.value(), SoundSource.BLOCKS, 1.5F, 2.0F);
				}
			}
		}
	}

	private void makeParticlesTo(Level level, Vec3 to) {
		if (!(level instanceof ServerLevel serverLevel)) return;
		Vec3 top = Vec3.atBottomCenterOf(this.getBlockPos().above());
		for (int i = 1; i <= 5; i++) {
			double t = i / 6.0;
			serverLevel.sendParticles(TFParticleType.GHAST_TRAP.value(),
				top.x + (to.x - top.x) * t, top.y + (to.y - top.y) * t, top.z + (to.z - top.z) * t,
				1, 0.05D, 0.05D, 0.05D, 0.0D);
		}
	}

	public boolean isCharged() {
		return this.dyingGhasts.size() >= 3;
	}

	@Override
	public boolean triggerEvent(int event, int payload) {
		if (event == GhastTrapBlock.ACTIVATE_EVENT) {
			this.counter = 0;
			this.dyingGhasts.clear();
			return true;
		}
		if (event == GhastTrapBlock.DEACTIVATE_EVENT) {
			this.counter = 0;
			return true;
		}
		return false;
	}

	private void tickActive(Level level, BlockPos pos, BlockState state, GhastTrapBlockEntity te) {
		++te.counter;

		if (level instanceof ServerLevel serverLevel) {
			// 服务端广播激活光束粒子与音效
			if (te.counter > 100 && te.counter % 4 == 0) {
				serverLevel.sendParticles(TFParticleType.HUGE_SMOKE.value(), pos.getX() + 0.5, pos.getY() + 0.95, pos.getZ() + 0.5, 2, 0.1, 0.25, 0.1, 0.05);
			} else if (te.counter < 100 && te.counter % 2 == 0) {
				double x = pos.getX() + 0.5D;
				double y = pos.getY() + 1.0D;
				double z = pos.getZ() + 0.5D;
				for (int step = 1; step <= 4; step++) {
					serverLevel.sendParticles(TFParticleType.GHAST_TRAP.value(), x, y + step * 3.5, z, 3, 1.2, 1.0, 1.2, 0.0);
				}
			}
			if (te.counter == 1) {
				level.playSound(null, pos, TFSounds.GHAST_TRAP_WARMUP.value(), SoundSource.BLOCKS, 1.0F, 4.0F);
			} else if (te.counter == 30 || te.counter == 55) {
				level.playSound(null, pos, TFSounds.GHAST_TRAP_ON.value(), SoundSource.BLOCKS, 1.0F, 4.0F);
			} else if (te.counter == 80) {
				level.playSound(null, pos, TFSounds.GHAST_TRAP_SPINDOWN.value(), SoundSource.BLOCKS, 1.0F, 4.0F);
			}

			// trap nearby ghasts
			AABB aabb = new AABB(Vec3.atCenterOf(pos.above(16)), Vec3.atCenterOf(pos.above(16).offset(1, 1, 1))).inflate(6D, 16D, 6D);
			List<Mob> nearbyGhasts = level.getEntitiesOfClass(Mob.class, aabb, mob -> mob instanceof Ghast || mob instanceof UrGhast);

			for (Mob ghast : nearbyGhasts) {
				//stop boss tantrum
				if (ghast instanceof UrGhast urghast) {
					urghast.setInTantrum(false);
					urghast.setInTrap();
					ghast.noPhysics = true; // turn this on so we can pull it in close

					// move boss to this point
					double mx = (ghast.getX() - pos.getX() - 0.5) * -0.1;
					double my = (ghast.getY() - pos.getY() - 2.5) * -0.1;
					double mz = (ghast.getZ() - pos.getZ() - 0.5) * -0.1;
					ghast.setDeltaMovement(mx, my, mz);

					if (te.rand.nextInt(10) == 0) {
						ghast.hurtServer((ServerLevel) level, level.damageSources().generic(), 7);
						urghast.resetDamageUntilNextPhase();
					}

				} else {
					// move ghasts to this point
					double mx = (ghast.getX() - pos.getX() - 0.5) * -0.1;
					double my = (ghast.getY() - pos.getY() - 1.5) * -0.1;
					double mz = (ghast.getZ() - pos.getZ() - 0.5) * -0.1;
					ghast.setDeltaMovement(mx, my, mz);

					if (te.rand.nextInt(10) == 0) {
						ghast.hurtServer((ServerLevel) level, level.damageSources().generic(), 10);
					}
				}

			}

			if (te.counter >= 120) {
				level.setBlockAndUpdate(pos, state.setValue(GhastTrapBlock.ACTIVE, false));
				level.blockEvent(pos, state.getBlock(), GhastTrapBlock.DEACTIVATE_EVENT, 0);
			}
		}
	}
}
