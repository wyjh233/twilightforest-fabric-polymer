package twilightforest.compat.polymer;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.BlockBoundAttachment;
import eu.pb4.polymer.virtualentity.api.attachment.HolderAttachment;
import eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalItemTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Brightness;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.DecoratedPotBlockEntity.WobbleStyle;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec2;
import org.joml.Matrix4f;
import twilightforest.TFCommon;
import twilightforest.block.*;
import twilightforest.block.entity.*;
import twilightforest.block.entity.spawner.SinisterSpawnerBlockEntity;
import twilightforest.components.item.CandelabraData;
import twilightforest.init.TFBlocks;
import twilightforest.init.TFDataAttachments;
import twilightforest.init.TFSounds;
import twilightforest.init.custom.TravellersModifiersManager;
import twilightforest.tags.TFItemTags;

import java.util.*;

/**
 * 补齐其余 9 类原客户端 {@code BlockEntityRenderer} 的服务端虚拟展示：
 * 罐子（含 44 种盖子与晃动）、梅森罐展示物、烛台 3 槽蜡烛、6 类头颅蜡烛（含玩家皮肤）、
 * 17 种悬浮诡异蜡烛、21 种晾晒架挂物、6 面连通红线（含护目镜/手持高亮）、
 * 反应堆碎片与邪恶刷怪笼内旋展示体。
 *
 * <p>严格遵守区块生命周期约束：构造和 {@code onAttachmentSet} 期间绝不触发
 * {@code Level#getBlockEntity / getChunk / getBlockState / getBiome}。</p>
 */
final class TFExtraBlockVisual extends ElementHolder {
	private static final float PI = (float) Math.PI;
	private static final float WOBBLE_AMPLITUDE = 0.125F;
	private static final DustParticleOptions JAR_FIREFLY_DUST = new DustParticleOptions(0xC4F21E, 0.55F);
	static final ItemDisplayContext JAR_BLOCK_DISPLAY_CONTEXT = ItemDisplayContext.NONE;
	private static String jarGlassDisplayItem;
	private static String jarFireflyDisplayItem;
	private static final Map<String, String> LID_DISPLAY_ITEMS = new HashMap<>();

	private final ServerLevel world;
	private BlockPos pos;
	private BlockState state;

	// 罐子 / 梅森罐 / 罐内发光萤火虫
	private ItemDisplayElement jarGlass;
	private ItemDisplayElement jarLid;
	private ItemDisplayElement jarItem;
	private final List<ItemDisplayElement> jarFireflies = new ArrayList<>();
	private Item lastLidItem;
	private boolean jarPoseDirty = true;

	// 烛台 / 晾晒架底模与内容
	private ItemDisplayElement baseDisplay;
	private final List<BlockDisplayElement> candleDisplays = new ArrayList<>();
	private ItemDisplayElement rackItem;

	// 头颅蜡烛
	private ItemDisplayElement skullDisplay;
	private BlockDisplayElement skullCandleDisplay;

	// 红线（6 面多连接池）
	private final List<ItemDisplayElement> threadDisplays = new ArrayList<>();

	// 反应堆碎片
	private BlockDisplayElement debrisDisplay;

	// 邪恶刷怪笼
	private ItemDisplayElement spawnerDisplay;
	private float spawnerSpin;

	/** 在资源包生成前预注册罐身、44 种盖子与罐内萤火虫光点的虚拟展示物品定义。 */
	static void registerDisplayItems() {
		jarGlassDisplayItem = TFResourcePack.displayItem("twilightforest:block/mason_jar");
		jarFireflyDisplayItem = TFResourcePack.glowingSpriteItem("twilightforest:particle/firefly", 0xFFC4F21E);
		for (String modelPath : TFJarLids.ITEM_TO_MODEL.values()) {
			LID_DISPLAY_ITEMS.computeIfAbsent(modelPath, p -> TFResourcePack.displayItem("twilightforest:block/lid/" + p));
		}
	}

