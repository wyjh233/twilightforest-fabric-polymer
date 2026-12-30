package twilightforest.compat.polymer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import eu.pb4.polymer.core.api.item.PolymerCreativeModeTabUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;
import twilightforest.TFCommon;
import twilightforest.TFRegistries;
import twilightforest.entity.MagicPaintingVariant;
import twilightforest.init.TFBlocks;
import twilightforest.init.TFCreativeTabs;
import twilightforest.init.TFDataComponents;
import twilightforest.init.TFItems;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 原版客户端专用的暮色森林物品浏览、中英文检索与创造取物界面（GENERIC_9x6 + 暮色专属标签页皮肤）。
 *
 * <p>支持通过 G 键快捷操作、ESC 暂停界面按钮、以及创造模式潜行+副手键打开；
 * 非创造模式严格只读，仅可浏览图鉴与检索。</p>
 */
public final class TFCreativeMenu extends AbstractContainerMenu {
	public static final int PAGE_SIZE = 45;
	public static final int TAB_COUNT = 5;
	public static final int TAB_SEARCH = 5;

	private static final int SLOT_TAB_BLOCKS = 0;
	private static final int SLOT_TAB_ITEMS = 1;
	private static final int SLOT_TAB_EQUIPMENT = 2;
	private static final int SLOT_TAB_FOOD = 3;
	private static final int SLOT_TAB_SPECIAL = 4;
	private static final int SLOT_SEARCH = 5;
	private static final int SLOT_PREV_PAGE = 6;
	private static final int SLOT_INFO = 7;
	private static final int SLOT_NEXT_PAGE = 8;

	private static final FontDescription GUI_FONT = new FontDescription.Resource(TFCommon.prefix("gui"));
	private static final char SHIFT_LEFT_EDGE = '\uE000';
	private static final char SHIFT_TO_TITLE = '\uE001';
	private static final char[] TAB_SKIN_GLYPHS = {'\uE010', '\uE011', '\uE012', '\uE013', '\uE014', '\uE015'};
	private static final String[] TAB_NAMES = {"暮色方块", "暮色物品", "暮色装备", "暮色食物", "魔法画与特殊物品", "搜索结果"};

	private static volatile Map<String, String> zhLang;
	private static volatile Map<String, String> enLang;

	private final SimpleContainer container = new SimpleContainer(54);
	private final List<List<ItemStack>> categories;
	private final Item[] tabIcons;
	private final boolean hasEquipmentControls;
	private int tab;
	private int page;
	private String query;
	private List<ItemStack> searchResults = List.of();

	public TFCreativeMenu(int id, Inventory inventory, ServerPlayer player) {
		this(id, inventory, player, 0, "");
	}

	public TFCreativeMenu(int id, Inventory inventory, ServerPlayer player, int initialTab, String initialQuery) {
		this(id, inventory,
			buildCategories(player.level().registryAccess(), player.level().enabledFeatures(), true),
			new Item[]{
				safeIcon(TFBlocks.NAGA_COURTYARD_MINIATURE_STRUCTURE.value().asItem(), Items.STONE_BRICKS),
				safeIcon(TFBlocks.TWILIGHT_PORTAL_MINIATURE_STRUCTURE.value().asItem(), Items.COMPASS),
				safeIcon(TFItems.KNIGHTMETAL_PICKAXE.value(), Items.IRON_PICKAXE),
				safeIcon(TFItems.COOKED_MEEF.value(), Items.COOKED_BEEF),
				safeIcon(TFItems.MAGIC_PAINTING.value(), Items.PAINTING)
			},
			TFVanillaControls.hasControls(player),
			initialTab,
			initialQuery);
	}

	/** 供单元测试直接构造分类列表使用。 */
	TFCreativeMenu(int id, Container playerInventory, List<List<ItemStack>> categories, boolean hasEquipmentControls) {
		this(id, playerInventory, categories,
			new Item[]{Items.STONE_BRICKS, Items.COMPASS, Items.IRON_PICKAXE, Items.COOKED_BEEF, Items.PAINTING},
			hasEquipmentControls, 0, "");
	}

	TFCreativeMenu(int id, Container playerInventory, List<List<ItemStack>> categories, boolean hasEquipmentControls, int initialTab, String initialQuery) {
		this(id, playerInventory, categories,
			new Item[]{Items.STONE_BRICKS, Items.COMPASS, Items.IRON_PICKAXE, Items.COOKED_BEEF, Items.PAINTING},
			hasEquipmentControls, initialTab, initialQuery);
	}

