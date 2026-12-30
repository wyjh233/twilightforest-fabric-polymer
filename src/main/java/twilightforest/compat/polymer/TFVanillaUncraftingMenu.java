package twilightforest.compat.polymer;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import twilightforest.inventory.UncraftingMenu;

import java.util.List;

/** 只翻译显示与点击位置，拆解、重组、经验校验均交给原来的菜单。 */
public final class TFVanillaUncraftingMenu extends AbstractContainerMenu {
	private static final int SLOT_XP_INFO = 4;
	private final UncraftingMenu delegate;
	private final SimpleContainer decoration = new SimpleContainer(54);

	public TFVanillaUncraftingMenu(int id, Inventory inventory, Level level, ContainerLevelAccess access) {
		super(MenuType.GENERIC_9x6, id);
		this.delegate = new UncraftingMenu(id, inventory, level, access);
		for (int client = 0; client < 90; client++) {
			int server = TFMenuLayout.serverSlot(client);
			if (server >= 0) this.addSlot(new MirroredSlot(this.delegate.getSlot(server)));
			else {
				ItemStack icon = new ItemStack(Items.STAINED_GLASS_PANE.gray());
				icon.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
				int operation = TFMenuLayout.operation(client);
				if (operation >= 0) {
					icon = new ItemStack(Items.ARROW);
					String[] labels = {"下一拆解配方", "上一拆解配方", "下一种材料", "上一种材料", "下一重组配方", "上一重组配方"};
					icon.set(DataComponents.CUSTOM_NAME, Component.literal(labels[operation]).withStyle(ChatFormatting.YELLOW));
				}
				this.decoration.setItem(client, icon);
				this.addSlot(new Slot(this.decoration, client, 0, 0) {
					@Override public boolean mayPlace(ItemStack stack) { return false; }
					@Override public boolean mayPickup(Player player) { return false; }
				});
			}
		}
		this.refreshXpInfo();
	}

	private void refreshXpInfo() {
		int uncraft = this.delegate.uncraftingCost();
		int recraft = this.delegate.recraftingCost();
		ItemStack bottle = new ItemStack(Items.EXPERIENCE_BOTTLE);
		bottle.set(DataComponents.CUSTOM_NAME, Component.literal("拆解台经验消耗").withStyle(ChatFormatting.GREEN));
		bottle.set(DataComponents.LORE, new ItemLore(List.of(
			Component.literal("拆解所需经验：" + (uncraft > 0 ? uncraft + " 级" : "无 / 不可拆解")).withStyle(uncraft > 0 ? ChatFormatting.YELLOW : ChatFormatting.GRAY),
			Component.literal("重组所需经验：" + (recraft > 0 ? recraft + " 级" : "无")).withStyle(recraft > 0 ? ChatFormatting.AQUA : ChatFormatting.GRAY),
			Component.literal("左上角放入物品，底部箭头切换配方与材料").withStyle(ChatFormatting.DARK_GRAY)
		)));
		this.decoration.setItem(SLOT_XP_INFO, bottle);
	}

	@Override
	public void clicked(int slot, int button, ContainerInput input, Player player) {
		int operation = TFMenuLayout.operation(slot);
		if (operation >= 0) {
			if (input == ContainerInput.PICKUP && button == 0 && this.stillValid(player)) {
				this.delegate.cycleOperation(operation);
				this.refreshXpInfo();
				player.sendOverlayMessage(Component.literal("拆解经验：" + this.delegate.uncraftingCost() + "；重组经验：" + this.delegate.recraftingCost()));
				this.broadcastChanges();
			}
			return;
		}
		int server = TFMenuLayout.serverSlot(slot);
		if (server < 0 && slot != SLOT_CLICKED_OUTSIDE) return;
		this.delegate.setCarried(this.getCarried());
		this.delegate.clicked(slot == SLOT_CLICKED_OUTSIDE ? slot : server, button, input, player);
		this.setCarried(this.delegate.getCarried());
		this.refreshXpInfo();
		this.broadcastChanges();
	}

	@Override
	public ItemStack quickMoveStack(Player player, int client) {
		int server = TFMenuLayout.serverSlot(client);
		if (server < 0) return ItemStack.EMPTY;
		ItemStack result = this.delegate.quickMoveStack(player, server);
		this.refreshXpInfo();
		this.broadcastChanges();
		return result;
	}

	@Override
	public boolean stillValid(Player player) { return this.delegate.stillValid(player); }

	@Override
	public void removed(Player player) {
		super.removed(player);
		this.delegate.setCarried(ItemStack.EMPTY);
		this.delegate.removed(player);
	}

	private static final class MirroredSlot extends Slot {
		private final Slot original;
		private MirroredSlot(Slot original) {
			super(original.container, original.getContainerSlot(), 0, 0);
			this.original = original;
		}
		@Override public ItemStack getItem() { return this.original.getItem(); }
		@Override public boolean mayPlace(ItemStack stack) { return this.original.mayPlace(stack); }
		@Override public boolean mayPickup(Player player) { return this.original.mayPickup(player); }
		@Override public void set(ItemStack stack) { this.original.set(stack); }
		@Override public int getMaxStackSize(ItemStack stack) { return this.original.getMaxStackSize(stack); }
	}
}
