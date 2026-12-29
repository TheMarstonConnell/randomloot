package dev.marston.randomloot.loot.modifiers.effects;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;

/** Takes a potion effect away. */
public class RemoveEffect extends TraitAction {
	private final Holder<MobEffect> effect;

	public RemoveEffect(Trigger trigger, Holder<MobEffect> effect) {
		super(trigger);
		this.effect = effect;
	}

	@Override
	protected void act(Event event, LivingEntity subject) {
		if (subject.hasEffect(this.effect)) {
			subject.removeEffect(this.effect);
		}
	}
}
