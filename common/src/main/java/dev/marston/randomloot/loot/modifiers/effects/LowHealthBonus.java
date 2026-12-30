package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import net.minecraft.world.entity.LivingEntity;

public class LowHealthBonus extends TraitAction {
	/**
	 * Bonus damage per "missing health ratio": bonus = attack * scale * (max/current - 1).
	 * At a scale of 0.05, half health is a 5% bonus and near death it approaches +95% (20 max HP).
	 */
	private final LevelValue scale;

	public LowHealthBonus(Trigger trigger, LevelValue scale) {
		super(trigger);
		this.scale = scale;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity hurtee) {
		LivingEntity hurter = event.holder();
		float maxHealth = hurter.getMaxHealth();
		float currentHealth = Math.max(hurter.getHealth(), 1.0f);

		float ratio = maxHealth / currentHealth;

		return dealBonusDamage(hurtee, hurter, weaponDamage(event) * at(this.scale) * (ratio - 1));
	}
}
