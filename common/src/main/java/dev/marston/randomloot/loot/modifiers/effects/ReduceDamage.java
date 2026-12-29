package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import dev.marston.randomloot.loot.modifiers.WearerHurtModifier;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Armor: takes a share off the damage its wearer is about to take. */
public class ReduceDamage extends TraitEffect implements WearerHurtModifier {
	private final LevelValue share;
	private final LevelValue chance;
	@Nullable
	private final TagKey<DamageType> damageType;
	@Nullable
	private final Holder<SoundEvent> sound;

	/**
	 * @param damageType the kinds of damage it works on, or null for every kind
	 * @param sound      played when it takes something off, or null
	 */
	public ReduceDamage(LevelValue share, LevelValue chance, @Nullable TagKey<DamageType> damageType,
			@Nullable Holder<SoundEvent> sound) {
		this.share = share;
		this.chance = chance;
		this.damageType = damageType;
		this.sound = sound;
	}

	@Override
	public float onWearerHurt(ItemStack stack, LivingEntity wearer, DamageSource source, float damage) {
		if (this.damageType != null && !source.is(this.damageType)) {
			return damage;
		}
		if (wearer.level().getRandom().nextFloat() > at(this.chance)) {
			return damage;
		}

		if (this.sound != null) {
			wearer.level().playSound(null, wearer.getX(), wearer.getY(), wearer.getZ(), this.sound,
					wearer.getSoundSource(), 1.0f, 1.0f);
		}
		return damage * (1.0f - at(this.share));
	}
}
