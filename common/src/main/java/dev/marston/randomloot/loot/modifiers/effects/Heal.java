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
		float amount = (share == 0.0f ? 0.0f : weaponDamage(event) * share) + at(this.amount);
		if (event.on() == TraitEvent.On.DEATH && subject == event.holder()) {
			// The game heals nobody who has no health left, and that is what cheats death.
			subject.setHealth(amount);
		} else {
			subject.heal(amount);
		}
		return true;
	}
}