	static boolean supports(Block block, String path) {
		return block instanceof JarBlock
			|| block instanceof CandelabraBlock
			|| block instanceof AbstractSkullCandleBlock
			|| block instanceof OminousCandleBlock
			|| block instanceof DryingRackBlock
			|| block instanceof RedThreadBlock
			|| block instanceof ReactorDebrisBlock
			|| block instanceof SinisterSpawnerBlock;
	}

	TFExtraBlockVisual(ServerLevel world, BlockPos pos, BlockState state) {
		this.world = world;
		this.pos = pos.immutable();
		this.state = state;
		Block block = state.getBlock();
		if (block instanceof JarBlock) {
			// mason_jar 与 jar_lid 继承 minecraft:block/block（其 fixed 缩放为 0.5），必须使用 NONE 才能按真实 1:1 方块尺寸贴合上方绳子/铁链与地面。
			this.jarGlass = display(this, JAR_BLOCK_DISPLAY_CONTEXT);
			this.jarLid = display(this, JAR_BLOCK_DISPLAY_CONTEXT);
			if (block instanceof MasonJarBlock) {
				this.jarItem = display(this, ItemDisplayContext.FIXED);
			} else if (block instanceof FireflyJarBlock) {
				for (int i = 0; i < 2; i++) {
					ItemDisplayElement orb = display(this, ItemDisplayContext.NONE);
					orb.setBillboardMode(Display.BillboardConstraints.CENTER);
					orb.setBrightness(Brightness.FULL_BRIGHT);
					orb.setInterpolationDuration(4);
					this.jarFireflies.add(orb);
				}
			}
		} else if (block instanceof CandelabraBlock) {
			this.baseDisplay = display(this, ItemDisplayContext.FIXED);
			for (int i = 0; i < 3; i++) {
				this.candleDisplays.add(blockDisplay(this));
			}
		} else if (block instanceof AbstractSkullCandleBlock) {
			this.skullDisplay = display(this, ItemDisplayContext.NONE);
			this.skullCandleDisplay = blockDisplay(this);
		} else if (block instanceof OminousCandleBlock) {
			for (int i = 0; i < 4; i++) {
				this.candleDisplays.add(blockDisplay(this));
			}
		} else if (block instanceof DryingRackBlock) {
			this.baseDisplay = display(this, ItemDisplayContext.FIXED);
			this.rackItem = display(this, ItemDisplayContext.FIXED);
		} else if (block instanceof ReactorDebrisBlock) {
			this.debrisDisplay = blockDisplay(this);
		} else if (block instanceof SinisterSpawnerBlock) {
			this.spawnerDisplay = display(this, ItemDisplayContext.FIXED);
		}
	}

	private static ItemDisplayElement display(ElementHolder holder, ItemDisplayContext context) {
		ItemDisplayElement el = new ItemDisplayElement();
		el.setItemDisplayContext(context);
		el.setInterpolationDuration(1);
		el.setTeleportDuration(1);
		el.setViewRange(2);
		holder.addElement(el);
		return el;
	}

	private static BlockDisplayElement blockDisplay(ElementHolder holder) {
		BlockDisplayElement el = new BlockDisplayElement();
		el.setInterpolationDuration(1);
		el.setTeleportDuration(1);
		el.setViewRange(2);
		holder.addElement(el);
		return el;
	}

	@Override
	protected void onAttachmentSet(HolderAttachment attachment, HolderAttachment oldAttachment) {
		if (attachment instanceof BlockBoundAttachment block) {
			this.pos = block.getBlockPos();
			this.state = block.getBlockState();
			if (this.baseDisplay != null) {
				var biome = block.getChunk().getNoiseBiome(this.pos.getX() >> 2, this.pos.getY() >> 2, this.pos.getZ() >> 2).value();
				this.baseDisplay.setItem(TFBlockVisual.stack(this.pos, this.state, biome));
				this.baseDisplay.setTransformation(new Matrix4f().rotateY(PI));
			}
			if (this.jarGlass != null) {
				this.updateJar(null, false);
			}
		}
	}

