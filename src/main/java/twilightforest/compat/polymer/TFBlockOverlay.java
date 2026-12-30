package twilightforest.compat.polymer;

import com.google.gson.*;
import eu.pb4.polymer.blocks.api.*;
import eu.pb4.polymer.core.api.block.PolymerBlock;
import eu.pb4.polymer.core.api.block.PolymerBlockUtils;
import eu.pb4.polymer.virtualentity.api.BlockWithElementHolder;
import eu.pb4.polymer.virtualentity.api.ElementHolder;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import org.jspecify.annotations.Nullable;
import twilightforest.TFCommon;
import java.util.*;

/** 状态映射一次生成；实现 PolymerTexturedBlock 以避免 BlockExtBlockMapper 将映射状态回退成原版默认方块。 */
public final class TFBlockOverlay implements PolymerTexturedBlock, BlockWithElementHolder {
	public static final TFBlockOverlay INSTANCE = new TFBlockOverlay();
	private final Map<BlockState, BlockState> states = new IdentityHashMap<>();
	private final Map<ModelKey, BlockState> models = new HashMap<>();
	private final Map<BlockState, DisplayModel> displays = new IdentityHashMap<>();
	private final Map<String, Integer> uncovered = new TreeMap<>();
	private BlockState waterWalkSlab;
	private BlockState emptyFullBlock;
	private TFBlockOverlay() {}
	static BlockState waterWalkBlock() { return INSTANCE.waterWalkSlab; }
	private record ModelKey(BlockModelType type, List<List<TFBlockModelParser.ModelRef>> models) {}
	record DisplayModel(String itemModel, List<List<TFBlockModelParser.ModelRef>> models) {}
	DisplayModel displayModel(BlockState state) {return this.displays.get(state);}

	private static final Set<String> PRETINTED_LEAVES = Set.of(
		"time_leaves", "transformation_leaves", "mining_leaves", "sorting_leaves",
		"beanstalk_leaves", "thorn_leaves", "rainbow_oak_leaves"
	);