	private TFCreativeMenu(int id, Container playerInventory, List<List<ItemStack>> categories, Item[] tabIcons, boolean hasEquipmentControls, int initialTab, String initialQuery) {
		super(MenuType.GENERIC_9x6, id);
		this.categories = categories;
		this.tabIcons = tabIcons;
		this.hasEquipmentControls = hasEquipmentControls;
		this.query = initialQuery == null ? "" : initialQuery.trim();
		this.tab = Math.clamp(initialTab, 0, TAB_SEARCH);
		if (!this.query.isBlank()) {
			this.searchResults = filterCategories(this.categories, this.query);
			this.tab = TAB_SEARCH;
		} else if (this.tab == TAB_SEARCH) {
			this.tab = 0;
		}
		for (int i = 0; i < 54; i++) {
			this.addSlot(new DisplaySlot(this.container, i));
		}
		for (int i = 0; i < 27; i++) {
			this.addSlot(new Slot(playerInventory, i + 9, 0, 0));
		}
		for (int i = 0; i < 9; i++) {
			this.addSlot(new Slot(playerInventory, i, 0, 0));
		}
		this.refresh();
	}

	/** 构造附带自定义字体标签页背景皮肤的容器标题。 */
	public static Component menuTitle(int activeTab, String query) {
		int idx = Math.clamp(activeTab, 0, TAB_SKIN_GLYPHS.length - 1);
		String label = idx == TAB_SEARCH && query != null && !query.isBlank()
			? "搜索：" + (query.length() > 12 ? query.substring(0, 12) + "…" : query)
			: TAB_NAMES[idx];
		Component skin = Component.literal("" + SHIFT_LEFT_EDGE + TAB_SKIN_GLYPHS[idx] + SHIFT_TO_TITLE)
			.setStyle(Style.EMPTY.withFont(GUI_FONT).withColor(0xFFFFFF));
		Component text = Component.literal("暮色森林 · " + label)
			.setStyle(Style.EMPTY.withColor(0xF5E6A8));
		return Component.empty().append(skin).append(text);
	}

	public static List<List<ItemStack>> buildCategories(HolderLookup.Provider lookup, FeatureFlagSet features, boolean operator) {
		List<ItemStack> blocks = new ArrayList<>(PolymerCreativeModeTabUtils.getContentsFor(TFCreativeTabs.BLOCKS.value(), lookup, features, operator).main());
		for (ItemStack stack : PolymerCreativeModeTabUtils.getContentsFor(BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(CreativeModeTabs.BUILDING_BLOCKS), lookup, features, operator).main()) {
			Identifier key = BuiltInRegistries.ITEM.getKey(stack.getItem());
			if (key != null && key.getNamespace().equals(TFCommon.ID)) {
				blocks.add(stack.copy());
			}
		}

		List<ItemStack> items = new ArrayList<>(PolymerCreativeModeTabUtils.getContentsFor(TFCreativeTabs.ITEMS.value(), lookup, features, operator).main());
		List<ItemStack> equipment = new ArrayList<>(PolymerCreativeModeTabUtils.getContentsFor(TFCreativeTabs.EQUIPMENT.value(), lookup, features, operator).main());
		List<ItemStack> food = new ArrayList<>(PolymerCreativeModeTabUtils.getContentsFor(TFCreativeTabs.FOOD.value(), lookup, features, operator).main());

		List<ItemStack> special = new ArrayList<>();
		lookup.lookup(TFRegistries.Keys.MAGIC_PAINTINGS).ifPresent(reg -> reg.listElements()
			.sorted(Comparator.comparing(Holder::value, Comparator.comparingInt((MagicPaintingVariant v) -> v.height() * v.width()).thenComparing(MagicPaintingVariant::width)))
			.forEach(holder -> {
				ItemStack painting = new ItemStack(TFItems.MAGIC_PAINTING);
				painting.set(TFDataComponents.MAGIC_PAINTING_VARIANT.value(), holder);
				special.add(painting);
			}));

		Set<Item> covered = new HashSet<>();
		for (List<ItemStack> group : List.of(blocks, items, equipment, food, special)) {
			for (ItemStack s : group) covered.add(s.getItem());
		}
		for (Item item : BuiltInRegistries.ITEM) {
			Identifier key = BuiltInRegistries.ITEM.getKey(item);
			if (key != null && key.getNamespace().equals(TFCommon.ID) && !covered.contains(item)) {
				special.add(item.getDefaultInstance());
			}
		}

		return List.of(List.copyOf(blocks), List.copyOf(items), List.copyOf(equipment), List.copyOf(food), List.copyOf(special));
	}

