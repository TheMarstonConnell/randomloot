package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.world.level.Level;

/**
 * Gives every point of durability the gear is about to lose a chance to be let off. Not a
 * hook: {@link dev.marston.randomloot.loot.modifiers.TraitDispatch} asks for it wherever durability is spent.
 */
public class Unbreaking extends TraitEffect {
	/** Chance to let a point of durability off. */
	private final LevelValue chance;

	public Unbreaking(LevelValue chance) {
		this.chance = chance;
	}

	/**
	 * How many of {@code points} of durability the gear still has to pay: each point gets
	 * its own roll to be let off. The one rule for tools and worn armor alike.
	 */
	public int remaining(int points, Level level) {
		int owed = 0;
		for (int i = 0; i < points; i++) {
			if (level.getRandom().nextFloat() > at(this.chance)) {
				owed++;
			}
		}
		return owed;
	}
}
