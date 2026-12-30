package dev.marston.randomloot.loot.modifiers;

import static dev.marston.randomloot.loot.modifiers.TraitEffect.dealBonusDamage;
import static dev.marston.randomloot.loot.modifiers.TraitEffect.weaponDamage;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.SOUND;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.action;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.bonus;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.choosing;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.only;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.requireOther;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.shareOrAmount;

import com.google.gson.JsonParseException;
import dev.marston.randomloot.advancements.ModCriteria;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;

/** Effects that hurt, and those a hit is usually about. */
final class HitEffects {
	private HitEffects() {
	}

	static void register() {
		action("bonus_damage", (f, trigger) -> {
			requireOther(f, trigger);
			LevelValue share = shareOrAmount(f);
			LevelValue amount = f.notNegative("amount", f.optionalLevel("amount", 0));
			return fx -> fx.act = (event, subject) -> dealBonusDamage(event, subject,
					weaponDamage(event) * fx.at(share) + fx.at(amount));
		});
		choosing("change_damage", Set.of(On.HIT, On.HURT), null, (f, trigger) -> {
			if (Stream.of("reduce", "multiply", "add", "max").noneMatch(f::has)) {
				throw new JsonParseException(f.at("multiply") + ", reduce, add or max is missing");
			}
			LevelValue reduce = f.has("reduce") ? f.chance("reduce") : LevelValue.constant(0);
			LevelValue multiply = f.notNegative("multiply", f.optionalLevel("multiply", 1));
			LevelValue add = f.optionalLevel("add", 0);
			LevelValue max = f.notNegative("max", f.optionalLevel("max", Float.MAX_VALUE));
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
				return (float) Math.clamp((double) Math.min(damage, Float.MAX_VALUE) * (1.0f - fx.at(reduce)) * fx.at(multiply)
						+ fx.at(add), 0.0, Math.max(0.0f, fx.at(max)));
			};
		});
		bonus("execute", (f, trigger) -> fx -> fx.act = (event, subject) -> {
			if (!dealBonusDamage(event, subject, Float.MAX_VALUE)) {
				return false;
			}
			ModCriteria.traitUsed(event.holder(), fx.trait);
			event.serverLevel().sendParticles(ParticleTypes.CRIT, subject.getX(), subject.getY() + subject.getBbHeight() / 2,
					subject.getZ(), 20, 0.5, 0.5, 0.5, 0.1);
			event.level().playSound(null, subject.getX(), subject.getY(), subject.getZ(), SoundEvents.PLAYER_ATTACK_CRIT,
					SoundSource.PLAYERS, 1.0f, 0.5f);
			return true;
		});
	}
}
