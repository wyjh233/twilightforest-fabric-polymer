package twilightforest.compat.polymer;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import twilightforest.TFCommon;
import twilightforest.fabric.interfaces.PayloadContext;
import twilightforest.init.TFDataAttachments;
import twilightforest.init.custom.TravellersModifiersManager;
import twilightforest.item.travellers_gear.TravellersArmorBeltItem;
import twilightforest.item.travellers_gear.TravellersArmorItem;
import twilightforest.item.travellers_gear.TravellersGearLogic;
import twilightforest.network.CycleMapSlotPacket;
import twilightforest.network.WipeOreMeterPacket;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** 日常能力全部由原版输入、原生快捷菜单和容器界面触发。 */
public final class TFVanillaControls {
	private static final Map<UUID, TFInputGestures> INPUTS = new ConcurrentHashMap<>();
	private static final Set<UUID> HINTED = ConcurrentHashMap.newKeySet();
	private static final Set<UUID> CREATIVE_HINTED = ConcurrentHashMap.newKeySet();
	private static final Map<UUID, Boolean> AGILE_RANGER_STATE = new ConcurrentHashMap<>();
	private static final Map<UUID, WaterWalkState> WATER_WALK_STATE = new ConcurrentHashMap<>();

	private static final class WaterWalkState {
		ResourceKey<Level> dimension;
		final Set<BlockPos> virtualBlocks = new HashSet<>();
	}

	private TFVanillaControls() {}

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			INPUTS.clear();
			HINTED.clear();
			CREATIVE_HINTED.clear();
			AGILE_RANGER_STATE.clear();
			WATER_WALK_STATE.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			INPUTS.remove(id);
			HINTED.remove(id);
			CREATIVE_HINTED.remove(id);
			AGILE_RANGER_STATE.remove(id);
			WATER_WALK_STATE.remove(id);
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				TFInputGestures state = state(player);
				state.tick(player.onGround());
				var movement = player.getKnownMovement();
				boolean glide = TFCommon.config().getManualTravellersWingsGradualGlideDefault() == state.current().shift()
					&& movement.y < 0 && !player.onGround()
					&& TravellersModifiersManager.isModifierActive(player, TravellersModifiersManager.GRADUAL_GLIDE_MODIFIER);
				player.setAttached(TFDataAttachments.IS_GRADUALLY_GLIDING, glide);
				if (glide && !player.isFallFlying() && !player.getAbilities().flying) {
					// 原版客户端不执行模组的本地运动钩子，使用服务端记录的实际移动计算并同步。
					player.setDeltaMovement(movement);
					TravellersGearLogic.travellersWingsGradualGlide(player);
					if (!player.getDeltaMovement().equals(movement))
						player.connection.send(new ClientboundSetEntityMotionPacket(player));
				}

				// 敏捷游侠状态变化时刷新背包，让原版客户端立即收到更新后的 USE_EFFECTS
				boolean agileNow = TravellersModifiersManager.isModifierActive(player, player.getItemBySlot(EquipmentSlot.LEGS), TravellersModifiersManager.AGILE_RANGER_MODIFIER);
				Boolean agilePrev = AGILE_RANGER_STATE.put(player.getUUID(), agileNow);
				if (agilePrev != null && agilePrev != agileNow) {
					player.inventoryMenu.sendAllDataToRemote();
				}

				// 水上行走：仅向穿戴该修饰符的玩家定向下发脚下水面的隐形含水半砖，完全不改动世界方块
				tickWaterWalk(player);

