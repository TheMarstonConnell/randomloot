package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.stats.ModStat;
import static dev.marston.randomloot.loot.modifiers.TraitEffect.weaponDamage;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.SOUND;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.action;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.needsPace;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.needsTarget;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.only;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.passive;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.shareOrAmount;

import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;
import dev.marston.randomloot.Config;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.modifiers.Conditions.When;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.Trigger.Target;
import dev.marston.randomloot.loot.modifiers.effects.AttributeBoost;
import dev.marston.randomloot.loot.modifiers.effects.WhisperLimiter;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.function.BinaryOperator;
import java.util.function.ToDoubleFunction;
import java.util.function.ToLongFunction;
import java.util.function.ToDoubleBiFunction;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Util;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.food.FoodConstants;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Effects on the holder or somebody else, on the gear itself, and on the world around them. */
final class HolderEffects {
	private static final WhisperLimiter WHISPERS = new WhisperLimiter();
	private static final int MAX_FIREBALL = 64;

	private HolderEffects() {
	}

	/** What {@code give} can give, or take. */
	private enum What {
		HEALTH, FOOD, EXPERIENCE, FIRE, DURABILITY
	}

	/** False when that changes nothing. */
	private static boolean give(What what, TraitEvent event, LivingEntity subject, float amount) {
		int whole = Math.round(amount);
		switch (what) {
		case HEALTH -> {
			float before = subject.getHealth();
			if (amount <= 0 || before >= subject.getMaxHealth()) {
				return false;
			}
			if (event.on() == On.DEATH && subject == event.holder()) {
				// The game heals nobody who has no health left, and that is what cheats death.
				subject.setHealth(amount);
			} else {
				subject.heal(amount);
			}
			return subject.getHealth() != before;
		}
		case FOOD -> {
			if (!(subject instanceof Player player)) {
				return false;
			}
			int before = player.getFoodData().getFoodLevel();
			int after = (int) Math.clamp((long) before + whole, 0, Math.max(before, FoodConstants.MAX_FOOD));
			player.getFoodData().setFoodLevel(after);
			return after != before;
		}
		case EXPERIENCE -> {
			if (whole == 0 || !(subject instanceof Player player)) {
				return false;
			}
			int level = player.experienceLevel;
			float progress = player.experienceProgress;
			player.giveExperiencePoints(whole);
			return player.experienceLevel != level || player.experienceProgress != progress;
		}
		case FIRE -> {
			int before = subject.getRemainingFireTicks();
			subject.setRemainingFireTicks(Math.round(amount * 20));
			return subject.getRemainingFireTicks() != before;
		}
		default -> {
			ItemStack gear = event.gear();
			if (whole < 0) {
				if (gear.isEmpty() || !(subject instanceof ServerPlayer player)) {
					return false;
				}
				int before = gear.getDamageValue();
				TraitDispatch.spendDurability(gear, -whole, player, player.getEquipmentSlotForItem(gear));
				return gear.isEmpty() || gear.getDamageValue() != before;
			}
			if (whole == 0 || gear.getDamageValue() == 0) {
				return false;
			}
			ModStat.DURABILITY_MENDED.award(event.holder(), Math.min(whole, gear.getDamageValue()));
			gear.setDamageValue(gear.getDamageValue() - whole);
			return true;
		}
		}
	}

	private static Holder<MobEffect> effect(JsonFields f) {
		Holder<MobEffect> effect = f.decode("effect", BuiltInRegistries.MOB_EFFECT.holderByNameCodec());
		f.words.put("effect", () -> effect.value().getDisplayName().getString().toLowerCase());
		return effect;
	}

	/** Which way somebody or something is moved. */
	private enum Direction {
		/** Where whom it happens to looks. */
		LOOK,
		/** From the holder to whom it happens to. */
		AWAY,
		UP,
		DOWN;

		@Nullable
		static Direction read(JsonFields f, Trigger trigger, @Nullable Direction fallback) {
			Direction direction = f.choice("direction", Direction.class, fallback);
			if (direction == AWAY && trigger.target() == Target.HOLDER) {
				throw new JsonParseException(f.at("direction") + " cannot be away for the holder; use another one, or another target");
			}
			return direction;
		}

