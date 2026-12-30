package dev.marston.randomloot.loot.modifiers;

import com.google.common.collect.Maps;
import dev.marston.randomloot.loot.GearTags;
import dev.marston.randomloot.loot.LootUtils;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Whole numbers a trait remembers on a piece of gear, by name. All of the trait's effects
 * share them, so they are read from the gear and written to it directly: another effect, or
 * an event inside this one, may have counted since the trait was loaded.
 */
final class Counters {

	/** Where a trait's tag keeps them. {@link Trait} carries this along when it is saved whole. */
	static final String KEY = "counters";

	/** After a counter's name: it is one for each kind of entity, whose id comes next. */
	static final String PER_TYPE = "/";

	/** After a counter's name: the game time it runs out at. */
	private static final String UNTIL = ".until";

	/** Where gear already had a counter before there were any: the trait, its counter and the key next to its name. */
	private record Shipped(String trait, String counter, String key) {
	}

	/** The last one has a number for each kind of entity. */
	private static final Map<String, Shipped> SHIPPED = Maps.uniqueIndex(List.of(
			new Shipped("learning", "every.0", "count"), new Shipped("prospector", "finds", "totalFinds"),
			new Shipped("nemesis", "kills" + PER_TYPE, "killCounts")), Shipped::trait);

	private Counters() {
	}

	/** The key outside {@link #KEY} that the trait counts under, or null. */
	@Nullable
	static String shippedKey(String trait) {
		return SHIPPED.containsKey(trait) ? SHIPPED.get(trait).key() : null;
	}

	/** Everything {@code tag} has counted for the trait. */
	static CompoundTag load(String trait, CompoundTag tag) {
		CompoundTag counters = tag.getCompoundOrEmpty(KEY).copy();
		Shipped shipped = SHIPPED.get(trait);
		if (shipped != null && shipped.counter.endsWith(PER_TYPE)) {
			CompoundTag counts = tag.getCompoundOrEmpty(shipped.key);
			counts.keySet().forEach(type -> counters.putInt(shipped.counter + type, counts.getIntOr(type, 0)));
		} else if (shipped != null) {
			counters.putInt(shipped.counter, tag.getIntOr(shipped.key, 0));
		}
		return counters;
	}

	/** Writes what {@link #load} read, each to where it was. */
	static void save(String trait, CompoundTag from, CompoundTag tag) {
		CompoundTag counters = from.copy();
		Shipped shipped = SHIPPED.get(trait);
		if (shipped != null && shipped.counter.endsWith(PER_TYPE)) {
			CompoundTag counts = new CompoundTag();
			for (String name : from.keySet()) {
				if (name.startsWith(shipped.counter) && !name.endsWith(UNTIL)) {
					counts.putInt(name.substring(shipped.counter.length()), from.getIntOr(name, 0));
					counters.remove(name);
				}
			}
			tag.put(shipped.key, counts);
		} else if (shipped != null) {
			tag.putInt(shipped.key, from.getIntOr(shipped.counter, 0));
			counters.remove(shipped.counter);
		}
		if (counters.isEmpty()) {
			tag.remove(KEY);
		} else {
			tag.put(KEY, counters);
		}
	}

	/** The name of the counter for one kind of entity. */
	static String of(String counter, String type) {
		return counter + PER_TYPE + type;
	}

	static String of(String counter, LivingEntity entity) {
		return of(counter, EntityType.getKey(entity.getType()).toString());
	}

	/** The kind of entity that {@code counter} is highest for, or null. */
	@Nullable
	static String most(CompoundTag counters, String counter, long time) {
		String prefix = counter + PER_TYPE;
		return counters.keySet().stream().filter(name -> name.startsWith(prefix) && !name.endsWith(UNTIL) && get(counters, name, time) > 0)
				.max(Comparator.comparingInt(name -> get(counters, name, time))).map(name -> name.substring(prefix.length())).orElse(null);
	}

	static int get(ItemStack gear, String trait, String name, long time) {
		return get(on(gear, trait), name, time);
	}

	/** All of a trait's counters on {@code gear}. */
	static CompoundTag on(ItemStack gear, String trait) {
		return load(trait, GearTags.read(gear, Modifier.MODTAG).getCompoundOrEmpty(trait));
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
			CompoundTag counters = load(trait, saved);
			counters.remove(name);
			counters.remove(name + UNTIL);
			if (value != 0) {
				counters.putInt(name, value);
				if (until != 0) {
					counters.putLong(name + UNTIL, until);
				}
			}
			save(trait, counters, saved);
			traits.put(trait, saved);
		});
	}
}