	@Override
	public void notifyUpdate(HolderAttachment.UpdateType type) {
		if (type == BlockBoundAttachment.BLOCK_STATE_UPDATE) {
			BlockBoundAttachment attachment = BlockBoundAttachment.get(this);
			if (attachment == null) return;
			this.state = attachment.getBlockState();
			if (this.baseDisplay != null) {
				var biome = attachment.getChunk().getNoiseBiome(this.pos.getX() >> 2, this.pos.getY() >> 2, this.pos.getZ() >> 2).value();
				this.baseDisplay.setItem(TFBlockVisual.stack(this.pos, this.state, biome));
				this.baseDisplay.setTransformation(new Matrix4f().rotateY(PI));
			}
			this.updateFromAttachment(attachment);
		}
	}

	@Override
	protected void onTick() {
		BlockBoundAttachment attachment = BlockBoundAttachment.get(this);
		if (attachment != null) {
			this.updateFromAttachment(attachment);
		}
	}

	private void updateFromAttachment(BlockBoundAttachment attachment) {
		BlockEntity be = attachment.getChunk().getBlockEntity(this.pos, LevelChunk.EntityCreationType.CHECK);
		Block block = this.state.getBlock();
		if (block instanceof JarBlock) {
			updateJar(be instanceof JarBlockEntity j ? j : null, true);
		} else if (block instanceof CandelabraBlock) {
			updateCandelabra(be instanceof CandelabraBlockEntity c ? c : null);
		} else if (block instanceof AbstractSkullCandleBlock skullBlock) {
			updateSkullCandle(skullBlock, be instanceof SkullCandleBlockEntity sc ? sc : null);
		} else if (block instanceof OminousCandleBlock candleBlock) {
			updateOminousCandle(candleBlock);
		} else if (block instanceof DryingRackBlock) {
			updateDryingRack(be instanceof DryingRackBlockEntity rack ? rack : null);
		} else if (block instanceof RedThreadBlock) {
			updateRedThread();
		} else if (block instanceof ReactorDebrisBlock) {
			updateReactorDebris(be instanceof ReactorDebrisBlockEntity debris ? debris : null);
		} else if (block instanceof SinisterSpawnerBlock) {
			updateSinisterSpawner(be instanceof SinisterSpawnerBlockEntity spawner ? spawner : null);
		}
	}

