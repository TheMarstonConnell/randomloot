package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.EntityHurtModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public class LowHealthBonus extends TraitEffect implements EntityHurtModifier {
	/**
	 * Bonus damage per "missing health ratio": bonus = attack * scale * (max/current - 1).
	 * At a scale of 0.05, half health is a 5% bonus and near death it approaches +95% (20 max HP).
	 */
	private final LevelValue scale;

	public LowHealthBonus(LevelValue scale) {
		this.scale = scale;
	}

	@Override
	public void hurtEnemy(ItemStack itemstack, LivingEntity hurtee, LivingEntity hurter) {
		float maxHealth = hurter.getMaxHealth();
		float currentHealth = Math.max(hurter.getHealth(), 1.0f);

		float ratio = maxHealth / currentHealth;

		dealBonusDamage(hurtee, hurter, attackDamage(itemstack) * at(this.scale) * (ratio - 1));
	}
}