	public static void registerAll() {
		TFExtraBlockVisual.registerDisplayItems();
		for (Block block : BuiltInRegistries.BLOCK) {
			Identifier id = BuiltInRegistries.BLOCK.getKey(block);
			if (!TFPolymer.owns(id)) continue;
			String path = id.getPath();
			JsonObject definition = TFResourcePack.read("assets/" + id.getNamespace() + "/blockstates/" + path + ".json");
			for (BlockState state : block.getStateDefinition().getPossibleStates()) {
				Map<String, String> properties = new HashMap<>();
				for (Property<?> property : state.getProperties()) properties.put(property.getName(), value(state, property));
				var refs = definition == null ? List.<List<TFBlockModelParser.ModelRef>>of() : TFBlockModelParser.parse(definition, properties,
					inline -> TFResourcePack.inlineBlock(path, inline, properties));
				refs = applyPretintedBlockModels(path, refs);
				BlockState client = null;
				BlockModelType type = modelType(state, path);
				if (TFSpecialBlockVisual.supports(path)) {
					client = requestEmptyBlock(type == null ? BlockModelType.HEAD : type);
				} else if (TFExtraBlockVisual.supports(block, path)) {
					// 烛台、晾晒架与邪恶刷怪笼仍保留对应方块展示模型，同时叠加动态物品/刷怪展示；罐子由 TFExtraBlockVisual 直接渲染罐身与木盖
					if (!(block instanceof twilightforest.block.JarBlock) && !refs.isEmpty() && state.getRenderShape() == RenderShape.MODEL) {
						INSTANCE.displays.put(state, new DisplayModel(TFResourcePack.blockItem(refs), refs));
					}
					if (block instanceof twilightforest.block.SinisterSpawnerBlock && !refs.isEmpty()) {
						client = requestPooledBlock(BlockModelType.LEAVES, refs);
					}
					if (client == null) {
						BlockModelType collision = type != null ? type : modelType(structural(state), path);
						if (collision == null) {
							collision = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()
								? (isClimbable(block) ? BlockModelType.VINES : BlockModelType.TRIPWIRE)
								: BlockModelType.HEAD;
						}
						client = requestEmptyBlock(collision);
					}
				} else if (block instanceof twilightforest.block.TFPortalBlock) {
					// 暮色传送门使用半透明展示模型：可用状态必须零碰撞且不可攀爬（TRIPWIRE），单向封锁状态保持近实心碰撞（FARMLAND）。
					if (!refs.isEmpty()) {
						INSTANCE.displays.put(state, new DisplayModel(TFResourcePack.blockItem(refs), refs));
					}
					boolean oneWay = state.getValue(twilightforest.block.TFPortalBlock.DISALLOW_RETURN);
					BlockModelType portalCollision = oneWay ? BlockModelType.FARMLAND : BlockModelType.TRIPWIRE;
					client = requestEmptyBlock(portalCollision);
					if (client == null) {
						client = requestEmptyBlock(oneWay ? BlockModelType.FULL_BLOCK : BlockModelType.TRIPWIRE_FLAT);
					}
				} else if (block instanceof twilightforest.block.GiantBlock) {
					// 4x4x4 巨型方块按坐标分块 UV 展示；巨型树叶保持非遮挡满格碰撞，避免镂空树叶剔除相邻方块面。
					INSTANCE.displays.put(state, new DisplayModel("twilightforest:polymer/giant/" + path, refs));
					client = requestEmptyBlock(
						block instanceof twilightforest.block.GiantLeavesBlock ? BlockModelType.LEAVES : BlockModelType.FULL_BLOCK);
				} else if (requiresDisplayVisual(state, path) && !refs.isEmpty() && state.getRenderShape() == RenderShape.MODEL) {
					// 动态着色、空心原木、半透明玻璃、高状态数装饰方块与积雪浆果丛走展示实体，同时匹配真实碰撞/遮挡/攀爬特性。
					INSTANCE.displays.put(state, new DisplayModel(TFResourcePack.blockItem(refs), refs));
					BlockModelType collision = type != null ? type : modelType(structural(state), path);
					if (collision == null) {
						collision = defaultEmptyCollision(state, block);
					}
					client = requestEmptyBlock(collision);
				}
				if (client == null && !refs.isEmpty() && type != null) {
					client = requestPooledBlock(type, refs);
					if (client == null && type == BlockModelType.TRIPWIRE) {
						client = requestPooledBlock(BlockModelType.TRIPWIRE_FLAT, refs);
						if (client == null) client = requestPooledBlock(BlockModelType.PLANT, refs);
					}
				}
				if (client == null && !refs.isEmpty() && state.getRenderShape() == RenderShape.MODEL) {
					INSTANCE.displays.put(state, new DisplayModel(TFResourcePack.blockItem(refs), refs));
					BlockModelType collision = type != null ? type : modelType(structural(state), path);
					if (collision == null) {
						collision = defaultEmptyCollision(state, block);
					}
					client = requestEmptyBlock(collision);
				}
				if (client == null && definition != null && definition.has("multipart") && refs.isEmpty()) {
					// 没有任何匹配部件的状态在原 MOD 中本来就不绘制模型。
					client = requestEmptyBlock(type == null ? (isClimbable(block) ? BlockModelType.VINES : BlockModelType.TRIPWIRE) : type);
				}
				if (client == null) {
					client = structural(state);
					INSTANCE.uncovered.merge(id + " (" + block.getClass().getSimpleName() + ")", 1, Integer::sum);
				}
				INSTANCE.states.put(state, client);
			}
			PolymerBlockUtils.registerOverlay(block, INSTANCE);
			BlockWithElementHolder.registerOverlay(block, INSTANCE);
		}
		INSTANCE.waterWalkSlab = PolymerBlockResourceUtils.requestEmpty(BlockModelType.SLAB_BOTTOM_WATERLOGGED);
		TFCommon.LOGGER.info("已映射 {} 个方块状态：{} 个原版模型池条目，{} 个显示模型状态。未完成类型：{}",
			INSTANCE.states.size(), INSTANCE.models.size(), INSTANCE.displays.size(), INSTANCE.uncovered);
	}