	private void updateJar(JarBlockEntity jar, boolean tickAmbient) {
		if (jarGlassDisplayItem != null) {
			setItemIfChanged(this.jarGlass, TFDisplay.model(jarGlassDisplayItem));
		}
		Item lidItem = jar != null ? jar.lid : ((JarBlock) this.state.getBlock()).getDefaultLid();
		if (lidItem != this.lastLidItem) {
			this.lastLidItem = lidItem;
			String lidModel = TFJarLids.modelPath(lidItem);
			String lidDisplay = lidModel == null ? null : LID_DISPLAY_ITEMS.get(lidModel);
			setItemIfChanged(this.jarLid, lidDisplay != null ? TFDisplay.model(lidDisplay) : ItemStack.EMPTY);
		}
		Matrix4f wobble = new Matrix4f();
		boolean wobbling = false;
		if (jar != null && jar.lastWobbleStyle != null) {
			float progress = (float) (this.world.getGameTime() - jar.wobbleStartedAtTick) / (float) jar.lastWobbleStyle.duration;
			if (progress >= 0f && progress <= 1f) {
				wobbling = true;
				if (jar.lastWobbleStyle == WobbleStyle.POSITIVE) {
					float f1 = 0.015625F;
					float f2 = progress * (float) (Math.PI * 2.0);
					float f3 = -1.5F * (Mth.cos(f2) + 0.5F) * Mth.sin(f2 / 2.0F);
					float f4 = Mth.sin(f2);
					wobble.translate(0, -0.5f, 0).rotateX(f3 * f1).rotateZ(f4 * f1).translate(0, 0.5f, 0);
				} else {
					float f5 = Mth.sin(-progress * 3.0F * PI) * WOBBLE_AMPLITUDE * (1.0F - progress);
					wobble.rotateY(f5);
				}
			}
		}
		if (wobbling || this.jarPoseDirty) {
			TFDisplay.transform(this.jarGlass, new Matrix4f(wobble));
			TFDisplay.transform(this.jarLid, new Matrix4f(wobble));
			this.jarPoseDirty = wobbling;
		}

		if (this.jarItem != null) {
			if (jar instanceof MasonJarBlockEntity mason && !mason.getItemHandler().isEmpty()) {
				setItemIfChanged(this.jarItem, TFDisplay.item(mason.getItemHandler().getStack(), this.world.registryAccess()));
				float angle = RotationSegment.convertToDegrees(mason.getItemRotation());
				Matrix4f itemPose = new Matrix4f(wobble)
					.translate(0.0f, -0.0625f, 0.0f)
					.rotateY((float) Math.toRadians(180.0f - angle))
					.scale(0.5f);
				TFDisplay.transform(this.jarItem, itemPose);
			} else {
				setItemIfChanged(this.jarItem, ItemStack.EMPTY);
			}
		}

		if (!this.jarFireflies.isEmpty()) {
			long time = this.world.getGameTime();
			if (!tickAmbient || time % 4 == 0) {
				long seed = Mth.getSeed(this.pos);
				for (int i = 0; i < this.jarFireflies.size(); i++) {
					ItemDisplayElement orb = this.jarFireflies.get(i);
					if (jarFireflyDisplayItem != null) {
						setItemIfChanged(orb, TFDisplay.model(jarFireflyDisplayItem));
					}
					float phase = ((seed >>> (i * 11)) & 1023) * 0.01f + time * (0.09f + i * 0.035f);
					float fx = Mth.sin(phase) * 0.13f;
					float fy = -0.10f + Mth.sin(phase * 1.37f + i * 2.1f) * 0.14f;
					float fz = Mth.cos(phase * 0.83f + i * 1.7f) * 0.13f;
					float pulse = 0.23f + 0.07f * Mth.sin(phase * 2.1f + i);
					TFDisplay.transform(orb, new Matrix4f().translation(fx, fy, fz).scale(pulse));
				}
			}
		}

		if (tickAmbient && !this.getWatchingPlayers().isEmpty()) {
			Block block = this.state.getBlock();
			long time = this.world.getGameTime();
			var rand = this.world.getRandom();
			if (block instanceof FireflyJarBlock && (time + this.pos.hashCode()) % 12 == 0) {
				double dx = this.pos.getX() + 0.5 + (rand.nextFloat() - rand.nextFloat()) * 0.18;
				double dy = this.pos.getY() + 0.4 + (rand.nextFloat() - rand.nextFloat()) * 0.24;
				double dz = this.pos.getZ() + 0.5 + (rand.nextFloat() - rand.nextFloat()) * 0.18;
				this.world.sendParticles(JAR_FIREFLY_DUST, dx, dy, dz, 1, 0.0, 0.0, 0.0, 0.0);
			} else if (block instanceof CicadaJarBlock) {
				if ((time + this.pos.hashCode()) % 20 == 0) {
					double dx = this.pos.getX() + 0.5 + (rand.nextFloat() - rand.nextFloat()) * 0.2;
					double dy = this.pos.getY() + 0.4 + (rand.nextFloat() - rand.nextFloat()) * 0.2;
					double dz = this.pos.getZ() + 0.5 + (rand.nextFloat() - rand.nextFloat()) * 0.2;
					this.world.sendParticles(ParticleTypes.NOTE, dx, dy, dz, 1, 0.0, 0.0, 0.0, 0.0);
				}
				if (rand.nextInt(75) == 0 && !TFCommon.config().getSilentCicadas()) {
					this.world.playSound(null, this.pos.getX() + 0.5, this.pos.getY() + 0.5, this.pos.getZ() + 0.5,
						TFSounds.CICADA.value(), SoundSource.BLOCKS, 1.0F, 1.0F);
				}
			}
		}
	}

