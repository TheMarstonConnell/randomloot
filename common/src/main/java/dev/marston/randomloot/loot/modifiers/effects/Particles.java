package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.LivingEntity;

/** A burst of particles around an entity. */
public class Particles extends TraitAction {
	private final ParticleOptions particle;

	public Particles(Trigger trigger, ParticleOptions particle) {
		super(trigger);
		this.particle = particle;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		Modifier.TrackEntityParticle(event.serverLevel(), subject, this.particle);
		return true;
	}
}
