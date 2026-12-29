package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.EntityHurtModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.StatsModifier;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public class WearBonus extends TraitEffect implements EntityHurtModifier, StatsModifier {
	private final LevelValue damage;
	private final LevelValue speed;

	/**
	 * @param damage share of the attack damage added when the gear is about to break
	 * @param speed  the same for dig speed
	 */
	public WearBonus(LevelValue damage, LevelValue speed) {
		this.damage = damage;
		this.speed = speed;
	}

	/** How much of its durability the gear has used up, from 0 to 1. */
	private static float wornShare(ItemStack s) {
		float max = s.getMaxDamage();
		return max <= 0 ? 0.0f : s.getDamageValue() / max;
	}

	@Override
	public void hurtEnemy(ItemStack itemstack, LivingEntity hurtee, LivingEntity hurter) {
		// Rounded through 1 + x and back, as before the shrink, so the bonus stays the same float.
		float multiplier = 1.0f + wornShare(itemstack) * at(this.damage);
		dealBonusDamage(hurtee, hurter, attackDamage(itemstack) * (multiplier - 1.0f));
	}

	@Override
	public float getStats(ItemStack itemstack) {
		return 1.0f + wornShare(itemstack) * at(this.speed);
	}
}