	private void updateCandelabra(CandelabraBlockEntity candelabra) {
		Direction facing = this.state.getValue(CandelabraBlock.FACING);
		boolean onWall = this.state.getValue(CandelabraBlock.ON_WALL);
		boolean lit = this.state.getValue(CandelabraBlock.LIGHTING) == LightableBlock.Lighting.NORMAL;
		List<Block> ordered = candelabra == null ? List.of() : candelabra.getCandles().ordered();
		for (int i = 0; i < this.candleDisplays.size(); i++) {
			BlockDisplayElement el = this.candleDisplays.get(i);
			Block candleBlock = i < ordered.size() ? CandelabraData.getItem(ordered, i).orElse(Blocks.AIR) : Blocks.AIR;
			if (candleBlock == Blocks.AIR) {
				el.setBlockState(Blocks.AIR.defaultBlockState());
				continue;
			}
			BlockState cs = candleBlock.defaultBlockState();
			if (cs.hasProperty(CandleBlock.LIT)) cs = cs.setValue(CandleBlock.LIT, lit);
			el.setBlockState(cs);
			float offset = 0.315F - 0.315F * i;
			float x = -Math.abs(facing.getStepZ()) * offset + (onWall ? facing.getStepX() * 0.25f : 0f);
			float z = -Math.abs(facing.getStepX()) * offset + (onWall ? facing.getStepZ() * 0.25f : 0f);
			TFDisplay.transform(el, new Matrix4f().translation(x - 0.5f, 0.44f - 0.5f, z - 0.5f));
		}
	}

	private void updateSkullCandle(AbstractSkullCandleBlock block, SkullCandleBlockEntity sc) {
		SkullBlock.Type type = block.getType();
		Item skullItem = Items.SKELETON_SKULL;
		if (type == SkullBlock.Types.WITHER_SKELETON) skullItem = Items.WITHER_SKELETON_SKULL;
		else if (type == SkullBlock.Types.PLAYER) skullItem = Items.PLAYER_HEAD;
		else if (type == SkullBlock.Types.ZOMBIE) skullItem = Items.ZOMBIE_HEAD;
		else if (type == SkullBlock.Types.CREEPER) skullItem = Items.CREEPER_HEAD;
		else if (type == SkullBlock.Types.PIGLIN) skullItem = Items.PIGLIN_HEAD;
		ItemStack skullStack = new ItemStack(skullItem);
		if (type == SkullBlock.Types.PLAYER && sc != null) {
			ResolvableProfile profile = sc.getOwnerProfile();
			if (profile != null) skullStack.set(DataComponents.PROFILE, profile);
		}
		setItemIfChanged(this.skullDisplay, skullStack);

		boolean wall = block instanceof WallSkullCandleBlock;
		Matrix4f skullMatrix;
		Matrix4f candleMatrix;
		if (wall) {
			Direction facing = this.state.getValue(WallSkullBlock.FACING);
			float yaw = -facing.toYRot();
			skullMatrix = new Matrix4f()
				.translation(-facing.getStepX() * 0.25f, 0.0f, -facing.getStepZ() * 0.25f)
				.rotateY((float) Math.toRadians(yaw));
			candleMatrix = new Matrix4f()
				.translation(-facing.getStepX() * 0.25f - 0.5f, 0.75f - 0.5f, -facing.getStepZ() * 0.25f - 0.5f);
		} else {
			int rot = this.state.getValue(SkullBlock.ROTATION);
			float yaw = -RotationSegment.convertToDegrees(rot);
			skullMatrix = new Matrix4f()
				.translation(0.0f, -0.25f, 0.0f)
				.rotateY((float) Math.toRadians(yaw));
			candleMatrix = new Matrix4f()
				.translation(-0.5f, 0.45f - 0.5f, -0.5f);
		}
		TFDisplay.transform(this.skullDisplay, skullMatrix);

		int count = this.state.getValue(AbstractSkullCandleBlock.CANDLES);
		if (count <= 0) {
			this.skullCandleDisplay.setBlockState(Blocks.AIR.defaultBlockState());
		} else {
			int colorIdx = sc != null ? sc.getCandleInfo().color() : AbstractSkullCandleBlock.CandleColors.PLAIN.getValue();
			AbstractSkullCandleBlock.CandleColors color = AbstractSkullCandleBlock.CandleColors.colorFromInt(colorIdx);
			Block candleBlock = AbstractSkullCandleBlock.candleColorToCandle(color == null ? AbstractSkullCandleBlock.CandleColors.PLAIN : color);
			boolean lit = this.state.getValue(AbstractSkullCandleBlock.LIGHTING) != LightableBlock.Lighting.NONE;
			BlockState cs = candleBlock.defaultBlockState()
				.setValue(CandleBlock.CANDLES, Mth.clamp(count, 1, 4))
				.setValue(CandleBlock.LIT, lit);
			this.skullCandleDisplay.setBlockState(cs);
		}
		TFDisplay.transform(this.skullCandleDisplay, candleMatrix);
	}

