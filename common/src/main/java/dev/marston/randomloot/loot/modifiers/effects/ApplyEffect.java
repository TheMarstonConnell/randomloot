package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

/** Gives a potion effect. */
public class ApplyEffect extends TraitAction {
	private final Holder<MobEffect> effect;
	private final LevelValue seconds;
	private final LevelValue amplifier;
	private final boolean ambient;
	private final boolean particles;
	private final boolean onlyIfAbsent;

	/** @param onlyIfAbsent wait for the effect to run out before giving it again, for one that acts as it is applied */
	public ApplyEffect(Trigger trigger, Holder<MobEffect> effect, LevelValue seconds, LevelValue amplifier,
			boolean ambient, boolean particles, boolean onlyIfAbsent) {
		super(trigger);
		this.effect = effect;
		this.seconds = seconds;
		this.amplifier = amplifier;
		this.ambient = ambient;
		this.particles = particles;
		this.onlyIfAbsent = onlyIfAbsent;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		if (this.onlyIfAbsent && subject.hasEffect(this.effect)) {
			return false;
		}
		return subject.addEffect(new MobEffectInstance(this.effect, Math.round(at(this.seconds) * 20),
				Math.max(0, Math.round(at(this.amplifier))), this.ambient, this.particles));
	}
}
