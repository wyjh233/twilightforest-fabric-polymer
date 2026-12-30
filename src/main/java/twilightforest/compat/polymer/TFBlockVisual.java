package twilightforest.compat.polymer;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.BlockBoundAttachment;
import eu.pb4.polymer.virtualentity.api.attachment.HolderAttachment;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Brightness;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import twilightforest.block.ClimbableHollowLogBlock;
import twilightforest.block.GiantBlock;
import twilightforest.block.HorizontalHollowLogBlock;
import twilightforest.block.TFPortalBlock;
import twilightforest.enums.HollowLogVariants;
import twilightforest.init.TFBlocks;
import twilightforest.init.TFSounds;
import twilightforest.util.ColorUtil;
import twilightforest.util.SimplexNoiseHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 复杂方块直接展示原始模型，由 Polymer 管理区块跟踪、活塞移动和卸载。 */
final class TFBlockVisual extends ElementHolder {
	private static final int FOLIAGE_EVERGREEN = 0xFF619961;
	private final ItemDisplayElement display = new ItemDisplayElement();

	TFBlockVisual() {
		this.display.setItemDisplayContext(ItemDisplayContext.FIXED);
		this.display.setTransformation(new Matrix4f().rotateY((float) Math.PI));
		this.display.setViewRange(1);
		this.addElement(this.display);
	}

	@Override protected void onAttachmentSet(HolderAttachment attachment, HolderAttachment oldAttachment) {
		if (attachment instanceof BlockBoundAttachment block) this.update(block.getBlockState());
	}

	@Override public void notifyUpdate(HolderAttachment.UpdateType type) {
		if (type == BlockBoundAttachment.BLOCK_STATE_UPDATE) this.update(BlockBoundAttachment.get(this).getBlockState());
	}

	private void update(BlockState state) {
		BlockBoundAttachment attachment = BlockBoundAttachment.get(this);
		if (attachment == null) return;
		BlockPos pos = attachment.getBlockPos();
		// LevelChunk 构造期间尚未发布到区块缓存；只读取附件持有的数据，避免再次加载自身。
		var biome = attachment.getChunk().getNoiseBiome(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2).value();
		this.display.setBrightness(state.getBlock() instanceof TFPortalBlock ? Brightness.FULL_BRIGHT : null);
		this.display.setItem(stack(pos, state, biome));
		this.display.tick();
	}

