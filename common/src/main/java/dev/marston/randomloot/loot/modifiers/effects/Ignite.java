package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import net.minecraft.world.entity.LivingEntity;

/** Sets on fire. */
public class Ignite extends TraitAction {
	private final LevelValue seconds;

	public Ignite(Trigger trigger, LevelValue seconds) {
		super(trigger);
		this.seconds = seconds;
	}

	@Override
	protected void act(Event event, LivingEntity subject) {
		subject.setRemainingFireTicks(Math.round(at(this.seconds) * 20));
	}
}
