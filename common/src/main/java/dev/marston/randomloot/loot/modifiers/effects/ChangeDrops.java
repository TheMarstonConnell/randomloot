package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.DropsModifier;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Base for an effect that turns some of the drops into something else, one by one. */
abstract class ChangeDrops extends TraitEffect implements DropsModifier {
	private final Set<On> on;
	@Nullable
	private final ItemMatch items;
	private final ItemMatch except;

	/**
	 * @param on    block_break, kill or both
	 * @param items the drops it works on, or null for all of them
	 */
	ChangeDrops(Set<On> on, @Nullable ItemMatch items, ItemMatch except) {
		this.on = on;
		this.items = items;
		this.except = except;
	}

	@Override
	protected final boolean wants(On event) {
		return this.on.contains(event);
	}

	/** What {@code drop} becomes, or null to leave it as it is. */
	@Nullable
	abstract List<ItemStack> change(TraitEvent event, ItemStack drop);

	@Override
	public final List<ItemStack> changeDrops(TraitEvent event, List<ItemStack> drops) {
		List<ItemStack> changed = new ArrayList<>();
		for (ItemStack drop : drops) {
			List<ItemStack> instead = DropsModifier.isPlain(drop) && (this.items == null || this.items.matches(drop))
					&& !this.except.matches(drop) ? change(event, drop) : null;
			if (instead == null) {
				changed.add(drop);
			} else {
				acted();
				changed.addAll(instead);
			}
		}
		return changed;
	}
}
