package twilightforest.compat.polymer;

import eu.pb4.polymer.common.api.PolymerCommonUtils;
import eu.pb4.polymer.core.api.item.PolymerItem;
import eu.pb4.polymer.core.api.item.PolymerItemUtils;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.DimensionType;
import org.jetbrains.annotations.Nullable;
import twilightforest.TFCommon;
import twilightforest.block.AbstractSkullCandleBlock;
import twilightforest.block.TrollsteinnBlock;
import twilightforest.components.item.CandelabraData;
import twilightforest.components.item.JarLid;
import twilightforest.components.item.PotionFlaskComponent;
import twilightforest.components.item.SkullCandles;
import twilightforest.init.TFDataComponents;
import twilightforest.init.custom.TravellersModifiersManager;
import twilightforest.item.MoonDialItem;
import twilightforest.item.MoonwormQueenItem;
import twilightforest.item.OreMeterItem;
import twilightforest.item.PotionFlaskItem;
import twilightforest.item.travellers_gear.TravellersGogglesItem;
import twilightforest.tags.TFDimensionTypeTags;

import java.util.*;

/**
 * 为 Twilight Forest 物品提供原版客户端替代物、动态外观属性与模型。
 *
 * <p>客户端物品类型只决定基础渲染/堆叠行为；真正的贴图通过
 * {@code minecraft:item_model} 指向资源包中的模组物品定义，动态外观状态则通过
 * {@code minecraft:custom_model_data} 的标准字段传达给原版客户端。</p>
 */
public final class TFItemOverlay implements PolymerItem {
	public static final TFItemOverlay INSTANCE = new TFItemOverlay();

	public static final int FLAG_THROWN_PROJECTILE = 0;
	public static final int FLAG_HAS_TRAVELLERS_GLOVES = 1;
	public static final int FLAG_FLASK_CONTENTS = 2;
	public static final int FLAG_MOONWORM_PULSE = 3;
	public static final int FLAG_ORE_METER_FLASH = 4;
	public static final int FLAG_TROLLSTEINN_LIGHT = 5;
	public static final int FLAG_TRAVELLERS_MODIFIER_BASE = 6;

	public static final int FLOAT_CASKET_DAMAGE = 0;
	public static final int FLOAT_POTION_FLASK_DOSAGE = 1;
	public static final int FLOAT_POTION_FLASK_DAMAGE = 2;
	public static final int FLOAT_MOON_DIAL_PHASE = 3;

	public static final int STRING_PRIMARY = 0;
	public static final int COLOR_POTION_FLASK = 0;

	public static final ResourceKey<EquipmentAsset> GOGGLES_DOWN_ASSET =
		ResourceKey.create(EquipmentAssets.ROOT_ID, TFCommon.prefix("travellers_goggles_down"));

	/** 所有旅行者可插槽修饰符的规范名称表，保证资源包条件索引与服务端写入索引严格对齐。 */
	private static final List<String> TRAVELLERS_MODIFIER_NAMES = List.of(
		"agile_ranger",
		"all_night_goggles",
		"aquatic_agility",
		"arrow_magnetism",
		"auto_repair",
		"double_jump",
		"efficient_eater",
		"gradual_glide",
		"haste",
		"item_display",
		"perfect_dodge",
		"red_thread_vision",
		"side_step",
		"slimy_soles",
		"stealth",
		"straight_ahead",
		"swap_hotbar",
		"unrestrained",
		"water_walk"
	);

	private final Set<Identifier> availableDefinitions = new HashSet<>();

	private TFItemOverlay() {
	}

	public static int travellersModifierFlagIndex(String modifierName) {
		int idx = TRAVELLERS_MODIFIER_NAMES.indexOf(modifierName);
		return idx < 0 ? -1 : FLAG_TRAVELLERS_MODIFIER_BASE + idx;
	}

