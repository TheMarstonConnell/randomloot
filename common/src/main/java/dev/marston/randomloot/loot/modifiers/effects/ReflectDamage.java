package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import net.minecraft.world.entity.LivingEntity;

/** Deals a share of what happened to somebody else: of the damage taken, blocked or dealt, or of the blocks fallen. */
public class ReflectDamage extends TraitAction {
	private final LevelValue share;

	public ReflectDamage(Trigger trigger, LevelValue share) {
		super(trigger);
		this.share = share;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		if (event.on() == TraitEvent.On.HIT || event.on() == TraitEvent.On.CRITICAL_HIT) {
			return dealBonusDamage(subject, event.holder(), event.amount() * at(this.share));
		}
		subject.hurt(event.holder().damageSources().thorns(event.holder()), event.amount() * at(this.share));
		return true;
	}
}
