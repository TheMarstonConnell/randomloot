package dev.marston.randomloot.loot.modifiers;

import static dev.marston.randomloot.loot.modifiers.TraitEffect.dealBonusDamage;
import static dev.marston.randomloot.loot.modifiers.TraitEffect.weaponDamage;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.SOUND;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.action;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.bonus;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.choosing;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.needsPace;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.only;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.requireOther;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.shareOrAmount;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.speed;

import com.google.common.collect.Maps;
import com.google.gson.JsonParseException;
import dev.marston.randomloot.advancements.ModCriteria;
import dev.marston.randomloot.loot.LootItem;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.modifiers.Conditions.When;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.Trigger.Target;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.ToLongFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Effects that hurt, and those a hit is usually about. */
final class HitEffects {
	private HitEffects() {
	}

	private static boolean isOwner(ItemStack gear, LivingEntity entity) {
		return LootUtils.getOwnerUUID(gear).equals(entity.getStringUUID());
	}

	private static float wornShare(ItemStack gear) {
		return gear.getMaxDamage() <= 0 ? 0.0f : gear.getDamageValue() / (float) gear.getMaxDamage();
	}

	@Nullable
	private static String mostKilled(Map<String, Integer> kills) {
		return kills.entrySet().stream().filter(entry -> entry.getValue() > 0).reduce((a, b) -> b.getValue() > a.getValue() ? b : a)
				.map(Map.Entry::getKey).orElse(null);
	}

	/** How much this one adds right now, which may be less than nothing. The seed keeps each piece of gear on its own schedule. */
	private static float fluctuation(Level level, long seed, long interval, float max) {
		// The large prime spreads the periods out.
		Random random = new Random(seed ^ (level.getGameTime() / interval * 6364136223846793005L));
		return random.nextFloat() * 2 * max - max;
	}

	/** What {@code change} makes of the damage. Nothing changes /kill, the void or another type of damage than asked for. */
	private static TraitEffect.Change<Float> unless(@Nullable TagKey<DamageType> type, TraitEffect.Change<Float> change) {
		return (event, damage) -> event.source() != null && (event.source().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
				|| type != null && !event.source().is(type)) ? damage : change.of(event, damage);
	}