	public static void registerAll() {
		for (Item item : BuiltInRegistries.ITEM) {
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			if (id == null || !id.getNamespace().equals(TFCommon.ID)) {
				continue;
			}
			if (hasResource("assets/" + id.getNamespace() + "/items/" + id.getPath() + ".json")) {
				INSTANCE.availableDefinitions.add(id);
			}
			PolymerItemUtils.registerOverlay(item, INSTANCE);
		}
		// 敏捷游侠（AGILE_RANGER）修饰符对原版弓/弩及暮色弓/月光蠕虫女王生效：在出站物品中覆写 USE_EFFECTS 使纯原版客户端拉弓不减速。
		PolymerItemUtils.CONTEXT_ITEM_CHECK.register((itemInstance, context) ->
			isAgileRangerApplicable(itemInstance, PolymerCommonUtils.getPlayer(context)));
		PolymerItemUtils.ITEM_MODIFICATION_EVENT.register((original, out, context) -> {
			if (isAgileRangerApplicable(original, PolymerCommonUtils.getPlayer(context))) {
				var cur = out.getOrDefault(DataComponents.USE_EFFECTS, net.minecraft.world.item.component.UseEffects.DEFAULT);
				out.set(DataComponents.USE_EFFECTS, new net.minecraft.world.item.component.UseEffects(true, cur.interactVibrations(), 1.0F));
			}
			return out;
		});
		TFCommon.LOGGER.info("已注册 {} 个带资源模型的物品映射", INSTANCE.availableDefinitions.size());
	}

