package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Throws the target away from the holder. */
public class Knockback extends TraitAction {
	private final LevelValue strength;
	private final LevelValue lift;

	public Knockback(Trigger trigger, LevelValue strength, LevelValue lift) {
		super(trigger);
		this.strength = strength;
		this.lift = lift;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		Vec3 away = subject.position().subtract(event.holder().position()).normalize().scale(at(this.strength));
		subject.setDeltaMovement(subject.getDeltaMovement().add(away.x, at(this.lift), away.z));
		subject.syncVelocity = true;
		return true;
	}
}
