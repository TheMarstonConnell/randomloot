package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.PreHitModifier;
import net.minecraft.world.entity.LivingEntity;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public class FirstStrike extends TraitAction implements PreHitModifier {
	private final LevelValue share;
	private boolean atFullHealth;

	public FirstStrike(Trigger trigger, LevelValue share) {
		super(trigger);
		this.share = share;
	}

	/**
	 * Entities whose latest hit found them at full health. {@code hurtEnemy} runs after
	 * the hit has landed, so the health it sees is already reduced; this is recorded
	 * from the pre-damage hook instead. Server thread only; weak keys let dead and
	 * unloaded entities go.
	 */
	private static final Set<LivingEntity> FULL_HEALTH_HITS = Collections.newSetFromMap(new WeakHashMap<>());

	/**
	 * Every hit either sets or clears the victim's entry, so it always describes the
	 * latest one: a full-health hit earlier in the same tick must not vouch for a later
	 * hit on the now-wounded target. Other traits' bonus hits count as hits here too,
	 * which is why a {@link PreHitModifier} runs before the tool's other traits.
	 */
	@Override
	public void beforeDamage(LivingEntity victim) {
		// Exactly full. The old 95% allowance only existed to absorb the error in
		// estimating pre-hit health after the fact; this is the real value.
		if (victim.getHealth() >= victim.getMaxHealth()) {
			FULL_HEALTH_HITS.add(victim);
		} else {
			FULL_HEALTH_HITS.remove(victim);
		}
	}

	/** Reads and clears the mark: one full-health hit vouches for one swing. */
	@Override
	public void recall(LivingEntity victim) {
		this.atFullHealth = FULL_HEALTH_HITS.contains(victim);
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity hurtee) {
		// The hit has already landed, so ask what the pre-damage hook saw. Adding the
		// tool's base damage back onto the current health used to stand in for this, but
		// that undercounts any hit that crits or carries Sharpness/Strength, and those
		// then failed the check against a genuinely untouched target.
		boolean full = event.on() == TraitEvent.On.HIT ? this.atFullHealth : hurtee.getHealth() >= hurtee.getMaxHealth();
		return full && dealBonusDamage(hurtee, event.holder(), weaponDamage(event) * at(this.share));
	}
}
