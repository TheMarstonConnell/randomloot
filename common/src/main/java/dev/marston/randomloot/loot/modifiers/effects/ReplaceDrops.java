package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.DropsModifier;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.List;
import java.util.Set;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Drops another item in place of each one, as many as there were: a given one, or what it smelts into. */
public class ReplaceDrops extends ChangeDrops {
	@Nullable
	private final Item with;

	/** @param with the item to drop, or null for the smelted form */
	public ReplaceDrops(Set<On> on, @Nullable Item with, @Nullable ItemMatch items, ItemMatch except) {
		super(on, items, except);
		this.with = with;
	}

	@Override
	@Nullable
	List<ItemStack> change(TraitEvent event, ItemStack drop) {
		if (this.with != null) {
			return drop.is(this.with) ? null : DropsModifier.stacksOf(new ItemStack(this.with), drop.getCount());
		}
		ItemStack smelted = SmeltDrops.smelted(event.serverLevel(), drop);
		return smelted.isEmpty() ? null
				: DropsModifier.stacksOf(smelted, (long) smelted.getCount() * drop.getCount());
	}
}
