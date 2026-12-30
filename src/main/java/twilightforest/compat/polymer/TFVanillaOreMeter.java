package twilightforest.compat.polymer;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import twilightforest.components.item.OreScannerData;
import twilightforest.init.TFDataComponents;
import twilightforest.item.OreMeterItem;

import java.util.*;

/**
 * 为纯原版客户端提供矿石计数器的扫描进度提示、结果播报与悬浮说明（Lore）展示，
 * 替代原客户端专属的 {@code OreMeterOverlay} HUD。
 */
public final class TFVanillaOreMeter {
	private TFVanillaOreMeter() {}

	public static void notifyProgress(ServerPlayer player, int progressTicks, int totalTicks) {
		if (progressTicks % 5 != 0) return;
		int pct = Math.min(100, Math.max(0, (int) Math.round(progressTicks * 100.0 / Math.max(1, totalTicks))));
		player.sendOverlayMessage(Component.literal("矿石计数器扫描中... " + pct + "%").withStyle(ChatFormatting.AQUA));
	}

	public static void notifyScanResult(ServerPlayer player, ItemStack stack, OreScannerData data) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
			SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5F, 1.25F);
		List<Map.Entry<String, Integer>> sorted = sortedResults(data);
		int range = OreMeterItem.getRange(stack);
		int chunkSide = range * 2 + 1;
		Component header = Component.literal(String.format("【矿石扫描完成】区块 (%d, %d) | %dx%d 区块 | 共 %d 方块",
			data.scannedChunk().x(), data.scannedChunk().z(), chunkSide, chunkSide, data.totalScannedBlocks()))
			.withStyle(ChatFormatting.GOLD);
		player.sendSystemMessage(header);
		if (sorted.isEmpty()) {
			player.sendSystemMessage(Component.literal("  未检测到目标矿石。").withStyle(ChatFormatting.GRAY));
			player.sendOverlayMessage(Component.literal("矿石扫描完成：未检测到目标矿石").withStyle(ChatFormatting.GRAY));
			return;
		}
		int shown = Math.min(8, sorted.size());
		for (int i = 0; i < shown; i++) {
			var e = sorted.get(i);
			player.sendSystemMessage(formatLine(e.getKey(), e.getValue(), data.totalScannedBlocks()));
		}
		if (sorted.size() > shown) {
			player.sendSystemMessage(Component.literal("  ... 其余 " + (sorted.size() - shown) + " 种请查看物品说明").withStyle(ChatFormatting.DARK_GRAY));
		}
		var top = sorted.getFirst();
		player.sendOverlayMessage(Component.literal("扫描完成：最多 ")
			.append(Component.translatable(top.getKey()))
			.append(" ×" + top.getValue() + "（共 " + sorted.size() + " 种）")
			.withStyle(ChatFormatting.GREEN));
	}

	public static void appendTooltip(List<Component> tooltip, ItemStack stack) {
		if (!(stack.getItem() instanceof OreMeterItem)) return;
		OreScannerData data = stack.get(TFDataComponents.ORE_DATA.value());
		if (data == null) {
			tooltip.add(Component.literal("右键扫描当前区块矿石，潜行右键切换范围").withStyle(ChatFormatting.DARK_GRAY));
			return;
		}
		int range = OreMeterItem.getRange(stack);
		int chunkSide = range * 2 + 1;
		tooltip.add(Component.literal(String.format("扫描区块 (%d, %d) [%dx%d]", data.scannedChunk().x(), data.scannedChunk().z(), chunkSide, chunkSide))
			.withStyle(ChatFormatting.GOLD));
		List<Map.Entry<String, Integer>> sorted = sortedResults(data);
		if (sorted.isEmpty()) {
			tooltip.add(Component.literal("未检测到目标矿石").withStyle(ChatFormatting.GRAY));
			return;
		}
		int shown = Math.min(8, sorted.size());
		for (int i = 0; i < shown; i++) {
			var e = sorted.get(i);
			tooltip.add(formatLine(e.getKey(), e.getValue(), data.totalScannedBlocks()));
		}
		if (sorted.size() > shown) {
			tooltip.add(Component.literal("... 另有 " + (sorted.size() - shown) + " 种矿石").withStyle(ChatFormatting.DARK_GRAY));
		}
	}

	static List<Map.Entry<String, Integer>> sortedResults(OreScannerData data) {
		return data.counts().entrySet().stream()
			.filter(e -> e.getValue() != null && e.getValue() > 0)
			.sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry::getKey))
			.toList();
	}

	private static Component formatLine(String translationKey, int count, int totalVolume) {
		double ratio = totalVolume > 0 ? (count * 100.0 / totalVolume) : 0.0;
		return Component.literal("• ").withStyle(ChatFormatting.DARK_GRAY)
			.append(Component.translatable(translationKey).withStyle(ChatFormatting.AQUA))
			.append(Component.literal(String.format(": %d (%.3f%%)", count, ratio)).withStyle(ChatFormatting.WHITE));
	}
}
