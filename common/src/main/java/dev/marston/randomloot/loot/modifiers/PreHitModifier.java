package dev.marston.randomloot.loot.modifiers;

import net.minecraft.world.entity.LivingEntity;

/**
 * A hit effect that judges its target by how it was before the hit landed.
 *
 * <p>{@link #hurtEnemy} runs after the damage, so the health it sees is already reduced.
 * An effect that needs the earlier value takes a note from the pre-damage hook instead.
 * Implementing this interface is the whole declaration: {@link TraitDispatch} calls
 * {@link #beforeDamage} for every damage event, and on a hit it runs these ahead
 * of the gear's other hit effects, whose bonus damage is a damage event too and would
 * overwrite the note.
 */
public interface PreHitModifier extends EntityHurtModifier {

	/**
	 * Called on the server before any living entity takes damage. Set or clear the note
	 * on every call, so it describes the latest hit and not an earlier one in the same
	 * tick. It is called on the registry's instance of the effect, not on one read from
	 * a piece of gear, so keep the note in static state.
	 */
	void beforeDamage(LivingEntity victim);

	/**
	 * Copies the note into this instance, the one on the gear. {@link TraitDispatch#hit}
	 * calls this on all of the gear's effects before the first of them runs, since bonus
	 * damage takes a new note.
	 */
	void recall(LivingEntity victim);
}