	static boolean isAgileRangerApplicable(net.minecraft.world.item.ItemInstance item, @Nullable ServerPlayer player) {
		if (player == null || player.isPassenger()) return false;
		ItemStack legs = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.LEGS);
		if (!TravellersModifiersManager.isModifierActive(player, legs, TravellersModifiersManager.AGILE_RANGER_MODIFIER)) return false;
		boolean legal = (item.typeHolder().value() instanceof ProjectileWeaponItem
			|| item.is(twilightforest.tags.TFItemTags.TRAVELLERS_AGILE_RANGER_WHITELISTED))
			&& !item.is(twilightforest.tags.TFItemTags.TRAVELLERS_AGILE_RANGER_BLACKLISTED);
		return legal;
	}

	/** 该物品是否拥有资源包中的原版物品定义，可直接作为虚拟展示模型。 */
	public static boolean hasDefinition(Item item) {
		Identifier id = BuiltInRegistries.ITEM.getKey(item);
		return id != null && id.getNamespace().equals(TFCommon.ID) && INSTANCE.availableDefinitions.contains(id);
	}

	@Override
	public Item getPolymerItem(ItemStack stack, PacketContext context) {
		Item item = stack.getItem();
		if (item instanceof TravellersGogglesItem && TravellersGogglesItem.canObserve(stack)) return Items.SPYGLASS;
		if (item instanceof twilightforest.item.MagicMapItem || item instanceof twilightforest.item.MazeMapItem) {
			return Items.FILLED_MAP;
		}
		if (item instanceof BlockItem) {
			// 对齐 PolymerBlockItem：使用无客户端副作用的载体，避免仙人掌/藤蔓/树苗/音符盒等错误放置预测与音效
			return Items.TRIAL_KEY;
		}
		if (item instanceof SpawnEggItem) {
			return Items.PIG_SPAWN_EGG;
		}
		if (stack.is(ItemTags.SWORDS)) {
			return Items.IRON_SWORD;
		}
		if (stack.is(ItemTags.PICKAXES)) {
			return Items.IRON_PICKAXE;
		}
		if (stack.is(ItemTags.AXES)) {
			return Items.IRON_AXE;
		}
		if (stack.is(ItemTags.SHOVELS)) {
			return Items.IRON_SHOVEL;
		}
		if (stack.is(ItemTags.HOES)) {
			return Items.IRON_HOE;
		}
		if (item instanceof BowItem) {
			return Items.BOW;
		}
		if (item instanceof CrossbowItem) {
			return Items.CROSSBOW;
		}
		if (item instanceof FishingRodItem) {
			return Items.FISHING_ROD;
		}
		if (item instanceof ShieldItem) {
			return Items.SHIELD;
		}
		if (item instanceof ArrowItem) {
			return Items.ARROW;
		}
		if (item instanceof TridentItem) {
			return Items.TRIDENT;
		}
		if (item instanceof BoatItem) {
			return Items.OAK_BOAT;
		}
		if (item instanceof MinecartItem) {
			return Items.MINECART;
		}
		if (item instanceof BucketItem) {
			return Items.BUCKET;
		}
		if (item instanceof PotionItem) {
			return Items.POTION;
		}
		if (stack.has(DataComponents.JUKEBOX_PLAYABLE)) {
			return Items.MUSIC_DISC_13;
		}
		if (stack.is(ItemTags.SIGNS) || stack.is(ItemTags.HANGING_SIGNS)) {
			return Items.OAK_SIGN;
		}

		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		if (equippable != null && equippable.assetId().isPresent()) {
			boolean dyeable = item instanceof twilightforest.item.ArcticArmorItem || stack.has(DataComponents.DYED_COLOR) || stack.is(ItemTags.CAULDRON_CAN_REMOVE_DYE);
			return switch (equippable.slot()) {
				case HEAD -> dyeable ? Items.LEATHER_HELMET : Items.IRON_HELMET;
				case CHEST -> dyeable ? Items.LEATHER_CHESTPLATE : Items.IRON_CHESTPLATE;
				case LEGS -> dyeable ? Items.LEATHER_LEGGINGS : Items.IRON_LEGGINGS;
				case FEET -> dyeable ? Items.LEATHER_BOOTS : Items.IRON_BOOTS;
				default -> Items.PAPER;
			};
		}
		if (stack.has(DataComponents.FOOD)) {
			return Items.APPLE;
		}
		return Items.PAPER;
	}

	@Nullable
	@Override
	public Identifier getPolymerItemModel(ItemStack stack, PacketContext context, HolderLookup.Provider lookup) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		if (id != null && id.getNamespace().equals(TFCommon.ID) && this.availableDefinitions.contains(id)) {
			return id;
		}
		return stack.get(DataComponents.ITEM_MODEL);
	}

	@Override
	public void modifyBasePolymerItemStack(ItemStack out, ItemStack stack, PacketContext context, HolderLookup.Provider lookup) {
		TFClientItemComponents.transform(out, context);
		ServerPlayer player = PolymerCommonUtils.getPlayer(context);
		applyVisualCustomModelData(out, stack, player, lookup);

		// 旅行者护目镜放大时切换到镜片拉下外观
		if (stack.getItem() instanceof TravellersGogglesItem && isGogglesZooming(stack, player)) {
			Equippable eq = out.get(DataComponents.EQUIPPABLE);
			if (eq != null) {
				out.set(DataComponents.EQUIPPABLE, new Equippable(
					eq.slot(), eq.equipSound(), Optional.of(GOGGLES_DOWN_ASSET), eq.cameraOverlay(),
					eq.allowedEntities(), eq.dispensable(), eq.swappable(), eq.damageOnHurt(),
					eq.equipOnInteract(), eq.canBeSheared(), eq.shearingSound()));
			}
		}

		// 药水烧瓶：空瓶禁用喝药动画；盛有药水时锁定堆叠上限为 1 并用耐久条展示剩余剂次
		if (stack.getItem() instanceof PotionFlaskItem) {
			PotionFlaskComponent flask = stack.getOrDefault(TFDataComponents.POTION_FLASK_CONTENTS.value(), PotionFlaskComponent.EMPTY);
			if (flask.doses() <= 0 || flask.potion() == net.minecraft.world.item.alchemy.PotionContents.EMPTY) {
				out.remove(DataComponents.CONSUMABLE);
			} else {
				out.set(DataComponents.MAX_STACK_SIZE, 1);
				out.set(DataComponents.MAX_DAMAGE, PotionFlaskItem.DOSES);
				out.set(DataComponents.DAMAGE, Math.clamp(PotionFlaskItem.DOSES - flask.doses(), 0, PotionFlaskItem.DOSES));
			}
		} else if (!isNativeContinuousUseItem(out.getItem())) {
			// 客户端必须进入使用状态，才能在松开右键时发送停止使用消息；原生弓/盾/望远镜等不再重复叠加 CONSUMABLE。
			int duration = player == null ? 0 : stack.getUseDuration(player);
			if (duration > 0 && !out.has(DataComponents.CONSUMABLE)) {
				out.set(DataComponents.CONSUMABLE, new net.minecraft.world.item.component.Consumable(
					duration / 20.0F, stack.getUseAnimation(), BuiltInRegistries.SOUND_EVENT.wrapAsHolder(net.minecraft.sounds.SoundEvents.EMPTY),
					false, List.of()));
			}
		}
		Rarity rarity = out.get(DataComponents.RARITY);
		if (rarity != null && rarity.ordinal() > Rarity.EPIC.ordinal()) {
			out.set(DataComponents.RARITY, Rarity.EPIC);
		}

		ItemAttributeModifiers modifiers = out.get(DataComponents.ATTRIBUTE_MODIFIERS);
		if (modifiers != null) {
			List<ItemAttributeModifiers.Entry> entries = modifiers.modifiers().stream()
				.filter(entry -> !isPolymerAttribute(entry.attribute()))
				.toList();
			if (entries.size() != modifiers.modifiers().size()) {
				out.set(DataComponents.ATTRIBUTE_MODIFIERS, new ItemAttributeModifiers(entries));
			}
		}

		this.convertNested(out, DataComponents.CONTAINER, context, lookup);
		this.convertNested(out, DataComponents.BUNDLE_CONTENTS, context, lookup);
		this.convertNested(out, DataComponents.CHARGED_PROJECTILES, context, lookup);
	}

	/** 填充所有由服务端驱动的动态物品外观 CustomModelData（同时供物品同步和虚拟展示项复用）。 */
	public static void applyVisualCustomModelData(ItemStack out, ItemStack stack, @Nullable ServerPlayer player, @Nullable HolderLookup.Provider lookup) {
		CustomModelData existing = out.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, CustomModelData.EMPTY);
		List<Float> floats = new ArrayList<>(existing.floats());
		List<Boolean> flags = new ArrayList<>(existing.flags());
		List<String> strings = new ArrayList<>(existing.strings());
		List<Integer> colors = new ArrayList<>(existing.colors());

		// 1. 布尔标记：基础组件与动态脉冲/闪烁/光照
		ensureSize(flags, FLAG_TRAVELLERS_MODIFIER_BASE, false);
		flags.set(FLAG_THROWN_PROJECTILE, stack.has(TFDataComponents.THROWN_PROJECTILE.value()));
		flags.set(FLAG_HAS_TRAVELLERS_GLOVES, stack.hasNonDefault(TFDataComponents.TRAVELLERS_HAS_GLOVES.value()));
		flags.set(FLAG_FLASK_CONTENTS, stack.hasNonDefault(TFDataComponents.POTION_FLASK_CONTENTS.value()));
		flags.set(FLAG_MOONWORM_PULSE, computeMoonwormPulse(stack, player));
		flags.set(FLAG_ORE_METER_FLASH, computeOreMeterFlash(stack));
		flags.set(FLAG_TROLLSTEINN_LIGHT, computeTrollsteinnLight(stack, player));

		// 旅行者装备已装配修饰符叠加层
		if (stack.has(TFDataComponents.IS_TRAVELLERS_GEAR.value()) && lookup != null) {
			ensureSize(flags, FLAG_TRAVELLERS_MODIFIER_BASE + TRAVELLERS_MODIFIER_NAMES.size(), false);
			try {
				for (var holder : TravellersModifiersManager.findAllInsertableModifiers(lookup, stack)) {
					int idx = travellersModifierFlagIndex(holder.key().identifier().getPath());
					if (idx >= 0) flags.set(idx, true);
				}
			} catch (IllegalStateException ignored) {
				// 单元测试或最小注册上下文中不存在动态修饰符注册表时忽略
			}
		}

		// 2. 数值属性：匣子损伤、药水瓶剂次/破损、月相仪
		if (stack.has(TFDataComponents.CASKET_DAMAGE.value())) {
			ensureSize(floats, FLOAT_CASKET_DAMAGE + 1, 0f);
			floats.set(FLOAT_CASKET_DAMAGE, (float) Math.clamp(stack.getOrDefault(TFDataComponents.CASKET_DAMAGE.value(), 0), 0, 2));
		}
		if (stack.getItem() instanceof PotionFlaskItem || stack.has(TFDataComponents.POTION_FLASK_CONTENTS.value())) {
			PotionFlaskComponent flask = stack.getOrDefault(TFDataComponents.POTION_FLASK_CONTENTS.value(), PotionFlaskComponent.EMPTY);
			ensureSize(floats, FLOAT_POTION_FLASK_DAMAGE + 1, 0f);
			floats.set(FLOAT_POTION_FLASK_DOSAGE, (float) Math.clamp(flask.doses(), 0, PotionFlaskItem.DOSES));
			floats.set(FLOAT_POTION_FLASK_DAMAGE, (float) Math.clamp(flask.breakage(), 0, PotionFlaskItem.DOSES));
			ensureSize(colors, COLOR_POTION_FLASK + 1, -13083194);
			colors.set(COLOR_POTION_FLASK, ARGB.opaque(flask.potion().getColorOr(-13083194)));
		}
		if (stack.getItem() instanceof MoonDialItem || stack.has(TFDataComponents.MOON_DIAL_PHASE.value())) {
			ensureSize(floats, FLOAT_MOON_DIAL_PHASE + 1, 0f);
			floats.set(FLOAT_MOON_DIAL_PHASE, computeMoonDialPhase(stack, player, lookup));
		}

		// 3. 字符串属性：实验体115变体、罐子盖子、头颅蜡烛、烛台三槽蜡烛
		String expVariant = stack.get(TFDataComponents.EXPERIMENT_115_VARIANTS.value());
		if (expVariant != null) {
			ensureSize(strings, STRING_PRIMARY + 1, "");
			strings.set(STRING_PRIMARY, expVariant);
		}
		JarLid jarLid = stack.get(TFDataComponents.JAR_LID.value());
		if (jarLid != null) {
			String lidPath = TFJarLids.modelPath(jarLid.lid());
			if (lidPath != null) {
				ensureSize(strings, STRING_PRIMARY + 1, "");
				strings.set(STRING_PRIMARY, lidPath);
			}
		}
		SkullCandles skullCandles = stack.get(TFDataComponents.SKULL_CANDLES.value());
		if (skullCandles != null && skullCandles.count() > 0) {
			AbstractSkullCandleBlock.CandleColors color = AbstractSkullCandleBlock.CandleColors.colorFromInt(skullCandles.color());
			if (color != null) {
				ensureSize(strings, STRING_PRIMARY + 1, "");
				strings.set(STRING_PRIMARY, color.getSerializedName() + "_" + Math.clamp(skullCandles.count(), 1, 4));
			}
		}
		CandelabraData candelabra = stack.get(TFDataComponents.CANDELABRA_DATA.value());
		if (candelabra != null && !candelabra.ordered().isEmpty()) {
			ensureSize(strings, 3, "");
			for (int i = 0; i < Math.min(3, candelabra.ordered().size()); i++) {
				Block candle = CandelabraData.getItem(candelabra.ordered(), i).orElse(Blocks.AIR);
				if (!candle.defaultBlockState().isAir()) {
					Identifier key = BuiltInRegistries.BLOCK.getKey(candle);
					if (key != null) strings.set(i, key.getPath());
				}
			}
		}

		out.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(floats, flags, strings, colors));
	}

	private static boolean isGogglesZooming(ItemStack stack, @Nullable ServerPlayer player) {
		if (stack.has(TFDataComponents.IS_USING_GOGGLES_ZOOM.value())) return true;
		return player != null && player.isUsingItem() && player.getUseItem() == stack;
	}

	private static boolean computeMoonwormPulse(ItemStack stack, @Nullable ServerPlayer player) {
		if (!(stack.getItem() instanceof MoonwormQueenItem) || player == null || !player.isUsingItem() || player.getUseItem() != stack) {
			return false;
		}
		int useTime = stack.getUseDuration(player) - player.getUseItemRemainingTicks();
		return useTime >= MoonwormQueenItem.FIRING_TIME && ((useTime >>> 1) & 1) == 0;
	}

	private static boolean computeOreMeterFlash(ItemStack stack) {
		if (!(stack.getItem() instanceof OreMeterItem)) return false;
		if (OreMeterItem.isLoading(stack)) {
			int totalLoadTime = OreMeterItem.LOAD_TIME + OreMeterItem.getRange(stack) * 25;
			int progress = OreMeterItem.getLoadProgress(stack);
			if (progress > 30 && progress < 50) return false;
			RandomSource rand = RandomSource.create(totalLoadTime + Math.round(progress / 10.0F));
			return progress >= 50 || progress % 10 >= rand.nextInt(10);
		}
		return stack.has(TFDataComponents.ORE_DATA.value());
	}

	private static boolean computeTrollsteinnLight(ItemStack stack, @Nullable ServerPlayer player) {
		if (!(stack.getItem() instanceof BlockItem blockItem) || !(blockItem.getBlock() instanceof TrollsteinnBlock) || player == null) {
			return false;
		}
		var level = player.level();
		int brightness = level.getMaxLocalRawBrightness(player.blockPosition(), level.getSkyDarken());
		return brightness > TrollsteinnBlock.LIGHT_THRESHOLD;
	}

	private static float computeMoonDialPhase(ItemStack stack, @Nullable ServerPlayer player, @Nullable HolderLookup.Provider lookup) {
		ResourceKey<DimensionType> attuned = stack.getOrDefault(TFDataComponents.MOON_DIAL_DIMENSION.value(), MoonDialItem.DEFAULT_DIMENSION);
		boolean indeterminate = false;
		if (lookup != null) {
			var opt = lookup.lookup(Registries.DIMENSION_TYPE);
			if (opt.isPresent()) {
				for (Holder<DimensionType> holder : opt.get().get(TFDimensionTypeTags.MOON_DIAL_INDETERMINATE).map(s -> (Iterable<Holder<DimensionType>>) s).orElse(List.of())) {
					if (attuned.equals(holder.unwrapKey().orElse(null))) {
						indeterminate = true;
						break;
					}
				}
			}
		}
		if (indeterminate) {
			long time = player == null ? 0 : player.level().getGameTime();
			return (float) ((time / 4L) % 8L);
		}
		Optional<MoonPhase> phase = stack.getOrDefault(TFDataComponents.MOON_DIAL_PHASE.value(), Optional.empty());
		return phase.map(MoonPhase::index).orElse(0);
	}

	private static <T> void ensureSize(List<T> list, int size, T filler) {
		while (list.size() < size) list.add(filler);
	}

	@Override
	public void modifyClientTooltip(List<net.minecraft.network.chat.Component> tooltip, ItemStack stack, PacketContext context) {
		TFVanillaOreMeter.appendTooltip(tooltip, stack);
		appendCustomComponentTooltips(tooltip, stack);
	}

	@Override
	public boolean isPolymerBlockInteraction(net.minecraft.world.level.block.state.BlockState state, ServerPlayer player, net.minecraft.world.InteractionHand hand, ItemStack stack, net.minecraft.server.level.ServerLevel world, net.minecraft.world.phys.BlockHitResult blockHitResult, net.minecraft.world.InteractionResult actionResult) {
		return stack.getItem() instanceof BlockItem;
	}

	@Override
	public boolean isIgnoringBlockInteractionPlaySoundExceptedEntity(net.minecraft.world.level.block.state.BlockState state, ServerPlayer player, net.minecraft.world.InteractionHand hand, ItemStack stack, net.minecraft.server.level.ServerLevel world, net.minecraft.world.phys.BlockHitResult blockHitResult) {
		return stack.getItem() instanceof BlockItem;
	}

	static boolean isNativeContinuousUseItem(Item item) {
		return item instanceof BowItem
			|| item instanceof CrossbowItem
			|| item instanceof ShieldItem
			|| item instanceof SpyglassItem
			|| item instanceof TridentItem
			|| item instanceof FishingRodItem;
	}

	/** 将 3 类依赖客户端 TooltipComponent 的物品内容转为原版 Lore，供纯原版客户端直接阅读。 */
	static void appendCustomComponentTooltips(List<net.minecraft.network.chat.Component> tooltip, ItemStack stack) {
		Item item = stack.getItem();
		if (item instanceof PotionFlaskItem) {
			PotionFlaskComponent flask = stack.getOrDefault(TFDataComponents.POTION_FLASK_CONTENTS.value(), PotionFlaskComponent.EMPTY);
			if (flask.doses() <= 0 || flask.potion() == net.minecraft.world.item.alchemy.PotionContents.EMPTY) {
				tooltip.add(net.minecraft.network.chat.Component.literal("空药水烧瓶（背包内右键药水瓶灌装）").withStyle(net.minecraft.ChatFormatting.GRAY));
			} else {
				flask.potion().potion().ifPresent(p -> {
					tooltip.add(net.minecraft.network.chat.Component.translatable("item.minecraft.potion.effect." + p.value().name()).withStyle(net.minecraft.ChatFormatting.AQUA));
				});
				net.minecraft.world.item.alchemy.PotionContents.addPotionTooltip(flask.potion().getAllEffects(), tooltip::add, 1.0F, 20.0F);
				int maxDoses = Math.max(0, PotionFlaskItem.DOSES - (flask.breakable() ? flask.breakage() : 0));
				tooltip.add(net.minecraft.network.chat.Component.literal("剩余剂次：" + flask.doses() + " / " + maxDoses).withStyle(net.minecraft.ChatFormatting.YELLOW));
			}
			if (flask.breakable() && flask.breakage() > 0) {
				tooltip.add(net.minecraft.network.chat.Component.literal("烧瓶裂损：" + flask.breakage() + " / " + PotionFlaskItem.DOSES).withStyle(net.minecraft.ChatFormatting.RED));
			}
			return;
		}
		if (item instanceof twilightforest.item.travellers_gear.TravellersArmorBeltItem) {
			ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
			if (contents != null) {
				List<ItemStack> stored = contents.nonEmptyItemCopyStream().toList();
				if (stored.isEmpty()) {
					tooltip.add(net.minecraft.network.chat.Component.literal("备用快捷栏：空").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
				} else {
					tooltip.add(net.minecraft.network.chat.Component.literal("备用快捷栏（" + stored.size() + "/9）：").withStyle(net.minecraft.ChatFormatting.GOLD));
					int shown = Math.min(5, stored.size());
					for (int i = 0; i < shown; i++) {
						ItemStack s = stored.get(i);
						tooltip.add(net.minecraft.network.chat.Component.literal(" • ").withStyle(net.minecraft.ChatFormatting.DARK_GRAY)
							.append(s.getHoverName().copy().withStyle(net.minecraft.ChatFormatting.WHITE))
							.append(s.getCount() > 1 ? net.minecraft.network.chat.Component.literal(" ×" + s.getCount()).withStyle(net.minecraft.ChatFormatting.GRAY) : net.minecraft.network.chat.Component.empty()));
					}
					if (stored.size() > shown) {
						tooltip.add(net.minecraft.network.chat.Component.literal(" … 另有 " + (stored.size() - shown) + " 格物品").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
					}
				}
			}
			return;
		}
		if (item instanceof TravellersGogglesItem) {
			var displayComp = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(TFCommon.prefix("item_display"));
			if (displayComp != null && stack.get(displayComp) instanceof twilightforest.components.item.ItemDisplayContents display && !display.isEmpty()) {
				int activeMap = display.findActiveMapSlot();
				List<net.minecraft.network.chat.Component> lines = new ArrayList<>();
				var items = display.items();
				for (int i = 0; i < items.size(); i++) {
					ItemStack s = items.get(i);
					if (s.isEmpty()) continue;
					boolean active = i == activeMap;
					lines.add(net.minecraft.network.chat.Component.literal(active ? " ★ " : " • ")
						.withStyle(active ? net.minecraft.ChatFormatting.YELLOW : net.minecraft.ChatFormatting.DARK_GRAY)
						.append(s.getHoverName().copy().withStyle(active ? net.minecraft.ChatFormatting.AQUA : net.minecraft.ChatFormatting.WHITE)));
				}
				if (!lines.isEmpty()) {
					tooltip.add(net.minecraft.network.chat.Component.literal("护目镜挂载物品（" + lines.size() + "）：").withStyle(net.minecraft.ChatFormatting.GOLD));
					tooltip.addAll(lines);
				}
			}
		}
	}

	@Override
	public boolean handleMiningOnServer(ItemStack tool, net.minecraft.world.level.block.state.BlockState targetBlock, net.minecraft.core.BlockPos pos, ServerPlayer player) {
		return true;
	}

	private static boolean isPolymerAttribute(Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute) {
		return eu.pb4.polymer.core.api.entity.PolymerEntityUtils.isPolymerAttribute(attribute);
	}

	private void convertNested(ItemStack out, net.minecraft.core.component.DataComponentType<?> type, PacketContext context, HolderLookup.Provider lookup) {
		Object value = out.get(type);
		if (value == null) {
			return;
		}
		if (value instanceof ItemContainerContents container) {
			List<ItemStack> converted = new ArrayList<>();
			container.itemCopies()
				.map(stack -> PolymerItemUtils.getPolymerItemStack(stack, context, lookup))
				.forEach(converted::add);
			out.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(converted));
		} else if (value instanceof BundleContents bundle) {
			List<ItemStackTemplate> converted = new ArrayList<>();
			bundle.itemCopies()
				.map(stack -> PolymerItemUtils.getPolymerItemStack(stack, context, lookup))
				.filter(stack -> !stack.isEmpty())
				.map(ItemStackTemplate::fromNonEmptyStack)
				.forEach(converted::add);
			out.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(converted));
		} else if (value instanceof ChargedProjectiles projectiles) {
			List<ItemStackTemplate> converted = new ArrayList<>();
			projectiles.itemCopies()
				.map(stack -> PolymerItemUtils.getPolymerItemStack(stack, context, lookup))
				.filter(stack -> !stack.isEmpty())
				.map(ItemStackTemplate::fromNonEmptyStack)
				.forEach(converted::add);
			out.set(DataComponents.CHARGED_PROJECTILES, new ChargedProjectiles(converted));
		}
	}

	private static boolean hasResource(String path) {
		return TFItemOverlay.class.getResource("/" + path) != null;
	}
}