				if (hasGear(player) && HINTED.add(player.getUUID()))
					player.sendOverlayMessage(Component.literal("潜行时按交换副手键，或按 G 打开暮色森林快捷菜单，可操作旅行者装备。"));
				if (player.isCreative() && CREATIVE_HINTED.add(player.getUUID()))
					player.sendOverlayMessage(Component.literal("创造模式可按 G / ESC 快捷按钮，或潜行按副手键打开暮色森林物品浏览器。"));
			}
		});
	}

	private static void tickWaterWalk(ServerPlayer player) {
		BlockState slab = TFBlockOverlay.waterWalkBlock();
		if (slab == null) return;
		WaterWalkState state = WATER_WALK_STATE.get(player.getUUID());
		ServerLevel level = player.level();
		boolean active = player.isAlive() && !player.isSpectator()
			&& TravellersModifiersManager.isModifierActive(player, TravellersModifiersManager.WATER_WALK_MODIFIER)
			&& TravellersGearLogic.isWaterWalking(player);

		if (state != null && !level.dimension().equals(state.dimension)) {
			state.virtualBlocks.clear();
			state.dimension = level.dimension();
		}

		if (!active) {
			if (state != null && !state.virtualBlocks.isEmpty()) {
				for (BlockPos pos : state.virtualBlocks) {
					player.connection.send(new ClientboundBlockUpdatePacket(pos, level.getBlockState(pos)));
				}
				state.virtualBlocks.clear();
			}
			return;
		}

		Set<BlockPos> desired = new HashSet<>();
		int bx = player.getBlockX();
		int bz = player.getBlockZ();
		int feetY = (int) Math.floor(player.getY() - 0.05);
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				for (int dy = 0; dy >= -1; dy--) {
					BlockPos candidate = new BlockPos(bx + dx, feetY + dy, bz + dz);
					if (isWalkableSurfaceWater(level, candidate)) {
						desired.add(candidate);
						break;
					}
				}
			}
		}

		if (desired.isEmpty() && (state == null || state.virtualBlocks.isEmpty())) return;
		if (state == null) {
			state = new WaterWalkState();
			state.dimension = level.dimension();
			WATER_WALK_STATE.put(player.getUUID(), state);
		}
		for (Iterator<BlockPos> it = state.virtualBlocks.iterator(); it.hasNext(); ) {
			BlockPos old = it.next();
			if (!desired.contains(old)) {
				player.connection.send(new ClientboundBlockUpdatePacket(old, level.getBlockState(old)));
				it.remove();
			}
		}
		for (BlockPos pos : desired) {
			if (state.virtualBlocks.add(pos)) {
				player.connection.send(new ClientboundBlockUpdatePacket(pos, slab));
			}
		}
	}

	private static boolean isWalkableSurfaceWater(ServerLevel level, BlockPos pos) {
		BlockState bs = level.getBlockState(pos);
		if (!bs.is(Blocks.WATER) || !level.getFluidState(pos).is(FluidTags.WATER)) return false;
		return !level.getFluidState(pos.above()).is(FluidTags.WATER);
	}

	private static TFInputGestures state(ServerPlayer player) { return INPUTS.computeIfAbsent(player.getUUID(), id -> new TFInputGestures()); }

	public static void input(ServerPlayer player, Input input) {
		TFInputGestures.Actions actions = state(player).input(input, player.tickCount, player.onGround());
		boolean moved = actions.jump()
			&& TravellersModifiersManager.isModifierActive(player, TravellersModifiersManager.DOUBLE_JUMP_MODIFIER)
			&& TravellersGearLogic.performDoubleJump(player);
		if (actions.left()) moved |= TravellersGearLogic.tryPerformSidestep(player, true);
		if (actions.right()) moved |= TravellersGearLogic.tryPerformSidestep(player, false);
		if (moved) player.connection.send(new ClientboundSetEntityMotionPacket(player));
	}

	public static boolean hasGear(ServerPlayer player) {
		for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET))
			if (player.getItemBySlot(slot).getItem() instanceof TravellersArmorItem) return true;
		return false;
	}

	public static boolean open(ServerPlayer player) {
		if (!player.isShiftKeyDown() || !player.isAlive() || player.isSpectator()) return false;
		if (player.isCreative()) {
			openCreativeMenu(player);
			return true;
		}
		if (!hasControls(player)) return false;
		openEquipmentMenu(player);
		return true;
	}

	public static void openCreativeMenu(ServerPlayer player) {
		openCreativeMenu(player, 0, "");
	}

	public static void openCreativeMenu(ServerPlayer player, int initialTab, String query) {
		Component title = TFCreativeMenu.menuTitle(initialTab, query);
		player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new TFCreativeMenu(id, inventory, player, initialTab, query), title));
	}

	public static void openEquipmentMenu(ServerPlayer player) {
		player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new TFEquipmentMenu(id, inventory), Component.literal("旅行者装备")));
	}

	public static boolean hasControls(ServerPlayer player) {
		return hasGear(player) || player.getMainHandItem().is(twilightforest.init.TFItems.ORE_METER);
	}

	public static void action(ServerPlayer player, int slot) {
		if (slot == 8 && player.isCreative()) {
			openCreativeMenu(player);
			return;
		}
		switch (slot) {
			case 1 -> { TravellersArmorBeltItem.travellersTrySwapHotbar(player); player.inventoryMenu.broadcastChanges(); }
			case 2 -> {
				if (!TravellersModifiersManager.isModifierActive(player, TravellersModifiersManager.RED_THREAD_VISION_MODIFIER)) {
					player.sendOverlayMessage(Component.literal("请先佩戴装有「红线透视」修饰符的旅行者护目镜。"));
				} else {
					boolean next = !player.getAttachedOrCreate(TFDataAttachments.TRAVELLERS_GOGGLES_RED_THREAD_VISION);
					player.setAttached(TFDataAttachments.TRAVELLERS_GOGGLES_RED_THREAD_VISION, next);
					player.sendOverlayMessage(Component.literal(next ? "红线透视已开启" : "红线透视已关闭"));
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.4F, next ? 1.2F : 0.85F);
				}
			}
			case 3 -> CycleMapSlotPacket.handle(CycleMapSlotPacket.INSTANCE, new Context(player));
			case 5 -> WipeOreMeterPacket.handle(new WipeOreMeterPacket(InteractionHand.MAIN_HAND), new Context(player));
			default -> { return; }
		}
		player.closeContainer();
	}

	private record Context(ServerPlayer serverPlayer) implements PayloadContext {
		@Override public Player player() { return this.serverPlayer; }
		@Override public void enqueueWork(Runnable runnable) { runnable.run(); }
		@Override public Flow flow() { return Flow.SERVERBOUND; }
		@Override public PacketSender sender() { return ServerPlayNetworking.getSender(this.serverPlayer); }
	}
}
