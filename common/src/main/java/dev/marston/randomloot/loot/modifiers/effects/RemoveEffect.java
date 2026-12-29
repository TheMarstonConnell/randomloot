package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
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
	protected boolean act(TraitEvent event, LivingEntity subject) {
		return subject.removeEffect(this.effect);
	}
}