		Vec3 from(LivingEntity holder, LivingEntity subject) {
			return switch (this) {
			case LOOK -> subject.getLookAngle();
			case AWAY -> subject.position().subtract(holder.position()).normalize();
			case UP -> new Vec3(0, 1, 0);
			case DOWN -> new Vec3(0, -1, 0);
			};
		}
	}

	/** The ground with room to stand on at {@code target} or up to 5 blocks below, or null. */
	@Nullable
	private static BlockPos landing(Level level, BlockPos target) {
		for (int down = 0; down <= 5; down++) {
			BlockPos feet = target.above().below(down);
			if (level.getBlockState(feet.below()).isSolid() && level.getBlockState(feet).isAir()
					&& level.getBlockState(feet.above()).isAir()) {
				return feet;
			}
		}
		return null;
	}

	private static void ownGear(JsonFields f, Trigger trigger, String does) {
		if (trigger.target() != Target.HOLDER) {
			throw new JsonParseException(f.at("target") + " should be holder, whose own gear " + does);
		}
	}

	/** Refuses what only makes sense for something that happens. */
	private static void lasts(JsonFields f, String... keys) {
		for (String key : keys) {
			if (f.has(key)) {
				throw new JsonParseException(f.at(key) + " does not work here: this lasts as long as its when holds");
			}
		}
	}

