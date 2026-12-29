package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.Modifier;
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
	protected void act(Event event, LivingEntity subject) {
		Modifier.TrackEntityParticle(event.level(), subject, this.particle);
	}
}