	private void updateOminousCandle(OminousCandleBlock block) {
		int candles = this.state.getValue(OminousCandleBlock.CANDLES);
		List<Vec2> offsets = OminousCandleBlock.CANDLE_OFFSETS.get(candles);
		BlockState litCandle = block.candle.defaultBlockState().setValue(CandleBlock.LIT, true);
		long gameTime = this.world.getGameTime();
		for (int i = 0; i < this.candleDisplays.size(); i++) {
			BlockDisplayElement el = this.candleDisplays.get(i);
			if (i >= candles || i >= offsets.size()) {
				el.setBlockState(Blocks.AIR.defaultBlockState());
				continue;
			}
			el.setBlockState(litCandle);
			Vec2 xy = offsets.get(i);
			float y = (float) OminousCandleBlock.getCurrentY(gameTime, 0.0F, this.pos, i + 1);
			// BlockDisplayElement 原点为方块的 (0,0,0) 角，原版单根蜡烛位于方块中心 (0.5, 0, 0.5)
			TFDisplay.transform(el, new Matrix4f().translation(xy.x - 1.0f, y - 0.5f, xy.y - 1.0f));
		}
	}

	private void updateDryingRack(DryingRackBlockEntity rack) {
		ItemStack drying = rack == null ? ItemStack.EMPTY : rack.getTheItem();
		if (drying.isEmpty()) {
			setItemIfChanged(this.rackItem, ItemStack.EMPTY);
			return;
		}
		setItemIfChanged(this.rackItem, TFDisplay.item(drying, this.world.registryAccess()));
		Direction dir = this.state.getValue(DryingRackBlock.FACING);
		float renderOffset = drying.getItem() instanceof BlockItem ? 0.5F
			: drying.is(TFItemTags.RENDER_LOWER_ON_DRYING_RACK) ? 0.325F : 0.45F;
		if (drying.is(ItemTags.BANNERS)) renderOffset -= 0.4F;
		if (drying.is(ConventionalItemTags.SHIELD_TOOLS)) renderOffset -= 0.1F;
		Matrix4f m = new Matrix4f()
			.translation(0.4F * dir.getStepX(), renderOffset - 0.5F, 0.4F * dir.getStepZ())
			.rotateY((float) Math.toRadians(-dir.toYRot()))
			.scale(0.99F);
		TFDisplay.transform(this.rackItem, m);
	}

