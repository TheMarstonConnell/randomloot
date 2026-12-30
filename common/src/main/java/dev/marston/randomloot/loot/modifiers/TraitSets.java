package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.loot.LootArmorItem;
import dev.marston.randomloot.loot.LootGearItem;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.GearTags;
import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * What a trait can know of others: the traits on its own gear, and on everything the
 * holder has in use. Switched-off traits and gear in its reveal roll do not count.
 */
final class TraitSets {
	private TraitSets() {
	}

	static boolean has(ItemStack gear, String tag) {
		// The keys first, which costs nothing for the gear without it.
		return LootUtils.hasEnabledModifier(gear, tag) && !LootUtils.isRolling(gear)
				&& ModifierRegistry.getModifier(tag) != null;
	}

	/** The trait's level on {@code gear}, counting from 1, or 0 without it. */
	static int level(ItemStack gear, String tag) {
		return has(gear, tag) && ModifierRegistry.loadModifier(tag,
				GearTags.read(gear, Modifier.MODTAG).getCompoundOrEmpty(tag)) instanceof Trait trait ? trait.step() + 1 : 0;
	}

	/** How many pieces {@code holder} has in use with the trait. */
	static int pieces(LivingEntity holder, String tag) {
		int pieces = 0;
		for (ItemStack gear : LootGearItem.inUse(holder)) {
			if (has(gear, tag)) {
				pieces++;
			}
		}
		return pieces;
	}

	/** The trait's levels on every piece in use, added up. */
	static int levels(LivingEntity holder, String tag) {
		int levels = 0;
		for (ItemStack gear : LootGearItem.inUse(holder)) {
			levels += level(gear, tag);
		}
		return levels;
	}

	/** Whether the gear is the first, among those that hear of this event, with the trait being asked. */
	static boolean isFirst(Moment moment) {
		TraitEvent event = moment.event();
		List<ItemStack> hearing = switch (event.on()) {
		// Only the tool in hand hears of these.
		case HIT, KILL, BLOCK_BREAK, USE, USE_ON_BLOCK -> List.of();
		// Only the piece it is about.
		case ITEM_BREAK, LEVEL_UP -> List.of();
		case HURT -> LootGearItem.inUse(event.holder()).stream()
				.filter(gear -> gear.getItem() instanceof LootArmorItem).toList();
		default -> LootGearItem.inUse(event.holder());
		};
		for (ItemStack gear : hearing) {
			if (has(gear, moment.trait().tagName())) {
				return gear == event.gear();
			}
		}
		return true;
	}
}