	@Override protected void onTick() {
		if (this.getWatchingPlayers().isEmpty()) return;
		BlockBoundAttachment attachment = BlockBoundAttachment.get(this);
		if (attachment == null) return;
		BlockState state = attachment.getBlockState();
		if (!(state.getBlock() instanceof TFPortalBlock)) return;
		ServerLevel world = attachment.getWorld();
		var rand = world.getRandom();
		if (world.getGameTime() % 4 != 0) return;
		boolean oneWay = state.getValue(TFPortalBlock.DISALLOW_RETURN);
		if (oneWay && rand.nextInt(5) != 0) return;
		BlockPos pos = attachment.getBlockPos();
		if (rand.nextInt(50) == 0) {
			world.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
				TFSounds.PORTAL_WHOOSH.value(), SoundSource.BLOCKS, 0.5F, rand.nextFloat() * 0.4F + 0.8F);
		}
		world.sendParticles(ParticleTypes.PORTAL,
			pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5,
			2, 0.4, 0.15, 0.4, 0.25);
	}

	static ItemStack stack(ServerLevel world, BlockPos pos, BlockState state) {
		return stack(pos, state, world.getBiome(pos).value());
	}

	static ItemStack stack(BlockPos pos, BlockState state, Biome biome) {
		if (state.getBlock() instanceof GiantBlock) {
			String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
			int subIndex = GiantBlock.packCoords(pos.getX() & 3, pos.getY() & 3, pos.getZ() & 3);
			ItemStack item = new ItemStack(Items.PAPER);
			item.set(DataComponents.ITEM_MODEL, Identifier.parse("twilightforest:polymer/giant/" + path));
			item.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float) subIndex), List.of(), List.of(), tintColors(pos, state, biome)));
			return item;
		}
		var model = TFBlockOverlay.INSTANCE.displayModel(state);
		if (model == null) return ItemStack.EMPTY;
		Random random = new Random(Mth.getSeed(pos));
		List<Float> choices = new ArrayList<>();
		for (var group : model.models()) {
			int weight = group.stream().mapToInt(TFBlockModelParser.ModelRef::weight).sum();
			choices.add((float) random.nextInt(weight));
		}
		ItemStack item = new ItemStack(Items.PAPER);
		item.set(DataComponents.ITEM_MODEL, Identifier.parse(model.itemModel()));
		item.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(choices, List.of(), List.of(), tintColors(pos, state, biome)));
		return item;
	}

	/** 严格复现 {@code ColorHandler} 的四通道方块着色规则，避免误染非着色材质与空心原木本体。 */
	static List<Integer> tintColors(BlockPos pos, BlockState state, Biome biome) {
		Block block = state.getBlock();
		int grass = 0xFF000000 | biome.getGrassColor(pos.getX(), pos.getZ());
		int foliage = 0xFF000000 | biome.getFoliageColor();

		if (block instanceof HorizontalHollowLogBlock) {
			return List.of(-1, grass, -1, -1);
		}
		if (block instanceof ClimbableHollowLogBlock) {
			int vineTint = state.getValue(ClimbableHollowLogBlock.VARIANT) == HollowLogVariants.Climbable.VINE ? foliage : -1;
			return List.of(-1, vineTint, -1, -1);
		}

		int t0 = primaryTint(pos, state, block, grass, foliage);
		return List.of(t0, -1, -1, -1);
	}

	private static int primaryTint(BlockPos pos, BlockState state, Block block, int grass, int foliage) {
		if (block == TFBlocks.AURORA_BLOCK.value()) {
			return auroraColor(pos);
		}
		if (block == TFBlocks.AURORA_PILLAR.value() || block == TFBlocks.AURORA_SLAB.value() || block == TFBlocks.AURORALIZED_GLASS.value()) {
			int normal = auroraColor(pos);
			float[] hsb = ColorUtil.rgbToHSV((normal >> 16) & 255, (normal >> 8) & 255, normal & 255);
			return 0xFF000000 | ColorUtil.hsvToRGB(hsb[0], hsb[1] * 0.5f, Math.min(hsb[2] + 0.4f, 0.9f));
		}
		if (block == TFBlocks.HUGE_LILY_PAD.value()) return 0xFF000000 | 7455580;
		if (block == TFBlocks.TIME_LEAVES.value()) return fadeLeaf(pos, 16, 16, 16, 106, 156, 23, 251, 108, 27);
		if (block == TFBlocks.TRANSFORMATION_LEAVES.value()) return fadeLeaf(pos, 27, 63, 39, 108, 204, 234, 96, 107, 121);
		if (block == TFBlocks.MINING_LEAVES.value()) return fadeLeaf(pos, 31, 33, 32, 252, 241, 68, 237, 172, 9);
		if (block == TFBlocks.SORTING_LEAVES.value()) return fadeLeaf(pos, 63, 63, 63, 54, 76, 3, 168, 199, 43);
		if (block == TFBlocks.RAINBOW_OAK_LEAVES.value()) {
			int r = triangleWave(pos.getX() * 32 + pos.getY() * 16);
			int g = triangleWave(pos.getY() * 32 + pos.getZ() * 16) ^ 255;
			int b = triangleWave(pos.getX() * 16 + pos.getZ() * 32);
			return 0xFF000000 | (r << 16) | (g << 8) | b;
		}
		if (block == TFBlocks.CANOPY_LEAVES.value()) return 0xFF000000 | (((foliage & 0xFEFEFE) + 0x469A66) / 2);
		if (block == TFBlocks.MANGROVE_LEAVES.value()) return 0xFF000000 | (((foliage & 0xFEFEFE) + 0xC0E694) / 2);
		if (block == TFBlocks.BEANSTALK_LEAVES.value() || block == TFBlocks.THORN_LEAVES.value()) return FOLIAGE_EVERGREEN;
		if (block == TFBlocks.TOWERWOOD.value() || block == TFBlocks.CRACKED_TOWERWOOD.value()
			|| block == TFBlocks.INFESTED_TOWERWOOD.value() || block == TFBlocks.MOSSY_TOWERWOOD.value()) {
			float f = SimplexNoiseHelper.rippleFractalNoise(2, 32.0f, pos, 0.4f, 1.0f, 2.0f);
			return 0xFF000000 | ColorUtil.hsvToRGB(0.1f, 1.0f - f, (f + 2.0f) / 3.0f);
		}
		if (block == TFBlocks.PINK_CASTLE_RUNE_BRICK.value() || block == TFBlocks.PINK_CASTLE_DOOR.value()) return 0xFFFF00FF;
		if (block == TFBlocks.BLUE_CASTLE_RUNE_BRICK.value() || block == TFBlocks.BLUE_CASTLE_DOOR.value()) return 0xFF00FFFF;
		if (block == TFBlocks.YELLOW_CASTLE_RUNE_BRICK.value() || block == TFBlocks.YELLOW_CASTLE_DOOR.value()) return 0xFFFFFF00;
		if (block == TFBlocks.VIOLET_CASTLE_RUNE_BRICK.value() || block == TFBlocks.VIOLET_CASTLE_DOOR.value()) return 0xFF4B0082;
		if (block == TFBlocks.VIOLET_FORCE_FIELD.value()) return 0xFF5C1074;
		if (block == TFBlocks.PINK_FORCE_FIELD.value()) return 0xFFFA057E;
		if (block == TFBlocks.ORANGE_FORCE_FIELD.value()) return 0xFFFF5B02;
		if (block == TFBlocks.GREEN_FORCE_FIELD.value()) return 0xFF89E701;
		if (block == TFBlocks.BLUE_FORCE_FIELD.value()) return 0xFF0DDEFF;
		if (block == TFBlocks.SMOKER.value() || block == TFBlocks.FIRE_JET.value()
			|| block == TFBlocks.FIDDLEHEAD.value() || block == TFBlocks.POTTED_FIDDLEHEAD.value()) return grass;
		if (block == TFBlocks.TWILIGHT_PORTAL_MINIATURE_STRUCTURE.value() || block == TFBlocks.NAGA_COURTYARD_MINIATURE_STRUCTURE.value()
			|| block == TFBlocks.FALLEN_LEAVES.value() || block == TFBlocks.GIANT_LEAVES.value()
			|| block instanceof LeavesBlock) return foliage;
		return -1;
	}

	private static int auroraColor(BlockPos pos) {
		float hue = SimplexNoiseHelper.rippleFractalNoise(2, 128.0f, pos.above(128), 0.37f, 0.67f, 1.5f);
		return 0xFF000000 | ColorUtil.hsvToRGB(hue, 1.0f, 1.0f);
	}

	private static int fadeLeaf(BlockPos pos, int sx, int sy, int sz, int r1, int g1, int b1, int r2, int g2, int b2) {
		int fade = triangleWave(pos.getX() * sx + pos.getY() * sy + pos.getZ() * sz);
		float spring = (255 - fade) / 255.0f;
		float fall = fade / 255.0f;
		int r = (int) (spring * r1 + fall * r2);
		int g = (int) (spring * g1 + fall * g2);
		int b = (int) (spring * b1 + fall * b2);
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	private static int triangleWave(int value) {
		if ((value & 256) != 0) value = 255 - (value & 255);
		return value & 255;
	}
}
