package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.world.entity.LivingEntity;

/** Sets on fire. */
public class Ignite extends TraitAction {
	private final LevelValue seconds;

	public Ignite(Trigger trigger, LevelValue seconds) {
		super(trigger);
		this.seconds = seconds;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		subject.setRemainingFireTicks(Math.round(at(this.seconds) * 20));
		return true;
	}
}
