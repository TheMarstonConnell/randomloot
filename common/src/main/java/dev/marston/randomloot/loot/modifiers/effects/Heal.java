package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.world.entity.LivingEntity;

/** Restores health: a share of the weapon's attack damage, a flat amount, or both. */
public class Heal extends TraitAction {
	private final LevelValue share;
	private final LevelValue amount;

	public Heal(Trigger trigger, LevelValue share, LevelValue amount) {
		super(trigger);
		this.share = share;
		this.amount = amount;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		if (subject.getHealth() >= subject.getMaxHealth()) {
			return false;
		}
		float share = at(this.share);
		subject.heal((share == 0.0f ? 0.0f : attackDamage(event.gear()) * share) + at(this.amount));
		return true;
	}
}
