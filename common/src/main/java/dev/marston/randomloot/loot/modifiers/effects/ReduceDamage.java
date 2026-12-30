package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.HitDamageModifier;
import java.util.Set;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import dev.marston.randomloot.loot.modifiers.WearerHurtModifier;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Takes a share off the damage of the hit: what the wearer is about to take, or what the weapon deals. */
public class ReduceDamage extends TraitEffect implements WearerHurtModifier, HitDamageModifier {
	private final Set<On> on;
	private final LevelValue share;
	@Nullable
	private final TagKey<DamageType> damageType;
	@Nullable
	private final Holder<SoundEvent> sound;

	/**
	 * @param damageType the kinds of damage it works on, or null for every kind
	 * @param sound      played when it takes something off, or null
	 */
	public ReduceDamage(Set<On> on, LevelValue share, @Nullable TagKey<DamageType> damageType,
			@Nullable Holder<SoundEvent> sound) {
		this.on = on;
		this.share = share;
		this.damageType = damageType;
		this.sound = sound;
	}

	@Override
	public boolean answers(Class<?> hook) {
		return hook == HitDamageModifier.class && this.on.contains(On.HIT)
				|| hook == WearerHurtModifier.class && this.on.contains(On.HURT);
	}

	@Override
	public float changeHit(TraitEvent event, float damage) {
		return reduce(event.holder(), damage);
	}

	@Override
	public float onWearerHurt(ItemStack stack, LivingEntity wearer, DamageSource source, float damage) {
		// Nobody gets out of /kill or the void.
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
				|| this.damageType != null && !source.is(this.damageType)) {
			return damage;
		}
		return reduce(wearer, damage);
	}

	private float reduce(LivingEntity wearer, float damage) {

		acted();
		if (this.sound != null) {
			wearer.level().playSound(null, wearer.getX(), wearer.getY(), wearer.getZ(), this.sound,
					wearer.getSoundSource(), 1.0f, 1.0f);
		}
		return damage * (1.0f - at(this.share));
	}
}
