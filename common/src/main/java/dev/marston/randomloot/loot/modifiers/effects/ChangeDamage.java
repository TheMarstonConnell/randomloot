package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.HitDamageModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.WearerHurtModifier;
import java.util.Set;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Changes the damage of the hit itself: what the weapon deals, or what the wearer takes. */
public class ChangeDamage extends TraitEffect implements HitDamageModifier, WearerHurtModifier {
	private final Set<On> on;
	private final LevelValue multiply;
	private final LevelValue add;
	private final LevelValue max;
	@Nullable
	private final TagKey<DamageType> damageType;

	/**
	 * @param on         hit, hurt or both
	 * @param max        the most the damage can be afterwards
	 * @param damageType the kinds of damage the wearer takes that it works on, or null for every kind
	 */
	public ChangeDamage(Set<On> on, LevelValue multiply, LevelValue add, LevelValue max,
			@Nullable TagKey<DamageType> damageType) {
		this.on = on;
		this.multiply = multiply;
		this.add = add;
		this.max = max;
		this.damageType = damageType;
	}

	@Override
	public boolean answers(Class<?> hook) {
		return hook == HitDamageModifier.class && this.on.contains(On.HIT)
				|| hook == WearerHurtModifier.class && this.on.contains(On.HURT);
	}

	@Override
	public float changeHit(TraitEvent event, float damage) {
		return change(damage);
	}

	@Override
	public float onWearerHurt(ItemStack armor, LivingEntity wearer, DamageSource source, float damage) {
		// Nobody gets out of /kill or the void.
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
				|| this.damageType != null && !source.is(this.damageType)) {
			return damage;
		}
		return change(damage);
	}

	private float change(float damage) {
		double wanted = (double) Math.min(damage, Float.MAX_VALUE) * at(this.multiply) + at(this.add);
		float changed = (float) Math.clamp(wanted, 0.0, Math.max(0.0f, at(this.max)));
		if (changed != damage) {
			acted();
		}
		return changed;
	}
}
