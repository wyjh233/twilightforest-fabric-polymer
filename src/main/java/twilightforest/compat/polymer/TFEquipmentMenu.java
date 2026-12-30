package twilightforest.compat.polymer;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import twilightforest.init.TFDataAttachments;

/** 使用原版容器按钮选择能力；按钮与背包槽位均不能被当作物品取走。 */
public final class TFEquipmentMenu extends AbstractContainerMenu {
	private final SimpleContainer icons = new SimpleContainer(9);

	public TFEquipmentMenu(int id, Inventory inventory) {
		super(MenuType.GENERIC_9x1, id);
		boolean redThreadOn = inventory.player.getAttachedOrCreate(TFDataAttachments.TRAVELLERS_GOGGLES_RED_THREAD_VISION);
		for (int i = 0; i < 9; i++) {
			Item item = switch (i) {
				case 1 -> Items.LEATHER;
				case 2 -> redThreadOn ? Items.REDSTONE : Items.GUNPOWDER;
				case 3 -> Items.FILLED_MAP;
				case 5 -> Items.IRON_PICKAXE;
				case 7 -> Items.SPYGLASS;
				case 8 -> inventory.player.isCreative() ? Items.CHEST : Items.STAINED_GLASS_PANE.gray();
				default -> Items.STAINED_GLASS_PANE.gray();
			};
			String text = switch (i) {
				case 1 -> "交换快捷栏";
				case 2 -> redThreadOn ? "红线透视：已开启（点击关闭）" : "红线透视：已关闭（点击开启）";
				case 3 -> "切换护目镜地图";
				case 5 -> "清空手持矿石计数器";
				case 7 -> "护目镜拿在手中右键观察；潜行右键佩戴";
				case 8 -> inventory.player.isCreative() ? "返回暮色森林物品浏览器" : " ";
				default -> " ";
			};
			ItemStack stack = new ItemStack(item);
			stack.set(DataComponents.CUSTOM_NAME, Component.literal(text).withStyle(i == 2 ? (redThreadOn ? ChatFormatting.RED : ChatFormatting.GRAY) : ChatFormatting.WHITE));
			this.icons.setItem(i, stack);
			this.addSlot(new ReadOnlySlot(this.icons, i));
		}
		for (int i = 0; i < 27; i++) this.addSlot(new ReadOnlySlot(inventory, i + 9));
		for (int i = 0; i < 9; i++) this.addSlot(new ReadOnlySlot(inventory, i));
	}

	@Override public void clicked(int slot, int button, ContainerInput input, Player player) {
		if (input == ContainerInput.PICKUP && button == 0 && player instanceof ServerPlayer serverPlayer && this.stillValid(player))
			TFVanillaControls.action(serverPlayer, slot);
	}
	@Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
	@Override public boolean stillValid(Player player) { return player instanceof ServerPlayer server && TFVanillaControls.hasControls(server); }

	private static final class ReadOnlySlot extends Slot {
		ReadOnlySlot(net.minecraft.world.Container container, int slot) { super(container, slot, 0, 0); }
		@Override public boolean mayPlace(ItemStack stack) { return false; }
		@Override public boolean mayPickup(Player player) { return false; }
	}
}
