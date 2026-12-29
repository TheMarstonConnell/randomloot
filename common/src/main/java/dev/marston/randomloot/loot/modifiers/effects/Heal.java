package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import net.minecraft.world.entity.LivingEntity;

/** Restores health: a share of the weapon's attack damage, a flat amount, or both. */
public class Heal extends TraitAction {
	private final LevelValue share;
	private final LevelValue amount;

	public Heal(Trigger trigger, LevelValue share, boolean usesShare, LevelValue amount) {
		super(trigger);
		if (usesShare) {
			trigger.requireWeapon();
		}
		this.share = share;
		this.amount = amount;
	}

	@Override
	protected void act(Event event, LivingEntity subject) {
		float share = at(this.share);
		subject.heal((share == 0.0f ? 0.0f : attackDamage(event.gear()) * share) + at(this.amount));
	}
}
