package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.DropsModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.List;
import java.util.Set;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Drops more of the same, less, or nothing. */
public class MultiplyDrops extends ChangeDrops {
	private final LevelValue times;

	public MultiplyDrops(Set<On> on, LevelValue times, @Nullable ItemMatch items, ItemMatch except) {
		super(on, items, except);
		this.times = times;
	}

	@Override
	List<ItemStack> change(TraitEvent event, ItemStack drop) {
		double count = (double) drop.getCount() * at(this.times);
		// What is left over is a chance of one more: 1.5 of one item is one or two.
		long whole = Mth.lfloor(count);
		if (event.level().getRandom().nextDouble() < count - whole) {
			whole++;
		}
		return whole == drop.getCount() ? null : DropsModifier.stacksOf(drop, whole);
	}
}
