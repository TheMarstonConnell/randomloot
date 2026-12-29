package dev.marston.randomloot.loot.modifiers.effects;

import java.util.ArrayList;

import dev.marston.randomloot.loot.modifiers.HoldModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * While the item is held or
 * worn, the holder's beneficial status effects tick down more slowly, so potions and buffs
 * linger.
 */
public class ExtendEffects extends TraitEffect implements HoldModifier {
	/** Beneficial effects last this many times longer. */
	private final LevelValue multiplier;

	public ExtendEffects(LevelValue multiplier) {
		this.multiplier = multiplier;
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
	public void hold(ItemStack stack, ServerLevel level, LivingEntity holder) {
		float refundChance = getRefundChance();

		// Copy first: addEffect below mutates the live active-effects collection.
		for (MobEffectInstance active : new ArrayList<>(holder.getActiveEffects())) {
			Holder<MobEffect> effect = active.getEffect();

			if (effect.value().getCategory() != MobEffectCategory.BENEFICIAL) {
				continue;
			}

			int duration = active.getDuration();
			// Skip expired and infinite (negative duration) effects — nothing to slow.
			if (duration <= 0) {
				continue;
			}

			if (level.getRandom().nextFloat() < refundChance) {
				// Re-add one tick longer; vanilla extends the duration when the amplifier matches.
				acted();
				holder.addEffect(new MobEffectInstance(effect, duration + 1, active.getAmplifier(),
						active.isAmbient(), active.isVisible(), active.showIcon()));
			}
		}
	}
}
