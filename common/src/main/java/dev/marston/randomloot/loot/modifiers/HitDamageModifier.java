package dev.marston.randomloot.loot.modifiers;

/**
 * Changes what a melee hit with the gear deals, before the target loses any health. An
 * {@link EntityHurtModifier} comes after that, and deals damage of its own.
 */
public interface HitDamageModifier {
	/** Returns the damage to deal in place of {@code damage}, which is after the target's armor. */
	float changeHit(TraitEvent event, float damage);
}
