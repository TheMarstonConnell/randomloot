package dev.marston.randomloot.loot.modifiers.effects;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** The items an effect works on: any of a list of item ids and {@code #tags}. */
public final class ItemMatch extends RegistryMatch<Item> {
	public ItemMatch(List<TagOrElementLocation> entries) {
		super(BuiltInRegistries.ITEM, "item", entries);
	}

	public boolean matches(ItemStack stack) {
		return matches(stack.typeHolder());
	}
}