	@Nullable
	private static TagKey<DamageType> damageType(JsonFields f, Trigger trigger) {
		only(f, "damage_type", trigger.on().equals(Set.of(On.HURT)), "hurt");
		return f.decode("damage_type", TagKey.hashedCodec(Registries.DAMAGE_TYPE), null);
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
			if (!f.has("multiply") && !f.has("add") && !f.has("max")) {
				throw new JsonParseException(f.at("multiply") + ", " + f.at("add") + " or " + f.at("max") + " is missing");
			}
			LevelValue multiply = f.notNegative("multiply", f.optionalLevel("multiply", 1));
			LevelValue add = f.optionalLevel("add", 0);
			LevelValue max = f.notNegative("max", f.optionalLevel("max", Float.MAX_VALUE));
			TagKey<DamageType> type = damageType(f, trigger);
			return fx -> fx.damage = unless(type, (event, damage) -> (float) Math.clamp(
					(double) Math.min(damage, Float.MAX_VALUE) * fx.at(multiply) + fx.at(add), 0.0, Math.max(0.0f, fx.at(max))));
		});
		choosing("reduce_damage", Set.of(On.HIT, On.HURT), Set.of(On.HURT), (f, trigger) -> {
			LevelValue share = f.level("share");
			TagKey<DamageType> type = damageType(f, trigger);
			Holder<SoundEvent> sound = f.decode("sound", SOUND, null);
			return fx -> fx.damage = unless(type, (event, damage) -> {
				LivingEntity holder = event.holder();
				if (sound != null) {
					holder.level().playSound(null, holder.getX(), holder.getY(), holder.getZ(), sound, holder.getSoundSource(),
							1.0f, 1.0f);
				}
				return damage * (1.0f - fx.at(share));
			});
		});
		action("reflect_damage", On.HURT, Target.TARGET, 0, (f, trigger) -> {
			requireOther(f, trigger);
			LevelValue share = f.level("share");
			return fx -> fx.act = (event, subject) -> {
				float amount = event.amount() * fx.at(share);
				if (event.on() == On.HIT || event.on() == On.CRITICAL_HIT) {
					return dealBonusDamage(event, subject, amount);
				}
				subject.hurt(event.holder().damageSources().thorns(event.holder()), amount);
				return true;
			};
		});
		bonus("combo", (f, trigger) -> {
			needsPace(f, trigger);
			LevelValue share = f.level("share");
			LevelValue window = f.count("seconds", 2, 1);
			return fx -> {
				LevelValue seconds = fx.keptWhole("seconds", ModifierConstants.POINTS, window);
				Stored<Long> last = fx.stored(ModifierConstants.CHARGED, 0L);
				fx.lore = level -> level == null || fx.unknown(seconds) ? null : Modifier.makeComp(
						ChargeTracker.getCharge(level, last.get(), fx.whole(seconds)) < 1.0f ? "Ready" : "Not Ready", ChatFormatting.RED);
				fx.act = (event, subject) -> {
					boolean open = ChargeTracker.getCharge(event.level(), last.get(), fx.whole(seconds)) < 1.0f;
					boolean hurt = open && dealBonusDamage(event, subject, weaponDamage(event) * fx.at(share));
					if (open) {
						Modifier.TrackEntityParticle(event.level(), subject, ParticleTypes.CRIT);
					}
					last.set(event.level().getGameTime());
					return hurt;
				};
			};
		});
		bonus("crowd_bonus", (f, trigger) -> {
			LevelValue perMob = f.level("per_mob");
			LevelValue max = f.level("max", 0.5f);
			LevelValue radius = f.notNegative("radius", f.reach("radius", 10));
			return fx -> fx.act = (event, subject) -> {
				double size = 2 * fx.at(radius);
				int nearby = event.level().getEntitiesOfClass(LivingEntity.class, AABB.ofSize(subject.position(), size, size, size),
						entity -> entity.getType().equals(subject.getType()) && entity != subject && entity.isAlive()).size();
				return dealBonusDamage(event, subject, weaponDamage(event) * Math.min(nearby * fx.at(perMob), fx.at(max)));
			};
		});
		bonus("execute", (f, trigger) -> {
			LevelValue below = f.level("below");
			return fx -> fx.act = (event, subject) -> {
				if (subject.getHealth() / subject.getMaxHealth() > fx.at(below)) {
					return false;
				}
				dealBonusDamage(event, subject, Float.MAX_VALUE);
				ModCriteria.traitUsed(event.holder(), fx.trait);
				event.serverLevel().sendParticles(ParticleTypes.CRIT, subject.getX(), subject.getY() + subject.getBbHeight() / 2,
						subject.getZ(), 20, 0.5, 0.5, 0.5, 0.1);
				event.level().playSound(null, subject.getX(), subject.getY(), subject.getZ(), SoundEvents.PLAYER_ATTACK_CRIT,
						SoundSource.PLAYERS, 1.0f, 0.5f);
				return true;
			};
		});
		bonus("first_strike", (f, trigger) -> {
			LevelValue share = f.level("share");
			// A hit has landed already, so its event says what the target had before.
			return fx -> fx.act = (event, subject) -> (event.on() == On.HIT ? event.before() > 0
					: subject.getHealth() >= subject.getMaxHealth())
					&& dealBonusDamage(event, subject, weaponDamage(event) * fx.at(share));
		});
		bonus("fluctuating_damage", (f, trigger) -> {
			LevelValue max = f.level("max", 0.5f);
			LevelValue seconds = f.level("seconds", 5);
			return fx -> {
				Stored<Long> seed = fx.stored("chaoticSeed", 12345L);
				ToLongFunction<TraitEffect> interval = each -> Math.max(1, Math.round(each.at(seconds) * 20));
				fx.granted = random -> seed.set(random.nextLong());
				fx.lore = level -> {
					if (fx.unknown(max) || fx.unknown(seconds)) {
						return null;
					}
					if (level == null) {
						return Modifier.makeComp("Unknown", ChatFormatting.GRAY);
					}
					long ticks = interval.applyAsLong(fx);
					// A low roll adds nothing: it cannot weaken a hit that has landed.
					int percent = Math.max(0, Math.round(fluctuation(level, seed.get(), ticks, fx.at(max)) * 100));
					return Modifier.makeComp("+" + percent + "% (" + (int) Math.ceil((ticks - level.getGameTime() % ticks) / 20.0) + "s)",
							percent > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY);
				};
				fx.act = (event, subject) -> dealBonusDamage(event, subject, weaponDamage(event)
						* fluctuation(event.level(), seed.get(), interval.applyAsLong(fx), fx.at(max)));
			};
		});
		action("lightning", On.HIT, null, 0, (f, trigger) -> {
			LevelValue pause = f.count("seconds", 10, 1);
			return fx -> {
				LevelValue seconds = fx.keptWhole("seconds", ModifierConstants.POINTS, pause);
				Stored<Long> last = fx.stored(ModifierConstants.CHARGED, 0L);
				fx.lore = level -> level == null || fx.unknown(seconds) ? null : Modifier.makeComp(String.format("%.0f%% Charged",
						ChargeTracker.getCharge(level, last.get(), fx.whole(seconds)) * 100.0f), ChatFormatting.GREEN);
				fx.ready = event -> ChargeTracker.getCharge(event.level(), last.get(), fx.whole(seconds)) >= 1.0f;
				fx.ran = event -> last.set(event.level().getGameTime());
				fx.act = (event, subject) -> {
					LightningBolt bolt = new LightningBolt(EntityTypes.LIGHTNING_BOLT, event.level());
					bolt.setPos(subject.position());
					if (event.holder() instanceof ServerPlayer player) {
						bolt.setCause(player);
					}
					// Only the subject is struck, and nothing catches fire.
					bolt.setVisualOnly(true);
					event.level().addFreshEntity(bolt);
					subject.damageCooldownTime = 0;
					subject.thunderHit(event.serverLevel(), bolt);
					ModCriteria.traitUsed(event.holder(), fx.trait);
					return true;
				};
			};
		});
		bonus("low_health_bonus", (f, trigger) -> {
			LevelValue scale = f.level("scale");
			return fx -> fx.act = (event, subject) -> dealBonusDamage(event, subject, weaponDamage(event) * fx.at(scale)
					* (event.holder().getMaxHealth() / Math.max(event.holder().getHealth(), 1.0f) - 1));
		});
		action("most_killed_bonus", Set.of(On.HIT, On.KILL), Target.TARGET, 0, When.ALWAYS, (f, trigger) -> {
			if (!trigger.on().contains(On.KILL)) {
				throw new JsonParseException(f.at("on") + " should include kill, which is what it counts");
			}
			if (trigger.target() != Target.TARGET) {
				throw new JsonParseException(f.at("target") + " should be target here");
			}
			LevelValue share = f.level("share");
			return fx -> {
				Stored<Map<String, Integer>> kills = fx.stored("killCounts", new HashMap<>(), (tag, key, none) -> {
					CompoundTag counts = tag.getCompoundOrEmpty(key);
					return new HashMap<>(Maps.toMap(counts.keySet(), entity -> counts.getIntOr(entity, 0)));
				}, (tag, key, counts) -> {
					CompoundTag stored = new CompoundTag();
					counts.forEach(stored::putInt);
					tag.put(key, stored);
				});
				fx.lore = level -> {
					String nemesis = mostKilled(kills.get());
					return fx.unknown(share) ? null : Modifier.makeComp(nemesis == null ? "No nemesis yet"
							: LootUtils.titleCase(nemesis) + " +" + Math.round(fx.at(share) * 100) + "%", ChatFormatting.GRAY);
				};
				fx.act = (event, subject) -> {
					String type = EntityType.getKey(subject.getType()).toString();
					if (event.on() == On.KILL) {
						kills.get().merge(type, 1, Integer::sum);
						return false;
					}
					return type.equals(mostKilled(kills.get())) && dealBonusDamage(event, subject, weaponDamage(event) * fx.at(share));
				};
			};
		});
		bonus("owner_bonus", (f, trigger) -> {
			LevelValue damage = f.level("damage", 0);
			LevelValue speed = speed(f);
			return fx -> {
				fx.heldSpeed = true;
				fx.speed = (gear, holder) -> isOwner(gear, holder) ? 1.0f + fx.at(speed) : 1.0f;
				fx.act = (event, subject) -> {
					ToolType type = LootUtils.getToolType(event.gear());
					boolean weapon = !(event.gear().getItem() instanceof LootItem) || type == ToolType.SWORD || type == ToolType.AXE;
					return weapon && isOwner(event.gear(), event.holder())
							&& dealBonusDamage(event, subject, weaponDamage(event) * fx.at(damage));
				};
			};
		});
		bonus("wear_bonus", (f, trigger) -> {
			LevelValue damage = f.level("damage", 0);
			LevelValue speed = speed(f);
			return fx -> {
				fx.heldSpeed = speed.isLive();
				fx.speed = (gear, holder) -> 1.0f + wornShare(gear) * fx.at(speed);
				// Through 1 + x and back, which rounds the bonus to the float it has always been.
				fx.act = (event, subject) -> dealBonusDamage(event, subject,
						weaponDamage(event) * (1.0f + wornShare(event.gear()) * fx.at(damage) - 1.0f));
			};
		});
		action("slam", On.HIT, null, 0, (f, trigger) -> fx -> fx.act = (event, subject) -> {
			Vec3 pos = subject.position();
			// All the way through a floor with nothing under it, else partly into the ground.
			boolean floor = !event.level().getBlockState(BlockPos.containing(pos.x, pos.y - 2, pos.z)).isSolid();
			subject.teleportTo(pos.x, pos.y - (floor ? 1.5 : 0.9), pos.z);
			subject.setDeltaMovement(0, 0, 0);
			subject.syncVelocity = true;
			return true;
		});
	}
}
