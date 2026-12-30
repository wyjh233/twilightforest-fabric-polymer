package twilightforest.compat.polymer;

import eu.pb4.polymer.rsm.api.RegistrySyncUtils;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.DamageResistant;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.item.enchantment.Repairable;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Block;

import java.util.function.Function;

/** 出站组件使用解析后的条目，避免引用客户端未收到的模组标签。 */
public final class TFClientItemComponents {
	private TFClientItemComponents() {}

	public static void transform(ItemStack out, PacketContext context) {
		Repairable repairable = out.get(DataComponents.REPAIRABLE);
		if (repairable != null) out.set(DataComponents.REPAIRABLE,
			new Repairable(inline(repairable.items(), holder -> clientItem(holder, context))));

		Tool tool = out.get(DataComponents.TOOL);
		if (tool != null) out.set(DataComponents.TOOL, new Tool(tool.rules().stream().map(rule ->
			new Tool.Rule(inline(rule.blocks(), holder -> clientBlock(holder, context)), rule.speed(), rule.correctForDrops())).toList(),
			tool.defaultMiningSpeed(), tool.damagePerBlock(), tool.canDestroyBlocksInCreative()));

		DamageResistant resistant = out.get(DataComponents.DAMAGE_RESISTANT);
		if (resistant != null) out.set(DataComponents.DAMAGE_RESISTANT, new DamageResistant(inline(resistant.types())));

		BlocksAttacks attacks = out.get(DataComponents.BLOCKS_ATTACKS);
		if (attacks != null) out.set(DataComponents.BLOCKS_ATTACKS, new BlocksAttacks(attacks.blockDelaySeconds(), attacks.disableCooldownScale(),
			attacks.damageReductions().stream().map(reduction -> new BlocksAttacks.DamageReduction(reduction.horizontalBlockingAngle(),
				reduction.type().map(TFClientItemComponents::inline), reduction.base(), reduction.factor())).toList(),
			attacks.itemDamage(), attacks.bypassedBy().map(TFClientItemComponents::inline), attacks.blockSound(), attacks.disableSound()));

		Equippable equippable = out.get(DataComponents.EQUIPPABLE);
		if (equippable != null) out.set(DataComponents.EQUIPPABLE, new Equippable(equippable.slot(), equippable.equipSound(),
			equippable.assetId(), equippable.cameraOverlay(), equippable.allowedEntities().map(entities -> HolderSet.direct(entities.stream()
				.filter(holder -> !RegistrySyncUtils.isServerEntry(BuiltInRegistries.ENTITY_TYPE, holder.value())).toList())),
			equippable.dispensable(), equippable.swappable(), equippable.damageOnHurt(), equippable.equipOnInteract(),
			equippable.canBeSheared(), equippable.shearingSound()));

		var patterns = out.get(DataComponents.PROVIDES_BANNER_PATTERNS);
		if (patterns != null) out.set(DataComponents.PROVIDES_BANNER_PATTERNS, inline(patterns));
	}

	static <T> HolderSet<T> inline(HolderSet<T> entries) {
		return inline(entries, Function.identity());
	}

	static <T> HolderSet<T> inline(HolderSet<T> entries, Function<Holder<T>, Holder<T>> mapping) {
		return HolderSet.direct(entries.stream().map(mapping).distinct().toList());
	}

	private static Holder<Item> clientItem(Holder<Item> holder, PacketContext context) {
		if (!TFPolymer.owns(BuiltInRegistries.ITEM.getKey(holder.value()))) return holder;
		Item item = TFItemOverlay.INSTANCE.getPolymerItem(new ItemStack(holder.value()), context);
		return BuiltInRegistries.ITEM.wrapAsHolder(item);
	}

	private static Holder<Block> clientBlock(Holder<Block> holder, PacketContext context) {
		if (!TFPolymer.owns(BuiltInRegistries.BLOCK.getKey(holder.value()))) return holder;
		Block block = TFBlockOverlay.INSTANCE.getPolymerBlockState(holder.value().defaultBlockState(), context).getBlock();
		return BuiltInRegistries.BLOCK.wrapAsHolder(block);
	}
}
