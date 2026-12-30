package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import java.util.ArrayList;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

/**
 * While the item is held or worn, status effects tick down more slowly, so potions and
 * buffs linger. On any other event, the ones there are get longer at once.
 */
public class ExtendEffects extends TraitAction {
	/** Effects last this many times longer. */
	private final LevelValue multiplier;

	private final LevelValue max;
	private final MobEffectCategory kind;

	/**
	 * @param max  seconds past which anything but holding the gear makes no effect last longer
	 * @param kind which effects last longer
	 */
	public ExtendEffects(Trigger trigger, LevelValue multiplier, LevelValue max, MobEffectCategory kind) {
		super(trigger);
		this.multiplier = multiplier;
		this.max = max;
		this.kind = kind;
	}

	/**
	 * Per-tick chance to refund the duration vanilla just drained from a beneficial effect.
	 * A refund rate of {@code 1 - 1/multiplier} drops the net decay to {@code 1/multiplier},
	 * so the effect lasts {@code multiplier} times as long. Because we only ever add back the
	 * single tick just lost, the duration trends down and never exceeds its current value.
	 */
	private float getRefundChance() {
		return 1.0f - (1.0f / at(this.multiplier));
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		boolean acted = false;
		float refundChance = getRefundChance();

		// Copy first: addEffect below mutates the live active-effects collection.
		for (MobEffectInstance active : new ArrayList<>(subject.getActiveEffects())) {
			Holder<MobEffect> effect = active.getEffect();

			if (effect.value().getCategory() != this.kind) {
				continue;
			}

			int duration = active.getDuration();
			// Skip expired and infinite (negative duration) effects — nothing to slow.
			if (duration <= 0) {
				continue;
			}

			if (event.on() != TraitEvent.On.HOLD) {
				double longer = Math.min((double) duration * at(this.multiplier), Math.min(at(this.max), 1_000_000) * 20.0);
				if (longer > duration) {
					acted = true;
					extend(subject, active, (int) longer);
				}
				continue;
			}
			if (event.level().getRandom().nextFloat() < refundChance) {
				// Re-add one tick longer; vanilla extends the duration when the amplifier matches.
				acted = true;
				extend(subject, active, duration + 1);
			}
		}
		return acted;
	}

	private static void extend(LivingEntity subject, MobEffectInstance active, int duration) {
		subject.addEffect(new MobEffectInstance(active.getEffect(), duration, active.getAmplifier(), active.isAmbient(),
				active.isVisible(), active.showIcon()));
	}
}