	private static BlockState requestEmptyBlock(BlockModelType type) {
		if (type == BlockModelType.FULL_BLOCK) {
			if (INSTANCE.emptyFullBlock == null) {
				// 先触发一次非含水空状态申请，确保 polymer:block/empty 资源已加入资源包。
				PolymerBlockResourceUtils.requestEmpty(BlockModelType.TRIPWIRE);
				// Polymer 0.18.8 的 requestEmpty(FULL_BLOCK) 从列表尾部逆序取值，会拿到
				// black_concrete_slab[type=double,waterlogged=true]，导致空 FULL_BLOCK 载体顶面出现蓝色水面；
				// 改为从队首（NOTE_BLOCK）申请非含水状态绑定 polymer:block/empty。
				INSTANCE.emptyFullBlock = PolymerBlockResourceUtils.requestBlock(
					BlockModelType.FULL_BLOCK,
					PolymerBlockModel.of(Identifier.parse("polymer:block/empty"))
				);
			}
			if (INSTANCE.emptyFullBlock != null) return INSTANCE.emptyFullBlock;
		}
		return PolymerBlockResourceUtils.requestEmpty(type);
	}

	private static BlockModelType defaultEmptyCollision(BlockState state, Block block) {
		if (state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) {
			return isClimbable(block) ? BlockModelType.VINES : BlockModelType.TRIPWIRE;
		}
		if (state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) {
			return BlockModelType.FULL_BLOCK;
		}
		boolean water = state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED);
		return water ? BlockModelType.LEAVES_WATERLOGGED : BlockModelType.LEAVES;
	}

	private static BlockState requestPooledBlock(BlockModelType type, List<List<TFBlockModelParser.ModelRef>> refs) {
		ModelKey key = new ModelKey(type, refs);
		BlockState client = INSTANCE.models.get(key);
		if (client != null) return client;
		if (refs.size() == 1) {
			PolymerBlockModel[] variants = refs.getFirst().stream().map(ref ->
				PolymerBlockModel.of(Identifier.parse(ref.model()), ref.x(), ref.y(), ref.uvLock(), ref.weight())).toArray(PolymerBlockModel[]::new);
			client = PolymerBlockResourceUtils.requestBlock(type, variants);
		} else {
			MultiPolymerBlockModel model = MultiPolymerBlockModel.of();
			for (var group : refs) model.with(group.stream().map(ref ->
				PolymerBlockModel.of(Identifier.parse(ref.model()), ref.x(), ref.y(), ref.uvLock(), ref.weight())).toArray(PolymerBlockModel[]::new));
			client = PolymerBlockResourceUtils.requestBlock(type, model);
		}
		if (client != null) INSTANCE.models.put(key, client);
		return client;
	}

	static boolean isClimbable(Block block) {
		return isClimbableClass(block.getClass());
	}

	static boolean isClimbableClass(Class<?> blockClass) {
		return twilightforest.block.IronLadderBlock.class.isAssignableFrom(blockClass)
			|| twilightforest.block.RopeBlock.class.isAssignableFrom(blockClass)
			|| twilightforest.block.RootStrandBlock.class.isAssignableFrom(blockClass)
			|| twilightforest.block.ClimbableHollowLogBlock.class.isAssignableFrom(blockClass);
	}

	static boolean requiresDisplayVisual(BlockState state, String path) {
		Block block = state.getBlock();
		if (requiresDisplayVisualClass(block.getClass())) {
			return true;
		}
		if (path.equals("smoker") || path.equals("fire_jet") || path.equals("aurora_slab")) {
			return true;
		}
		return block instanceof twilightforest.block.TFBushBlock
			&& state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
			&& state.hasProperty(twilightforest.block.SnowLoggable.SNOW_LAYERS)
			&& state.getValue(twilightforest.block.SnowLoggable.SNOW_LAYERS) > 0;
	}

	static boolean requiresDisplayVisualClass(Class<?> blockClass) {
		return twilightforest.block.ForceFieldBlock.class.isAssignableFrom(blockClass)
			|| twilightforest.block.BanisterBlock.class.isAssignableFrom(blockClass)
			|| twilightforest.block.HugeLilyPadBlock.class.isAssignableFrom(blockClass)
			|| twilightforest.block.HorizontalHollowLogBlock.class.isAssignableFrom(blockClass)
			|| twilightforest.block.ClimbableHollowLogBlock.class.isAssignableFrom(blockClass)
			|| twilightforest.block.VerticalHollowLogBlock.class.isAssignableFrom(blockClass)
			|| twilightforest.block.AuroralizedGlassBlock.class.isAssignableFrom(blockClass)
			|| twilightforest.block.FieryBlock.class.isAssignableFrom(blockClass)
			|| ButtonBlock.class.isAssignableFrom(blockClass)
			|| SignBlock.class.isAssignableFrom(blockClass);
	}

	static BlockModelType banisterModelType(Direction facing, boolean water) {
		// 栏杆贴附于 FACING 边缘，与打开状态下反向朝向的活板门碰撞面重合，非遮挡且完整保留含水状态。
		return BlockModelType.getTrapdoor(facing.getOpposite(), water);
	}

	private static List<List<TFBlockModelParser.ModelRef>> applyPretintedBlockModels(String path, List<List<TFBlockModelParser.ModelRef>> refs) {
		if (refs.isEmpty()) return refs;
		if (path.equals("rainbow_oak_leaves")) {
			List<TFBlockModelParser.ModelRef> variants = new ArrayList<>();
			for (int i = 0; i < 6; i++) {
				variants.add(new TFBlockModelParser.ModelRef("twilightforest:polymer/tinted_block/rainbow_oak_leaves_" + i, 0, 0, false, 1));
			}
			return List.of(List.copyOf(variants));
		}
		if (PRETINTED_LEAVES.contains(path) || path.equals("aurora_pillar")) {
			return refs.stream().map(group -> group.stream()
				.map(ref -> new TFBlockModelParser.ModelRef("twilightforest:polymer/tinted_block/" + path, ref.x(), ref.y(), ref.uvLock(), ref.weight()))
				.toList()).toList();
		}
		if (path.equals("aurora_block") || path.endsWith("_castle_rune_brick")) {
			return refs.stream().map(group -> group.stream().map(ref -> {
				String m = ref.model();
				int idx = m.lastIndexOf('/');
				String name = idx >= 0 ? m.substring(idx + 1) : m;
				return new TFBlockModelParser.ModelRef("twilightforest:polymer/tinted_block/" + name, ref.x(), ref.y(), ref.uvLock(), ref.weight());
			}).toList()).toList();
		}
		return refs;
	}

	@Override public BlockState getPolymerBlockState(BlockState state, @Nullable PacketContext context) {
		BlockState client = this.states.get(state);
		if (client == null) throw new IllegalStateException("方块状态未注册：" + state);
		return client;
	}
	@Override public BlockState getPolymerBreakEventBlockState(BlockState state, PacketContext context) { return this.getPolymerBlockState(state, context); }
	@Override public boolean overridePlayerCollisionsWithPolymer(BlockGetter world, BlockPos pos, BlockState state, ServerPlayer player) { return false; }
	@Override public boolean forceLightUpdates(BlockState state) { return true; }
	@Override public boolean isPolymerBlockInteraction(BlockState state, ServerPlayer player, net.minecraft.world.InteractionHand hand, net.minecraft.world.item.ItemStack stack, ServerLevel world, net.minecraft.world.phys.BlockHitResult blockHitResult, net.minecraft.world.InteractionResult actionResult) { return true; }
	@Override public boolean isIgnoringBlockInteractionPlaySoundExceptedEntity(BlockState state, ServerPlayer player, net.minecraft.world.InteractionHand hand, net.minecraft.world.item.ItemStack stack, ServerLevel world, net.minecraft.world.phys.BlockHitResult blockHitResult) { return true; }
	@Override public ElementHolder createElementHolder(ServerLevel world, BlockPos pos, BlockState state) {
		String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		if (TFSpecialBlockVisual.supports(id)) {
			if (state.getBlock() instanceof twilightforest.block.BrazierBlock && state.getValue(twilightforest.block.BrazierBlock.HALF) == DoubleBlockHalf.UPPER) return null;
			return new TFSpecialBlockVisual(world, pos, state);
		}
		if (TFExtraBlockVisual.supports(state.getBlock(), id)) {
			return new TFExtraBlockVisual(world, pos, state);
		}
		return this.displays.containsKey(state) ? new TFBlockVisual() : null;
	}
	@Override public boolean tickElementHolder(ServerLevel world, BlockPos pos, BlockState state) {
		String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		return state.getBlock() instanceof twilightforest.block.TFPortalBlock
			|| TFSpecialBlockVisual.animated(id)
			|| TFExtraBlockVisual.supports(state.getBlock(), id);
	}

	private static <T extends Comparable<T>> String value(BlockState state, Property<T> property) { return property.getName(state.getValue(property)); }
	private static <T extends Comparable<T>> BlockState copy(BlockState from, BlockState to, Property<T> property) {
		return from.hasProperty(property) ? to.setValue(property, from.getValue(property)) : to;
	}

	static BlockModelType modelType(BlockState state, String path) {
		Block block = state.getBlock();
		boolean water = state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED);
		if (block instanceof twilightforest.block.TFPortalBlock) {
			return state.getValue(twilightforest.block.TFPortalBlock.DISALLOW_RETURN) ? BlockModelType.FARMLAND : BlockModelType.TRIPWIRE;
		}
		if (isClimbable(block)) return BlockModelType.VINES;
		if (block instanceof twilightforest.block.HorizontalHollowLogBlock) {
			boolean logWater = state.getValue(twilightforest.block.HorizontalHollowLogBlock.VARIANT) == twilightforest.enums.HollowLogVariants.Horizontal.WATERLOGGED;
			return logWater ? BlockModelType.TRAPDOOR_BOTTOM_WATERLOGGED : BlockModelType.TRAPDOOR_BOTTOM;
		}
		if (block instanceof twilightforest.block.VerticalHollowLogBlock) return BlockModelType.TRIPWIRE;
		if (block instanceof twilightforest.block.ForceFieldBlock) {
			return BlockModelType.getBars(water,
				state.getValue(twilightforest.block.ForceFieldBlock.NORTH),
				state.getValue(twilightforest.block.ForceFieldBlock.SOUTH),
				state.getValue(twilightforest.block.ForceFieldBlock.WEST),
				state.getValue(twilightforest.block.ForceFieldBlock.EAST));
		}
		if (block instanceof twilightforest.block.WroughtIronFenceBlock) {
			return BlockModelType.getBars(water,
				state.getValue(twilightforest.block.WroughtIronFenceBlock.NORTH_FENCE) != twilightforest.block.WroughtIronFenceBlock.FenceSide.NONE,
				state.getValue(twilightforest.block.WroughtIronFenceBlock.SOUTH_FENCE) != twilightforest.block.WroughtIronFenceBlock.FenceSide.NONE,
				state.getValue(twilightforest.block.WroughtIronFenceBlock.WEST_FENCE) != twilightforest.block.WroughtIronFenceBlock.FenceSide.NONE,
				state.getValue(twilightforest.block.WroughtIronFenceBlock.EAST_FENCE) != twilightforest.block.WroughtIronFenceBlock.FenceSide.NONE);
		}
		if (block instanceof FenceBlock) {
			return BlockModelType.getBars(water,
				state.getValue(FenceBlock.NORTH), state.getValue(FenceBlock.SOUTH),
				state.getValue(FenceBlock.WEST), state.getValue(FenceBlock.EAST));
		}
		if (block instanceof WallBlock) {
			return BlockModelType.getBars(water,
				state.getValue(BlockStateProperties.NORTH_WALL) != WallSide.NONE,
				state.getValue(BlockStateProperties.SOUTH_WALL) != WallSide.NONE,
				state.getValue(BlockStateProperties.WEST_WALL) != WallSide.NONE,
				state.getValue(BlockStateProperties.EAST_WALL) != WallSide.NONE);
		}
		if (block instanceof twilightforest.block.BanisterBlock) {
			return banisterModelType(state.getValue(twilightforest.block.BanisterBlock.FACING), water);
		}
		if (block instanceof twilightforest.block.HugeLilyPadBlock) return BlockModelType.TRAPDOOR_BOTTOM;
		if (block instanceof twilightforest.block.FallenLeavesBlock
			|| path.equals("fiddlehead")
			|| path.equals("naga_courtyard_miniature_structure")
			|| path.equals("twilight_portal_miniature_structure")) return BlockModelType.BIOME_PLANT;
		if (block instanceof twilightforest.block.PatchBlock || block instanceof CarpetBlock) return BlockModelType.TRIPWIRE_FLAT;
		if (block instanceof PressurePlateBlock) return BlockModelType.PRESSURE_PLATE_ACTIVE;
		if (block instanceof twilightforest.block.JarBlock) return water ? BlockModelType.LEAVES_WATERLOGGED : BlockModelType.CACTUS;
		if (block instanceof twilightforest.block.KnightmetalBlock || block instanceof twilightforest.block.ThornsBlock) return BlockModelType.CACTUS;
		if (block instanceof twilightforest.block.HedgeBlock
			|| block instanceof twilightforest.block.UberousSoilBlock
			|| block instanceof twilightforest.block.WispyCloudBlock) return BlockModelType.FARMLAND;
		if (block instanceof twilightforest.block.Experiment115Block) return BlockModelType.SLAB_BOTTOM;
		if (block instanceof SlabBlock) return BlockModelType.getSlab(state.getValue(SlabBlock.TYPE), water);
		if (block instanceof StairBlock) return BlockModelType.getStairs(state.getValue(StairBlock.FACING), state.getValue(StairBlock.HALF), state.getValue(StairBlock.SHAPE), water);
		if (block instanceof TrapDoorBlock) return BlockModelType.getTrapdoor(state.getValue(TrapDoorBlock.OPEN) ? state.getValue(TrapDoorBlock.FACING) : (state.getValue(TrapDoorBlock.HALF) == Half.TOP ? Direction.UP : Direction.DOWN), water);
		if (block instanceof DoorBlock) {
			Direction direction = state.getValue(DoorBlock.FACING);
			if (state.getValue(DoorBlock.OPEN)) direction = state.getValue(DoorBlock.HINGE) == DoorHingeSide.LEFT ? direction.getClockWise() : direction.getCounterClockWise();
			return BlockModelType.getDoor(direction);
		}
		if (block instanceof FenceGateBlock) return BlockModelType.getGate(state.getValue(FenceGateBlock.FACING).getAxis(), state.getValue(FenceGateBlock.IN_WALL), state.getValue(FenceGateBlock.OPEN));
		if (block instanceof IronBarsBlock) return BlockModelType.getBars(water, state.getValue(IronBarsBlock.NORTH), state.getValue(IronBarsBlock.SOUTH), state.getValue(IronBarsBlock.WEST), state.getValue(IronBarsBlock.EAST));
		if (block instanceof ChainBlock) return BlockModelType.getChain(state.getValue(ChainBlock.AXIS), water);
		if (block instanceof LanternBlock) return BlockModelType.getLantern(state.getValue(LanternBlock.HANGING), water);
		if (block instanceof LightningRodBlock) return BlockModelType.getLightningRod(state.getValue(LightningRodBlock.FACING).getAxis(), water);
		if (block instanceof ScaffoldingBlock) return BlockModelType.getScaffolding(state.getValue(ScaffoldingBlock.BOTTOM), water);
		if (block instanceof twilightforest.block.HardenedDarkLeavesBlock) return BlockModelType.BIOME_COLORED_LEAVES;
		if (block instanceof LeavesBlock) {
			if (PRETINTED_LEAVES.contains(path)) return water ? BlockModelType.LEAVES_WATERLOGGED : BlockModelType.LEAVES;
			return water ? BlockModelType.BIOME_COLORED_LEAVES_WATERLOGGED : BlockModelType.BIOME_COLORED_LEAVES;
		}
		if (block instanceof HalfTransparentBlock
			|| block instanceof twilightforest.block.BossSpawnerBlock
			|| block instanceof twilightforest.block.SinisterSpawnerBlock
			|| block instanceof twilightforest.block.TranslucentBuiltBlock
			|| block instanceof twilightforest.block.FieryBlock
			|| block instanceof twilightforest.block.SpiralBrickBlock
			|| path.equals("antibuilt_block")
			|| (block instanceof twilightforest.block.TFBushBlock && state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO))) {
			return water ? BlockModelType.LEAVES_WATERLOGGED : BlockModelType.LEAVES;
		}
		if (state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) return BlockModelType.FULL_BLOCK;
		if (state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) return BlockModelType.TRIPWIRE;
		return null;
	}

	private static BlockState structural(BlockState state) {
		Block block = state.getBlock(); Block target;
		if (state.isAir()) return Blocks.AIR.defaultBlockState();
		if (block instanceof StairBlock) target = Blocks.OAK_STAIRS;
		else if (block instanceof SlabBlock) target = Blocks.OAK_SLAB;
		else if (block instanceof DoorBlock) target = Blocks.OAK_DOOR;
		else if (block instanceof TrapDoorBlock) target = Blocks.OAK_TRAPDOOR;
		else if (block instanceof FenceGateBlock) target = Blocks.OAK_FENCE_GATE;
		else if (block instanceof FenceBlock) target = Blocks.OAK_FENCE;
		else if (block instanceof WallBlock) target = Blocks.COBBLESTONE_WALL;
		else if (block instanceof IronBarsBlock) target = Blocks.IRON_BARS;
		else if (block instanceof LadderBlock) target = Blocks.LADDER;
		else if (block instanceof LeavesBlock) target = Blocks.OAK_LEAVES;
		else if (block instanceof RotatedPillarBlock) target = Blocks.OAK_LOG;
		else if (block instanceof WallTorchBlock) target = Blocks.WALL_TORCH;
		else if (block instanceof TorchBlock) target = Blocks.TORCH;
		else if (block instanceof ButtonBlock) target = Blocks.OAK_BUTTON;
		else if (block instanceof PressurePlateBlock) target = Blocks.OAK_PRESSURE_PLATE;
		else if (block instanceof SignBlock) target = Blocks.OAK_FENCE;
		else if (block instanceof ChestBlock || block instanceof BarrelBlock) target = Blocks.BARREL;
		else if (block instanceof AbstractSkullBlock) target = Blocks.CANDLE;
		else if (block instanceof HalfTransparentBlock) target = Blocks.GLASS;
		else if (state.getRenderShape() == RenderShape.INVISIBLE && state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) target = Blocks.BARRIER;
		else if (state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) target = Blocks.STONE;
		else if (state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) target = Blocks.SHORT_GRASS;
		else if (state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).bounds().maxY <= 0.125) target = Blocks.MOSS_CARPET;
		else target = Blocks.CACTUS;
		BlockState result = target.defaultBlockState();
		for (Property<?> property : result.getProperties()) result = copy(state, result, property);
		return result;
	}

}