	/** 支持中文译名、英文译名与物品 ID 的多关键字过滤。 */
	static List<ItemStack> filterCategories(List<List<ItemStack>> categories, String rawQuery) {
		if (rawQuery == null || rawQuery.isBlank()) return List.of();
		String[] tokens = rawQuery.trim().toLowerCase(Locale.ROOT).split("\\s+");
		List<ItemStack> matches = new ArrayList<>();
		for (List<ItemStack> category : categories) {
			for (ItemStack stack : category) {
				if (matchesTokens(stack, tokens)) {
					matches.add(stack);
				}
			}
		}
		return List.copyOf(matches);
	}

	static boolean matchesTokens(ItemStack stack, String[] tokens) {
		String searchable = searchableText(stack);
		for (String token : tokens) {
			if (!token.isEmpty() && !searchable.contains(token)) return false;
		}
		return true;
	}

	private static String searchableText(ItemStack stack) {
		StringBuilder sb = new StringBuilder();
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		if (id != null) sb.append(id.getPath()).append(' ').append(id).append(' ');
		String descKey = stack.getItem().getDescriptionId();
		String zh = langZh().get(descKey);
		if (zh != null) sb.append(zh).append(' ');
		String en = langEn().get(descKey);
		if (en != null) sb.append(en).append(' ');
		var customName = stack.get(DataComponents.CUSTOM_NAME);
		if (customName != null) sb.append(customName.getString()).append(' ');
		var paintingComp = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(TFCommon.prefix("magic_painting_variant"));
		if (paintingComp != null) {
			Object raw = stack.get(paintingComp);
			if (raw instanceof Holder<?> variant) {
				variant.unwrapKey().ifPresent(k -> {
					String p = k.identifier().getPath();
					sb.append(p).append(' ');
					String titleKey = "magic_painting." + k.identifier().getNamespace() + "." + p + ".title";
					if (langZh().containsKey(titleKey)) sb.append(langZh().get(titleKey)).append(' ');
					if (langEn().containsKey(titleKey)) sb.append(langEn().get(titleKey)).append(' ');
				});
			}
		}
		return sb.toString().toLowerCase(Locale.ROOT);
	}

	private static Map<String, String> langZh() {
		if (zhLang == null) zhLang = loadLang("assets/twilightforest/lang/zh_cn.json");
		return zhLang;
	}

	private static Map<String, String> langEn() {
		if (enLang == null) enLang = loadLang("assets/twilightforest/lang/en_us.json");
		return enLang;
	}