	static void register() {
		action("apply_effect", (f, trigger) -> {
			Holder<MobEffect> effect = effect(f);
			LevelValue seconds = f.level("seconds");
			LevelValue amplifier = f.level("amplifier", 0);
			if (!amplifier.isLive()) {
				// What the game calls it: amplifier 1 is Poison II.
				f.numbers.put("tier", step -> amplifier.at(step) + 1);
			}
			boolean ambient = f.flag("ambient", false);
			boolean particles = f.flag("particles", false);
			boolean onlyIfAbsent = f.flag("only_if_absent", false);
			return fx -> fx.act = (event, subject) -> !(onlyIfAbsent && subject.hasEffect(effect))
					&& subject.addEffect(new MobEffectInstance(effect, Math.round(fx.at(seconds) * 20),
							Math.max(0, fx.whole(amplifier)), ambient, particles));
		});
		action("change_effects", (f, trigger) -> {
			if (Stream.of("multiply", "add_seconds", "add_levels").noneMatch(f::has)) {
				throw new JsonParseException(f.at("multiply") + ", add_seconds or add_levels is missing");
			}
			if (f.has("effect") && f.has("kind")) {
				throw new JsonParseException(f.at("effect") + " and " + f.at("kind") + " cannot go together");
			}
			Holder<MobEffect> only = f.has("effect") ? effect(f) : null;
			MobEffectCategory kind = f.choice("kind", MobEffectCategory.class, null);
			LevelValue multiply = f.notNegative("multiply", f.optionalLevel("multiply", 1));
			LevelValue addSeconds = f.optionalLevel("add_seconds", 0);
			LevelValue addLevels = f.optionalLevel("add_levels", 0);
			LevelValue max = f.notNegative("max", f.optionalLevel("max", 600));
			boolean always = !f.has("interval");
			if (f.has("add_seconds") || f.has("add_levels")) {
				needsPace(f, trigger);
			}
			return fx -> fx.act = (event, subject) -> {
				boolean acted = false;
				// A copy, since this changes the list.
				for (MobEffectInstance active : List.copyOf(subject.getActiveEffects())) {
					if (only != null ? !active.getEffect().equals(only) : kind != null && active.getEffect().value().getCategory() != kind) {
						continue;
					}
					float times = fx.at(multiply);
					int level = (int) Math.clamp((long) active.getAmplifier() + fx.whole(addLevels), -1, 255);
					int ticks = active.getDuration();
					int left = ticks;
					if (!active.isInfiniteDuration()) {
						// All the time, it runs down slower or faster. Anything else changes what is left at once.
						boolean slowly = always && event.on() == On.HOLD;
						double time = slowly ? ticks + 1 - 1.0 / times : (double) ticks * times + fx.at(addSeconds) * 20.0;
						if (!slowly && time > ticks) {
							time = Math.max(ticks, Math.min(time, fx.at(max) * 20.0));
						}
						left = (int) Math.clamp(Math.floor(time + event.level().getRandom().nextDouble()), 0, 20_000_000);
					}
					if (times == 0 || level < 0 || left == 0) {
						acted |= subject.removeEffect(active.getEffect());
					} else if (left != ticks || level != active.getAmplifier()) {
						MobEffectInstance changed = new MobEffectInstance(active.getEffect(), left, level, active.isAmbient(),
								active.isVisible(), active.showIcon());
						if (left >= ticks && level >= active.getAmplifier()) {
							acted |= subject.addEffect(changed);
						} else {
							// Adding never makes one shorter or weaker.
							subject.forceAddEffect(changed, event.holder());
							acted = true;
						}
					}
				}
				return acted;
			};
		});
		action("give", (f, trigger) -> {
			What what = f.choice("what", What.class);
			boolean health = what == What.HEALTH;
			only(f, "share", health, "health");
			LevelValue share = health ? shareOrAmount(f) : LevelValue.constant(0);
			LevelValue given = health ? f.optionalLevel("amount", 0) : f.level("amount");
			LevelValue amount = health || what == What.FIRE ? f.notNegative("amount", given) : given;
			boolean keep = f.flag("keep_amount", false);
			only(f, "keep_amount", !health && what != What.FIRE, "whole numbers: food, experience and durability");
			if (what == What.DURABILITY) {
				ownGear(f, trigger, "changes");
				if (!amount.isLive() && !f.isLive("chance")) {
					// How many times as fast the gear wears.
					LevelValue chance = f.numbers.getOrDefault("chance", LevelValue.constant(1));
					f.numbers.put("rate", step -> 1 - chance.at(step) * amount.at(step));
				}
			}
			return fx -> {
				LevelValue much = keep ? fx.keptWhole("amount", ModifierConstants.POINTS, amount) : amount;
				fx.act = (event, subject) -> give(what, event, subject, weaponDamage(event) * fx.at(share) + fx.at(much));
			};
		});
		action("message", (f, trigger) -> {
			List<Component> lines = f.decode("text", ExtraCodecs.compactListCodec(ComponentSerialization.CODEC));
			if (lines.isEmpty()) {
				throw new JsonParseException(f.at("text") + " should not be empty");
			}
			boolean whisper = f.flag("whisper", false);
			return fx -> fx.act = (event, subject) -> {
				if (!(subject instanceof ServerPlayer player)
						|| whisper && !WHISPERS.tryWhisper(player.getUUID(), Util.getMillis(), Config.LIVING_WHISPERS_PER_MINUTE.get())) {
					return false;
				}
				Component line = Util.getRandom(lines, event.level().getRandom());
				player.sendSystemMessage(whisper ? line.copy().withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC) : line);
				return true;
			};
		});
		action("launch", (f, trigger) -> {
			Direction direction = Direction.read(f, trigger, Direction.AWAY);
			LevelValue strength = f.level("strength");
			LevelValue lift = f.level("lift", direction == Direction.AWAY ? 0.3f : 0);
			return fx -> fx.act = (event, subject) -> {
				Vec3 way = direction.from(event.holder(), subject).scale(fx.at(strength));
				Vec3 push = new Vec3(way.x, fx.at(lift) + (direction == Direction.AWAY ? 0 : way.y), way.z);
				if (push.lengthSqr() == 0) {
					return false;
				}
				subject.setDeltaMovement(subject.getDeltaMovement().add(push));
				// Players move themselves, so they have to be told.
				subject.syncVelocity = true;
				return true;
			};
		});
		action("teleport", On.USE, Target.HOLDER, 10, (f, trigger) -> {
			Direction direction = Direction.read(f, trigger, Direction.LOOK);
			LevelValue distance = f.reach("distance");
			boolean intoBlocks = f.flag("into_blocks", false);
			only(f, "into_blocks", direction == Direction.DOWN, "down");
			return fx -> fx.act = (event, subject) -> {
				float far = fx.at(distance);
				Vec3 to = subject.position().add(direction.from(event.holder(), subject).scale(far));
				if (intoBlocks) {
					// All the way through a floor with nothing under it, else only partly into the ground.
					BlockPos below = BlockPos.containing(to.add(0, -0.5, 0));
					// Not out of the bottom of the world either.
					boolean isOpen = !event.level().isOutsideBuildHeight(below) && !event.level().getBlockState(below).isSolid();
					subject.teleportTo(to.x, isOpen ? to.y : subject.getY() - Math.min(far, 0.9), to.z);
					subject.setDeltaMovement(0, 0, 0);
					subject.syncVelocity = true;
					return true;
				}
				BlockPos ground = landing(event.level(), BlockPos.containing(to));
				if (ground == null) {
					return false;
				}
				subject.teleportTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
				event.serverLevel().sendParticles(ParticleTypes.PORTAL, subject.getX(), subject.getY() + 1, subject.getZ(), 32, 0.5,
						0.5, 0.5, 0.1);
				subject.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.0f, 1.0f);
				if (subject == event.holder()) {
					ModStat.TELEPORTS.award(subject);
				}
				return true;
			};
		});
		action("summon", (f, trigger) -> {
			EntityType<?> entity = f.decode("entity", EntityType.CODEC);
			// With a direction it is thrown, by the holder.
			Direction direction = Direction.read(f, trigger, null);
			if (entity == EntityTypes.FIREBALL && direction == null) {
				throw new JsonParseException(f.at("direction") + " is missing, and a fireball needs one");
			}
			only(f, "strength", direction != null, "a summon with a direction");
			LevelValue strength = f.level("strength", 1);
			only(f, "power", entity == EntityTypes.FIREBALL, "minecraft:fireball");
			LevelValue power = f.count("power", 1, 0);
			boolean keepCost = f.flag("keep_cost", false);
			return fx -> {
				if (keepCost) {
					fx.cost = fx.keptWhole("cost", "DAMAGE", trigger.cost());
				}
				fx.act = (event, subject) -> {
					LivingEntity holder = event.holder();
					Vec3 way = direction == null ? Vec3.ZERO : direction.from(holder, subject);
					// Lightning strikes the subject, wherever the event was. What is thrown starts far enough out not to hit the holder.
					Vec3 pos = direction != null ? new Vec3(holder.getX() + way.x * 2.5, holder.getY(0.5) + 0.5, holder.getZ() + way.z * 2.5)
							: entity == EntityTypes.LIGHTNING_BOLT ? subject.position() : event.at(subject);
					Entity summoned = entity == EntityTypes.FIREBALL
							? new LargeFireball(event.level(), holder, way, Math.min(fx.whole(power), MAX_FIREBALL))
							: entity.create(event.serverLevel(), null, BlockPos.containing(pos), EntitySpawnReason.MOB_SUMMONED, false, false);
					if (summoned == null) {
						return false;
					}
					summoned.setPos(pos.x, pos.y, pos.z);
					if (direction != null) {
						summoned.setDeltaMovement(way.scale(fx.at(strength)));
						if (summoned instanceof Projectile projectile) {
							projectile.setOwner(holder);
						}
					}
					if (!event.level().addFreshEntity(summoned)) {
						return false;
					}
					ModStat counted = entity == EntityTypes.FIREBALL ? ModStat.FIREBALLS_THROWN
							: entity == EntityTypes.LIGHTNING_BOLT ? ModStat.LIGHTNING_STRIKES
							: entity == EntityTypes.BEE ? ModStat.BEES_RELEASED : null;
					if (counted != null) {
						counted.award(holder);
					}
					if (summoned instanceof LightningBolt bolt) {
						// Only the subject is struck, and nothing catches fire.
						bolt.setVisualOnly(true);
						bolt.setCause(holder instanceof ServerPlayer player ? player : null);
						subject.damageCooldownTime = 0;
						subject.thunderHit(event.serverLevel(), bolt);
					}
					return true;
				};
			};
		});
		action("run_function", (f, trigger) -> {
			Identifier id = f.decode("function", Identifier.CODEC);
			return fx -> fx.act = (event, subject) -> {
				MinecraftServer server = event.serverLevel().getServer();
				var function = server.getFunctions().get(id);
				if (function.isEmpty()) {
					RandomLoot.LOGGER.debug("Trait {} runs {}, which is not a function", fx.trait.tagName(), id);
					return false;
				}
				// As much permission as the server gives any datapack's function, and no chat output.
				server.getFunctions().execute(function.get(), server.createCommandSourceStack(event.serverLevel())
						.withPermission(server.getFunctionCompilationPermissions()).withSuppressedOutput().withEntity(subject)
						.withPosition(event.at(subject)).withRotation(subject.getRotationVector()));
				return true;
			};
		});
		action("particles", (f, trigger) -> {
			ParticleOptions particle = f.decode("particle", ParticleTypes.CODEC);
			return fx -> fx.act = (event, subject) -> {
				Modifier.TrackEntityParticle(event.serverLevel(), subject, particle);
				return true;
			};
		});
		action("play_sound", (f, trigger) -> {
			Holder<SoundEvent> sound = f.decode("sound", SOUND);
			LevelValue volume = f.level("volume", 1);
			LevelValue pitch = f.level("pitch", 1);
			return fx -> fx.act = (event, subject) -> {
				Vec3 pos = subject == event.holder() ? event.at(subject) : subject.position();
				event.level().playSound(null, pos.x, pos.y, pos.z, sound, subject.getSoundSource(),
						fx.at(volume), fx.at(pitch));
				return true;
			};
		});
		action("count", null, Target.HOLDER, 0, (f, trigger) -> {
			ownGear(f, trigger, "counts");
			needsPace(f, trigger);
			String counter = f.counter("counter");
			boolean perType = f.flag("per_type", false);
			if (perType) {
				needsTarget(f, "per_type", trigger.on());
			}
			f.counted.add(perType ? counter + Counters.PER_TYPE : counter);
			boolean set = f.has("set");
			if (set && f.has("add")) {
				throw new JsonParseException(f.at("set") + " and " + f.at("add") + " cannot go together");
			}
			LevelValue amount = set ? f.level("set") : f.level("add", 1);
			LevelValue max = f.optionalLevel("max", 1_000_000);
			LevelValue expiresAfter = f.notNegative("expires_after", f.optionalLevel("expires_after", 0));
			String tooltip = f.decode("tooltip", Codec.STRING, null);
			String tooltipZero = f.decode("tooltip_zero", Codec.STRING, tooltip);
			String tooltipField = f.at("tooltip");
			String zeroField = f.at("tooltip_zero");
			return fx -> {
				fx.lore = level -> {
					long time = level == null ? 0 : level.getGameTime();
					String most = perType ? fx.trait.mostCounted(counter, time) : null;
					int count = fx.trait.counter(most == null ? counter : Counters.of(counter, most), time);
					BinaryOperator<String> fill = (field, text) -> text == null ? null : TraitText.fill(field, text.replace("{count}", Integer.toString(count))
							.replace("{most}", most == null ? "" : LootUtils.titleCase(most)), fx.trait.effects());
					// Both of them each time, so that loading the trait finds what is wrong with either.
					String counted = fill.apply(tooltipField, tooltip);
					String zero = fill.apply(zeroField, tooltipZero);
					String text = count == 0 ? zero : counted;
					return text == null ? null : Modifier.makeComp(text, ChatFormatting.GRAY);
				};
				fx.act = (event, subject) -> {
					if (perType && event.other() == null) {
						return false;
					}
					String name = perType ? Counters.of(counter, event.other()) : counter;
					long time = event.level().getGameTime();
					int before = Counters.get(event.gear(), fx.trait.tagName(), name, time);
					int after = Math.clamp((set ? 0L : before) + fx.whole(amount), 0, Math.max(0, fx.whole(max)));
					int lasts = Math.round(fx.at(expiresAfter) * 20);
					// Writing to held gear resets the block its holder is mining, so only when there is something to write.
					if (after == before && (lasts == 0 || after == 0)) {
						return false;
					}
					Counters.set(event.gear(), fx.trait.tagName(), name, after, lasts == 0 ? 0 : time + lasts);
					return true;
				};
			};
		});
		passive("attribute", f -> {
			lasts(f, "chance", "interval", "cooldown", "every", "block_type");
			Holder<Attribute> attribute = f.decode("attribute", BuiltInRegistries.ATTRIBUTE.holderByNameCodec());
			f.words.put("attribute", () -> Component.translatable(attribute.value().getDescriptionId()).getString().toLowerCase());
			LevelValue amount = f.level("amount");
			AttributeModifier.Operation operation = f.decode("operation", AttributeModifier.Operation.CODEC,
					AttributeModifier.Operation.ADD_VALUE);
			String path = f.path();
			LevelValue pace = f.has("fluctuates") ? f.notNegative("fluctuates", f.level("fluctuates")) : null;
			return fx -> {
				if (pace == null) {
					fx.act = (event, subject) -> AttributeBoost.renew(event, fx.trait, path, attribute, fx.at(amount), operation);
					return;
				}
				Stored<Long> seed = fx.stored("chaoticSeed", 12345L);
				ToLongFunction<TraitEffect> interval = each -> Math.max(1, Math.round(each.at(pace) * 20));
				// A low roll adds nothing, rather than take something away.
				ToDoubleFunction<Level> now = level -> fx.at(amount)
						* Math.max(0, fluctuation(level, seed.get(), interval.applyAsLong(fx)));
				fx.granted = random -> seed.set(random.nextLong());
				fx.lore = level -> {
					if (fx.unknown(amount) || fx.unknown(pace)) {
						return null;
					}
					if (level == null) {
						return Modifier.makeComp("Unknown", ChatFormatting.GRAY);
					}
					long ticks = interval.applyAsLong(fx);
					double bonus = now.applyAsDouble(level);
					String text = operation == AttributeModifier.Operation.ADD_VALUE ? String.format(Locale.ROOT, "%+.1f", bonus)
							: String.format(Locale.ROOT, "%+d%%", Math.round(bonus * 100));
					return Modifier.makeComp(text + " (" + (int) Math.ceil((ticks - level.getGameTime() % ticks) / 20.0) + "s)",
							bonus > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY);
				};
				fx.act = (event, subject) -> AttributeBoost.renew(event, fx.trait, path, attribute,
						(float) now.applyAsDouble(event.level()), operation);
			};
		}, f -> Conditions.read(f, Set.of(On.HOLD), When.ALWAYS));
		passive("stat_boost", f -> {
			if (f.has("when") && f.onArmor) {
				throw new JsonParseException(f.at("when") + " only works on tools here; use attribute for armor");
			}
			LevelValue share = f.level("share");
			if (share.isLive() && f.onArmor) {
				throw new JsonParseException(f.at("share") + " can only follow something in the game on tools; use attribute for armor");
			}
			boolean held = f.has("when") || !LiveValue.ABOUT_GEAR.containsAll(f.live);
			return fx -> {
				fx.heldSpeed = held;
				fx.speed = share;
			};
		}, f -> {
			Conditions conditions = Conditions.when(f);
			if (!conditions.knownToClient()) {
				// The client works out its own mining speed.
				throw new JsonParseException(f.at("when") + " asks something only the server knows, which cannot change mining speed");
			}
			return conditions;
		});
		passive("change_durability", f -> {
			lasts(f, "interval", "cooldown", "every", "block_type");
			ToDoubleBiFunction<TraitEffect, Float> change = HitEffects.change(f);
			return fx -> fx.wear = (event, points) -> (float) change.applyAsDouble(fx, points);
		}, f -> Conditions.read(f, Set.of(On.HOLD), When.ALWAYS));
	}

	/** From -1 to 1, another one each interval. The seed keeps each piece of gear on its own schedule. */
	private static float fluctuation(Level level, long seed, long interval) {
		// The large prime spreads the periods out.
		Random random = new Random(seed ^ (level.getGameTime() / interval * 6364136223846793005L));
		return random.nextFloat() * 2 - 1;
	}
}
