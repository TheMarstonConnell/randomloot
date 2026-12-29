package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.loot.GearTags;
import dev.marston.randomloot.loot.LootUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/**
 * Whole numbers a trait remembers on a piece of gear, by name. All of the trait's effects
 * share them, so they are read from the gear and written to it directly: another effect, or
 * an event inside this one, may have counted since the trait was loaded.
 */
final class Counters {

	/** Where a trait's tag keeps them. {@link Trait} carries this along when it is saved whole. */
	static final String KEY = "counters";

	/** After a counter's name: the game time it runs out at. */
	private static final String UNTIL = ".until";

	private Counters() {
	}

	static int get(ItemStack gear, String trait, String name, long time) {
		return get(GearTags.read(gear, Modifier.MODTAG).getCompoundOrEmpty(trait).getCompoundOrEmpty(KEY), name, time);
	}

	static int get(CompoundTag counters, String name, long time) {
		long until = counters.getLongOr(name + UNTIL, Long.MAX_VALUE);
		return time < until ? counters.getIntOr(name, 0) : 0;
	}

	/** @param until the game time the counter goes back to 0, or 0 for never */
	static void set(ItemStack gear, String trait, String name, int value, long until) {
		if (gear.isEmpty() || !LootUtils.hasRawTrait(gear, trait)) {
			return;
		}
		GearTags.mutate(gear, Modifier.MODTAG, traits -> {
			CompoundTag saved = traits.getCompoundOrEmpty(trait).copy();
			CompoundTag counters = saved.getCompoundOrEmpty(KEY).copy();
			counters.remove(name);
			counters.remove(name + UNTIL);
			if (value != 0) {
				counters.putInt(name, value);
				if (until != 0) {
					counters.putLong(name + UNTIL, until);
				}
			}
			if (counters.isEmpty()) {
				saved.remove(KEY);
			} else {
				saved.put(KEY, counters);
			}
			traits.put(trait, saved);
		});
	}
}
