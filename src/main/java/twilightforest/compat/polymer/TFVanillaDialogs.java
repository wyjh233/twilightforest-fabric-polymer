package twilightforest.compat.polymer;

import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.*;
import net.minecraft.server.dialog.action.CustomAll;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;
import twilightforest.TFCommon;

import java.util.List;
import java.util.Optional;

/**
 * 处理 MC 26.3 原生快捷操作菜单（G 键 / ESC 暂停菜单按钮）及暮色物品搜索对话框的回调。
 */
public final class TFVanillaDialogs {
	public static final Identifier ACTION_OPEN_CREATIVE = TFCommon.prefix("open_creative");
	public static final Identifier ACTION_SEARCH_ITEMS = TFCommon.prefix("search_items");
	public static final Identifier ACTION_OPEN_EQUIPMENT = TFCommon.prefix("open_equipment");
	public static final Identifier ACTION_TOGGLE_RED_THREAD = TFCommon.prefix("toggle_red_thread");
	public static final Identifier ACTION_SWAP_HOTBAR = TFCommon.prefix("swap_hotbar");
	public static final Identifier ACTION_CYCLE_MAP = TFCommon.prefix("cycle_map");

	private TFVanillaDialogs() {}

	public static void openSearchDialog(ServerPlayer player, String currentQuery) {
		String initial = currentQuery == null ? "" : currentQuery;
		CommonDialogData common = new CommonDialogData(
			Component.literal("搜索暮色森林物品"),
			Optional.of(Component.literal("搜索暮色物品")),
			true,
			false,
			DialogAction.CLOSE,
			List.of(new PlainMessage(Component.literal("输入中文名、英文名或物品 ID 关键字（支持空格分隔多关键词），回车或点击下方按钮立即筛选。"), 240)),
			List.of(new Input("query", new TextInput(220, Component.literal("关键字"), true, initial, 64, Optional.empty())))
		);
		ActionButton searchBtn = new ActionButton(
			new CommonButtonData(Component.literal("搜索物品"), Optional.of(Component.literal("按关键字筛选全部暮色物品")), 140),
			Optional.of(new CustomAll(ACTION_SEARCH_ITEMS, Optional.empty()))
		);
		ActionButton clearBtn = new ActionButton(
			new CommonButtonData(Component.literal("清除搜索并返回"), Optional.of(Component.literal("返回全部分类浏览")), 140),
			Optional.of(new CustomAll(ACTION_OPEN_CREATIVE, Optional.empty()))
		);
		MultiActionDialog dialog = new MultiActionDialog(common, List.of(searchBtn, clearBtn), Optional.empty(), 2);
		player.openDialog(Holder.direct(dialog));
	}

	public static void handleAction(ServerPlayer player, Identifier id, @Nullable Tag payload) {
		if (!player.isAlive() || player.isSpectator()) return;
		String query = extractQuery(payload);
		if (id.equals(ACTION_OPEN_CREATIVE)) {
			if (!query.isBlank()) {
				TFVanillaControls.openCreativeMenu(player, TFCreativeMenu.TAB_SEARCH, query);
			} else {
				TFVanillaControls.openCreativeMenu(player, 0, "");
			}
		} else if (id.equals(ACTION_SEARCH_ITEMS)) {
			if (query.isBlank()) {
				TFVanillaControls.openCreativeMenu(player, 0, "");
			} else {
				TFVanillaControls.openCreativeMenu(player, TFCreativeMenu.TAB_SEARCH, query);
			}
		} else if (id.equals(ACTION_OPEN_EQUIPMENT)) {
			if (TFVanillaControls.hasControls(player)) {
				TFVanillaControls.openEquipmentMenu(player);
			} else {
				player.sendOverlayMessage(Component.literal("请先穿戴旅行者装备或手持矿石计数器。"));
			}
		} else if (id.equals(ACTION_TOGGLE_RED_THREAD)) {
			TFVanillaControls.action(player, 2);
		} else if (id.equals(ACTION_SWAP_HOTBAR)) {
			TFVanillaControls.action(player, 1);
		} else if (id.equals(ACTION_CYCLE_MAP)) {
			TFVanillaControls.action(player, 3);
		}
	}

	static String extractQuery(@Nullable Tag payload) {
		if (payload instanceof CompoundTag compound) {
			return compound.getStringOr("query", "").trim();
		}
		return "";
	}
}
