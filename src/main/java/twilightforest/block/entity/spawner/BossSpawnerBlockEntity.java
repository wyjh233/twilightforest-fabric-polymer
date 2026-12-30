package twilightforest.block.entity.spawner;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import twilightforest.entity.EnforcedHomePoint;

import java.util.Objects;

public abstract class BossSpawnerBlockEntity<T extends Mob & EnforcedHomePoint> extends BlockEntity {

	protected static final int SHORT_RANGE = 9, LONG_RANGE = 50;

	protected final EntityType<T> entityType;
	protected boolean spawnedBoss = false;

	protected BossSpawnerBlockEntity(BlockEntityType<?> type, EntityType<T> entityType, BlockPos pos, BlockState state) {
		super(type, pos, state);
		this.entityType = entityType;
	}

	public static void tick(Level level, BlockPos pos, BlockState state, BossSpawnerBlockEntity<?> te) {
		if (te.spawnedBoss || !te.anyPlayerInRange(level)) {
			return;
		}
		if (level instanceof ServerLevel serverLevel) {
			if (level.getGameTime() % 4 == 0) {
				serverLevel.sendParticles(te.getSpawnerParticle(), pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, 2, 0.4D, 0.4D, 0.4D, 0.0D);
			}
			if (level.getDifficulty() != Difficulty.PEACEFUL) {
				if (te.spawnMyBoss(serverLevel)) {
					level.destroyBlock(pos, false);
					te.spawnedBoss = true;
				}
			}
		}
	}

	public boolean anyPlayerInRange(Level level) {
		return level.hasNearbyAlivePlayer(this.getBlockPos().getX() + 0.5D, this.getBlockPos().getY() + 0.5D, this.getBlockPos().getZ() + 0.5D, this.getRange());
	}

	protected boolean spawnMyBoss(ServerLevel level) {
		// create creature
		T myCreature = this.makeMyCreature(level);

		BlockPos spawnPos = level.getBlockState(this.getBlockPos().below()).getCollisionShape(level, this.getBlockPos().below()).isEmpty() ? this.getBlockPos().below() : this.getBlockPos();
		myCreature.snapTo(spawnPos, level.getLevel().getRandom().nextFloat() * 360F, 0.0F);
		myCreature.finalizeSpawn(level, level.getCurrentDifficultyAt(spawnPos), EntitySpawnReason.SPAWNER, null);

		// set creature's home to this
		this.initializeCreature(myCreature);

		// spawn it
		return level.addFreshEntity(myCreature);
	}

	public abstract ParticleOptions getSpawnerParticle();

	protected void initializeCreature(T myCreature) {
		myCreature.setRestrictionPoint(GlobalPos.of(myCreature.level().dimension(), this.getBlockPos()));
	}

	protected int getRange() {
		return SHORT_RANGE;
	}

	protected T makeMyCreature(ServerLevel level) {
		return Objects.requireNonNull(this.entityType.create(level, EntitySpawnReason.SPAWNER));
	}
}
