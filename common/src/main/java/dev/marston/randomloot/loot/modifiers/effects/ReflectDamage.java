package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import dev.marston.randomloot.loot.modifiers.WearerHurtModifier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Armor trait: reflects a share of incoming damage back at the attacker.
 */
public class ReflectDamage extends TraitEffect implements WearerHurtModifier {
	private final LevelValue share;

	public ReflectDamage(LevelValue share) {
		this.share = share;
	}

	@Override
	public float onWearerHurt(ItemStack stack, LivingEntity wearer, DamageSource source, float damage) {
		if (source.getEntity() instanceof LivingEntity attacker && attacker != wearer) {
			acted();
			attacker.hurt(wearer.damageSources().thorns(wearer), damage * at(this.share));
		}

		return damage;
	}
}