	private static Map<String, String> loadLang(String path) {
		try (InputStream in = TFCreativeMenu.class.getResourceAsStream("/" + path)) {
			if (in == null) return Map.of();
			JsonObject obj = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
			Map<String, String> map = new HashMap<>(obj.size());
			for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
				if (e.getValue().isJsonPrimitive()) map.put(e.getKey(), e.getValue().getAsString());
			}
			return Map.copyOf(map);
		} catch (IOException e) {
			return Map.of();
		}
	}

	public int currentTab() {
		return this.tab;
	}

	public int currentPage() {
		return this.page;
	}

	public String currentQuery() {
		return this.query;
	}

	public int currentItemCount() {
		return this.currentItems().size();
	}

	public int pageCount() {
		List<ItemStack> list = this.currentItems();
		return Math.max(1, (list.size() + PAGE_SIZE - 1) / PAGE_SIZE);
	}

	private List<ItemStack> currentItems() {
		if (this.tab == TAB_SEARCH) return this.searchResults;
		return this.categories.isEmpty() ? List.of() : this.categories.get(Math.clamp(this.tab, 0, this.categories.size() - 1));
	}

	private void refresh() {
		List<ItemStack> items = this.currentItems();
		int totalPages = this.pageCount();
		this.page = Math.clamp(this.page, 0, totalPages - 1);

		this.container.setItem(SLOT_TAB_BLOCKS, tabIcon(this.tabIcons[0], "暮色方块", this.tab == 0, this.categories.get(0).size()));
		this.container.setItem(SLOT_TAB_ITEMS, tabIcon(this.tabIcons[1], "暮色物品", this.tab == 1, this.categories.get(1).size()));
		this.container.setItem(SLOT_TAB_EQUIPMENT, tabIcon(this.tabIcons[2], "暮色装备", this.tab == 2, this.categories.get(2).size()));
		this.container.setItem(SLOT_TAB_FOOD, tabIcon(this.tabIcons[3], "暮色食物", this.tab == 3, this.categories.get(3).size()));
		this.container.setItem(SLOT_TAB_SPECIAL, tabIcon(this.tabIcons[4], "魔法画与特殊物品", this.tab == 4, this.categories.get(4).size()));

		ItemStack searchBtn = new ItemStack(Items.COMPASS);
		boolean searching = this.tab == TAB_SEARCH && !this.query.isBlank();
		searchBtn.set(DataComponents.CUSTOM_NAME, plain(searching ? "搜索：" + this.query + " (" + this.searchResults.size() + ")" : "搜索暮色物品（中/英文）", searching ? ChatFormatting.GREEN : ChatFormatting.AQUA));
		if (searching) searchBtn.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		searchBtn.set(DataComponents.LORE, new ItemLore(searching
			? List.of(plain("左键修改搜索词 | 右键清除搜索", ChatFormatting.YELLOW))
			: List.of(plain("点击输入中文/英文/ID 搜索全部暮色物品", ChatFormatting.GRAY))));
		this.container.setItem(SLOT_SEARCH, searchBtn);

		this.container.setItem(SLOT_PREV_PAGE, this.page > 0 ? navIcon(Items.ARROW, "上一页 (" + this.page + "/" + totalPages + ")") : filler());

		ItemStack info = new ItemStack(this.hasEquipmentControls ? Items.SPYGLASS : Items.BOOK);
		info.set(DataComponents.CUSTOM_NAME, plain("第 " + (this.page + 1) + " / " + totalPages + " 页", ChatFormatting.GOLD));
		List<Component> infoLore = new ArrayList<>();
		if (this.hasEquipmentControls) infoLore.add(plain("左键切换至「旅行者装备操作栏」", ChatFormatting.AQUA));
		infoLore.add(plain("按 G / ESC「暮色森林」按钮或潜行+副手键打开", ChatFormatting.GRAY));
		infoLore.add(plain("创造模式：左键取 1 个 | 右键/中键/Shift 取整组", ChatFormatting.YELLOW));
		info.set(DataComponents.LORE, new ItemLore(infoLore));
		this.container.setItem(SLOT_INFO, info);

		this.container.setItem(SLOT_NEXT_PAGE, this.page + 1 < totalPages ? navIcon(Items.ARROW, "下一页 (" + (this.page + 2) + "/" + totalPages + ")") : filler());

		int start = this.page * PAGE_SIZE;
		for (int i = 0; i < PAGE_SIZE; i++) {
			int idx = start + i;
			this.container.setItem(9 + i, idx < items.size() ? items.get(idx).copy() : ItemStack.EMPTY);
		}
		this.broadcastChanges();
	}

	@Override
	public void clicked(int slotId, int button, ContainerInput input, Player player) {
		if (slotId >= 0 && slotId < 54) {
			int prevTab = this.tab;
			String prevQuery = this.query;
			this.handleDisplayClick(slotId, button, input, player.isCreative(),
				stack -> player.getInventory().add(stack),
				() -> { if (player instanceof ServerPlayer sp) TFVanillaControls.openEquipmentMenu(sp); },
				() -> { if (player instanceof ServerPlayer sp) TFVanillaDialogs.openSearchDialog(sp, this.query); });
			if ((prevTab != this.tab || !Objects.equals(prevQuery, this.query)) && player instanceof ServerPlayer sp && sp.containerMenu == this) {
				// 实时刷新窗口标题，切换顶部高亮标签页皮肤，同时保留手持物品与槽位内容
				sp.connection.send(new ClientboundOpenScreenPacket(this.containerId, MenuType.GENERIC_9x6, menuTitle(this.tab, this.query)));
				this.sendAllDataToRemote();
			}
			return;
		}
		super.clicked(slotId, button, input, player);
	}

	void handleDisplayClick(int slotId, int button, ContainerInput input, boolean creative,
	                        java.util.function.Consumer<ItemStack> addToInventory, Runnable openEquipment) {
		this.handleDisplayClick(slotId, button, input, creative, addToInventory, openEquipment, () -> {});
	}

	void handleDisplayClick(int slotId, int button, ContainerInput input, boolean creative,
	                        java.util.function.Consumer<ItemStack> addToInventory, Runnable openEquipment, Runnable openSearch) {
		if (slotId >= 0 && slotId < 9) {
			if (slotId == SLOT_SEARCH && input == ContainerInput.PICKUP) {
				if (button == 1 && !this.query.isBlank()) {
					this.query = "";
					this.searchResults = List.of();
					this.tab = 0;
					this.page = 0;
					this.refresh();
				} else if (button == 0) {
					openSearch.run();
				}
				return;
			}
			if (input == ContainerInput.PICKUP && button == 0) {
				if (slotId >= SLOT_TAB_BLOCKS && slotId <= SLOT_TAB_SPECIAL) {
					this.tab = slotId;
					this.query = "";
					this.searchResults = List.of();
					this.page = 0;
					this.refresh();
				} else if (slotId == SLOT_PREV_PAGE && this.page > 0) {
					this.page--;
					this.refresh();
				} else if (slotId == SLOT_NEXT_PAGE && this.page + 1 < this.pageCount()) {
					this.page++;
					this.refresh();
				} else if (slotId == SLOT_INFO && this.hasEquipmentControls) {
					openEquipment.run();
				}
			}
			return;
		}
		if (slotId >= 9 && slotId < 54) {
			// 非创造模式严格只读，防止刷物品
			if (!creative) return;
			ItemStack template = this.container.getItem(slotId);
			if (template.isEmpty()) {
				if (input == ContainerInput.PICKUP && !this.getCarried().isEmpty()) {
					this.setCarried(ItemStack.EMPTY);
				}
				return;
			}
			if (input == ContainerInput.QUICK_MOVE) {
				addToInventory.accept(template.copyWithCount(template.getMaxStackSize()));
				this.broadcastChanges();
				return;
			}
			if (input == ContainerInput.CLONE || (input == ContainerInput.PICKUP && button == 1)) {
				this.setCarried(template.copyWithCount(template.getMaxStackSize()));
				this.broadcastChanges();
				return;
			}
			if (input == ContainerInput.PICKUP && button == 0) {
				ItemStack carried = this.getCarried();
				if (carried.isEmpty()) {
					this.setCarried(template.copyWithCount(1));
				} else if (ItemStack.isSameItemSameComponents(carried, template)) {
					carried.setCount(Math.min(carried.getMaxStackSize(), carried.getCount() + 1));
				} else {
					this.setCarried(template.copyWithCount(1));
				}
				this.broadcastChanges();
			}
		}
	}

	@Override
	public ItemStack quickMoveStack(Player player, int slot) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player player) {
		return player.isAlive() && !player.isSpectator();
	}

	private static Item safeIcon(Item preferred, Item fallback) {
		if (preferred == null || preferred == Items.AIR) return fallback;
		return preferred.builtInRegistryHolder().areComponentsBound() ? preferred : fallback;
	}

	private static ItemStack tabIcon(Item item, String title, boolean selected, int count) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.CUSTOM_NAME, plain((selected ? "▶ " : "") + title + " (" + count + ")", selected ? ChatFormatting.GREEN : ChatFormatting.WHITE));
		if (selected) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		return stack;
	}

	private static ItemStack navIcon(Item item, String title) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.CUSTOM_NAME, plain(title, ChatFormatting.YELLOW));
		return stack;
	}

	private static ItemStack filler() {
		ItemStack stack = new ItemStack(Items.STAINED_GLASS_PANE.gray());
		stack.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
		return stack;
	}

	private static Component plain(String text, ChatFormatting color) {
		return Component.literal(text).setStyle(Style.EMPTY.withColor(color).withItalic(false));
	}

	private static final class DisplaySlot extends Slot {
		DisplaySlot(Container container, int slot) {
			super(container, slot, 0, 0);
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			return false;
		}

		@Override
		public boolean mayPickup(Player player) {
			return false;
		}
	}
}
