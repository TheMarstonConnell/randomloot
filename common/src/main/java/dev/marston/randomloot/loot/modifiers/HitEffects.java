package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.stats.ModStat;
import static dev.marston.randomloot.loot.modifiers.TraitEffect.dealBonusDamage;
import static dev.marston.randomloot.loot.modifiers.TraitEffect.weaponDamage;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.SOUND;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.action;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.choosing;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.only;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.shareOrAmount;

import com.google.gson.JsonParseException;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.Set;
import java.util.function.ToDoubleBiFunction;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;

/** Effects that hurt, and those a hit is usually about. */
final class HitEffects {
	private HitEffects() {
	}

	/** The fields that change an amount: of damage, or of durability to lose. */
	static ToDoubleBiFunction<TraitEffect, Float> change(JsonFields f) {
		if (Stream.of("reduce", "multiply", "add", "max").noneMatch(f::has)) {
			throw new JsonParseException(f.at("multiply") + ", reduce, add or max is missing");
		}
		LevelValue reduce = f.has("reduce") ? f.chance("reduce") : LevelValue.constant(0);
		LevelValue multiply = f.notNegative("multiply", f.optionalLevel("multiply", 1));
		LevelValue add = f.optionalLevel("add", 0);
		LevelValue max = f.notNegative("max", f.optionalLevel("max", Float.MAX_VALUE));
		return (fx, amount) -> Math.clamp((double) Math.min(amount, Float.MAX_VALUE) * (1.0f - fx.at(reduce)) * fx.at(multiply)
				+ fx.at(add), 0.0, Math.max(0.0f, fx.at(max)));
	}

	static void register() {
		action("bonus_damage", (f, trigger) -> {
			if (trigger.target() == Trigger.Target.HOLDER) {
				throw new JsonParseException(f.at("target") + " cannot be the holder here");
			}
			LevelValue share = shareOrAmount(f);
			LevelValue amount = f.notNegative("amount", f.optionalLevel("amount", 0));
			return fx -> fx.act = (event, subject) -> {
				// The swing itself, or an earlier trait, may have killed it already.
				boolean wasAlive = !subject.isDeadOrDying();
				boolean dealt = dealBonusDamage(event, subject, weaponDamage(event) * fx.at(share) + fx.at(amount));
				if (wasAlive && subject.isDeadOrDying() && fx.trait.tagName().equals("executioner")) {
					ModStat.EXECUTIONS.award(event.holder());
				}
				return dealt;
			};
		});
		choosing("change_damage", Set.of(On.HIT, On.HURT), null, (f, trigger) -> {
			ToDoubleBiFunction<TraitEffect, Float> change = change(f);
			only(f, "damage_type", trigger.on().equals(Set.of(On.HURT)), "hurt");
			TagKey<DamageType> type = f.decode("damage_type", TagKey.hashedCodec(Registries.DAMAGE_TYPE), null);
			Holder<SoundEvent> sound = f.decode("sound", SOUND, null);
			return fx -> fx.damage = (event, damage) -> {
				if (event.source() != null && (event.source().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
						|| type != null && !event.source().is(type))) {
					return damage;
				}
				LivingEntity holder = event.holder();
				if (sound != null) {
					holder.level().playSound(null, holder.getX(), holder.getY(), holder.getZ(), sound, holder.getSoundSource(),
							1.0f, 1.0f);
				}
				return (float) change.applyAsDouble(fx, damage);
			};
		});
	}
}