	private void updateRedThread() {
		boolean glowing = false;
		for (var conn : this.getWatchingPlayers()) {
			ServerPlayer p = conn.player;
			boolean goggles = p.hasAttached(TFDataAttachments.TRAVELLERS_GOGGLES_RED_THREAD_VISION)
				&& Boolean.TRUE.equals(p.getAttached(TFDataAttachments.TRAVELLERS_GOGGLES_RED_THREAD_VISION))
				&& TravellersModifiersManager.isModifierActive(p, TravellersModifiersManager.RED_THREAD_VISION_MODIFIER);
			if (p.isHolding(TFBlocks.RED_THREAD.value().asItem()) || goggles) {
				glowing = true;
				break;
			}
		}

		List<Matrix4f> transforms = new ArrayList<>();
		List<String> partNames = new ArrayList<>();
		for (Direction face : Direction.values()) {
			if (!this.state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face))) continue;
			Matrix4f faceBase = redThreadFaceMatrix(face);
			partNames.add("center");
			transforms.add(new Matrix4f(faceBase));
			for (Direction dir : Direction.values()) {
				if (dir.getAxis() == face.getAxis()) continue;
				if (redThreadConnected(face, dir)) {
					partNames.add(redThreadPartName(face, dir));
					transforms.add(new Matrix4f(faceBase));
				}
			}
		}

		while (this.threadDisplays.size() < partNames.size()) {
			this.threadDisplays.add(display(this, ItemDisplayContext.NONE));
		}
		while (this.threadDisplays.size() > partNames.size()) {
			this.removeElement(this.threadDisplays.removeLast());
		}
		for (int i = 0; i < partNames.size(); i++) {
			ItemDisplayElement el = this.threadDisplays.get(i);
			setItemIfChanged(el, TFBossVisual.stack("twilightforest:polymer/entity/special/block/red_thread/root/" + partNames.get(i), -1));
			el.setBrightness(glowing ? new Brightness(15, 15) : null);
			TFDisplay.transform(el, transforms.get(i).rotateY(PI));
		}
	}

	private boolean redThreadConnected(Direction face, Direction dir) {
		if (this.state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(dir))) return true;
		BlockPos neighborPos = this.pos.relative(dir);
		if (!this.world.isLoaded(neighborPos)) return false;
		BlockState neighbor = this.world.getBlockState(neighborPos);
		if (neighbor.is(TFBlocks.RED_THREAD.value()) && neighbor.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face))) return true;
		BlockPos cornerPos = neighborPos.relative(face);
		if (!this.world.isLoaded(cornerPos)) return false;
		BlockState corner = this.world.getBlockState(cornerPos);
		boolean blocked = neighbor.isFaceSturdy(this.world, neighborPos, dir.getOpposite());
		return corner.is(TFBlocks.RED_THREAD.value()) && !blocked && corner.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(dir.getOpposite()));
	}

	private static Matrix4f redThreadFaceMatrix(Direction face) {
		float x = (face == Direction.EAST || face == Direction.UP ? 1f : 0f) - 0.5f;
		float y = (face == Direction.WEST || face == Direction.UP || face == Direction.NORTH ? 1f : 0f) - 0.5f;
		float z = (face == Direction.SOUTH ? 1f : 0f) - 0.5f;
		float zp = switch (face) {
			case EAST -> 90f;
			case UP -> 180f;
			case WEST -> 270f;
			default -> 0f;
		};
		float xp = switch (face) {
			case NORTH -> 90f;
			case SOUTH -> 270f;
			default -> 0f;
		};
		return new Matrix4f()
			.translation(x, y, z)
			.rotateZ((float) Math.toRadians(zp))
			.rotateX((float) Math.toRadians(xp))
			.translate(0.5f, 0f, 0.5f);
	}

	private static String redThreadPartName(Direction face, Direction dir) {
		return switch (face) {
			case DOWN -> switch (dir) {
				case NORTH -> "up";
				case EAST -> "right";
				case SOUTH -> "down";
				default -> "left";
			};
			case UP -> switch (dir) {
				case NORTH -> "up";
				case WEST -> "right";
				case SOUTH -> "down";
				default -> "left";
			};
			case NORTH -> switch (dir) {
				case UP -> "up";
				case EAST -> "right";
				case DOWN -> "down";
				default -> "left";
			};
			case SOUTH -> switch (dir) {
				case UP -> "down";
				case WEST -> "left";
				case DOWN -> "up";
				default -> "right";
			};
			case WEST -> switch (dir) {
				case UP -> "left";
				case NORTH -> "up";
				case DOWN -> "right";
				default -> "down";
			};
			case EAST -> switch (dir) {
				case UP -> "right";
				case SOUTH -> "down";
				case DOWN -> "left";
				default -> "up";
			};
		};
	}

	private void updateReactorDebris(ReactorDebrisBlockEntity debris) {
		if (debris == null) return;
		Identifier tex = debris.textures[0];
		BlockState blockState = Blocks.NETHERRACK.defaultBlockState();
		if (tex != null) {
			String p = tex.getPath();
			if (p.contains("bedrock")) blockState = Blocks.BEDROCK.defaultBlockState();
			else if (p.contains("obsidian")) blockState = Blocks.OBSIDIAN.defaultBlockState();
			else if (p.contains("nether_portal")) blockState = Blocks.CRYING_OBSIDIAN.defaultBlockState();
		}
		this.debrisDisplay.setBlockState(blockState);
		float sx = Math.max(0.05f, debris.maxPos.x - debris.minPos.x);
		float sy = Math.max(0.05f, debris.maxPos.y - debris.minPos.y);
		float sz = Math.max(0.05f, debris.maxPos.z - debris.minPos.z);
		TFDisplay.transform(this.debrisDisplay, new Matrix4f()
			.translation(debris.minPos.x - 0.5f, debris.minPos.y - 0.5f, debris.minPos.z - 0.5f)
			.scale(sx, sy, sz));
	}

	private void updateSinisterSpawner(SinisterSpawnerBlockEntity spawner) {
		if (spawner == null) {
			setItemIfChanged(this.spawnerDisplay, ItemStack.EMPTY);
			return;
		}
		Entity displayEntity = spawner.getSpawner().getOrCreateDisplayEntity(this.world, this.pos);
		if (displayEntity == null) {
			setItemIfChanged(this.spawnerDisplay, ItemStack.EMPTY);
			return;
		}
		ItemStack icon = spawnerDisplayItem(displayEntity);
		setItemIfChanged(this.spawnerDisplay, icon);
		this.spawnerSpin = (this.spawnerSpin + 8.0f) % 360.0f;
		float scale = 0.53125f;
		float maxLen = Math.max(displayEntity.getBbWidth(), displayEntity.getBbHeight());
		if (maxLen > 1.0f) scale /= maxLen;
		Matrix4f m = new Matrix4f()
			.translation(0f, -0.1f, 0f)
			.rotateY((float) Math.toRadians(this.spawnerSpin))
			.rotateX((float) Math.toRadians(-30.0f))
			.scale(Math.max(0.35f, scale));
		TFDisplay.transform(this.spawnerDisplay, m);
	}

	private ItemStack spawnerDisplayItem(Entity entity) {
		// 优先取实体的刷怪蛋图标或自定义骨骼头模型
		var egg = SpawnEggItem.byId(entity.getType());
		if (egg.isPresent()) {
			return TFDisplay.item(new ItemStack(egg.get().value()), this.world.registryAccess());
		}
		if (TFBossModels.custom(entity)) {
			String key = TFBossModels.key(entity);
			TFBossModels.Model model = TFBossModels.get(key);
			for (var bone : model.bones()) {
				if (bone.model() != null) {
					return TFBossVisual.stack("twilightforest:polymer/entity/" + key + "/" + bone.name(), -1);
				}
			}
		}
		return new ItemStack(Items.SKELETON_SKULL);
	}

	private static void setItemIfChanged(ItemDisplayElement display, ItemStack next) {
		if (!ItemStack.matches(display.getItem(), next)) {
			display.setItem(next.copy());
		}
	}
}
