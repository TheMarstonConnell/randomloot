package dev.marston.randomloot.loot.modifiers;

import static dev.marston.randomloot.loot.modifiers.TraitEffect.weaponDamage;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.SOUND;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.action;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.needsPace;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.only;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.passive;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.shareOrAmount;

import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;
import dev.marston.randomloot.Config;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.advancements.ModCriteria;
import dev.marston.randomloot.loot.modifiers.Conditions.When;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.Trigger.Target;
import dev.marston.randomloot.loot.modifiers.effects.AttributeBoost;
import dev.marston.randomloot.loot.modifiers.effects.WhisperLimiter;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import java.util.function.ToLongFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Effects on the holder or somebody else, on the gear itself, and on the world around them. */
final class HolderEffects {
	private static final WhisperLimiter WHISPERS = new WhisperLimiter();
	private static final List<String> WHISPER_LINES = List.of("pssst...", "hi...", "hissss...", "shhhh...", "hey...",
			"over here...", "...hello?", "mmm...");
	private static final int MAX_FIREBALL = 64;

	private HolderEffects() {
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
		action("remove_effect", (f, trigger) -> {
			Holder<MobEffect> effect = effect(f);
			return fx -> fx.act = (event, subject) -> subject.removeEffect(effect);
		});
		action("extend_effects", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue multiplier = f.level("multiplier");
			LevelValue max = f.notNegative("max", f.level("max", 600));
			MobEffectCategory kind = f.choice("kind", MobEffectCategory.class, MobEffectCategory.BENEFICIAL);
			return fx -> fx.act = (event, subject) -> {
				boolean acted = false;
				// A copy, since addEffect changes the list. None and infinite cannot get longer.
				for (MobEffectInstance active : List.copyOf(subject.getActiveEffects())) {
					int ticks = active.getDuration();
					if (active.getEffect().value().getCategory() != kind || ticks <= 0) {
						continue;
					}
					// Held, it gives back a tick now and then; anything else happens once, so that adds all of it.
					int longer = event.on() != On.HOLD
							? (int) Math.min((double) ticks * fx.at(multiplier), Math.min(fx.at(max), 1_000_000) * 20.0)
							: event.level().getRandom().nextFloat() < 1.0f - 1.0f / fx.at(multiplier) ? ticks + 1 : ticks;
					if (longer > ticks) {
						acted = true;
						subject.addEffect(new MobEffectInstance(active.getEffect(), longer, active.getAmplifier(), active.isAmbient(),
								active.isVisible(), active.showIcon()));
					}
				}
				return acted;
			};
		});
		action("ignite", (f, trigger) -> {
			LevelValue seconds = f.level("seconds");
			return fx -> fx.act = (event, subject) -> {
				subject.setRemainingFireTicks(Math.round(fx.at(seconds) * 20));
				return true;
			};
		});
		action("heal", (f, trigger) -> {
			LevelValue share = shareOrAmount(f);
			LevelValue flat = f.notNegative("amount", f.optionalLevel("amount", 0));
			return fx -> fx.act = (event, subject) -> {
				if (subject.getHealth() >= subject.getMaxHealth()) {
					return false;
				}
				float amount = weaponDamage(event) * fx.at(share) + fx.at(flat);
				if (event.on() == On.DEATH && subject == event.holder()) {
					// The game heals nobody who has no health left, and that is what cheats death.
					subject.setHealth(amount);
				} else {
					subject.heal(amount);
				}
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
		action("drain_food", (f, trigger) -> {
			LevelValue points = f.notNegative("points", f.level("points", 1));
			return fx -> fx.act = (event, subject) -> {
				if (subject instanceof Player player) {
					FoodData food = player.getFoodData();
					food.setFoodLevel(Math.max(0, food.getFoodLevel() - fx.whole(points)));
				}
				return subject instanceof Player;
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
				ModCriteria.traitUsed(event.holder(), fx.trait);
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
					event.level().addFreshEntity(summoned);
					if (summoned instanceof LightningBolt bolt) {
						// Only the subject is struck, and nothing catches fire.
						bolt.setVisualOnly(true);
						bolt.setCause(holder instanceof ServerPlayer player ? player : null);
						subject.damageCooldownTime = 0;
						subject.thunderHit(event.serverLevel(), bolt);
					}
					ModCriteria.traitUsed(holder, fx.trait);
					return true;
				};
			};
		});
		action("run_function", (f, trigger) -> {
			Identifier id = f.decode("function", Identifier.CODEC);
			return fx -> fx.act = (event, subject) -> {
				MinecraftServer server = event.serverLevel().getServer();
				server.getFunctions().get(id).ifPresentOrElse(
						// As much permission as the server gives any datapack's function, and no chat output.
						function -> server.getFunctions().execute(function, server.createCommandSourceStack(event.serverLevel())
								.withPermission(server.getFunctionCompilationPermissions()).withSuppressedOutput().withEntity(subject)
								.withPosition(event.at(subject)).withRotation(subject.getRotationVector())),
						() -> RandomLoot.LOGGER.debug("Trait {} runs {}, which is not a function", fx.trait.tagName(), id));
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
				event.level().playSound(null, subject.getX(), subject.getY(), subject.getZ(), sound, subject.getSoundSource(),
						fx.at(volume), fx.at(pitch));
				return true;
			};
		});
		action("pull_items", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue radius = f.reach("radius");
			LevelValue speed = f.level("speed", 0.15f);
			return fx -> fx.act = (event, subject) -> {
				List<ItemEntity> items = event.level().getEntitiesOfClass(ItemEntity.class,
						subject.getBoundingBox().inflate(fx.at(radius)));
				for (ItemEntity item : items) {
					Vec3 toSubject = subject.position().add(0, subject.getBbHeight() / 2.0, 0).subtract(item.position());
					// Closer than that, the subject picks it up.
					if (toSubject.length() >= 1.0) {
						item.setDeltaMovement(item.getDeltaMovement().scale(0.8).add(toSubject.normalize().scale(fx.at(speed))));
					}
				}
				return !items.isEmpty();
			};
		});
		action("damage_item", null, Target.HOLDER, 0, (f, trigger) -> {
			ownGear(f, trigger, "pays");
			LevelValue points = f.notNegative("points", f.level("points", 1));
			if (!points.isLive() && !f.isLive("chance")) {
				LevelValue chance = f.numbers.getOrDefault("chance", LevelValue.constant(1));
				f.numbers.put("rate", step -> 1 + chance.at(step) * points.at(step));
			}
			return fx -> fx.act = (event, subject) -> {
				if (subject instanceof ServerPlayer player) {
					TraitDispatch.spendDurability(event.gear(), fx.whole(points), player, player.getEquipmentSlotForItem(event.gear()));
				}
				return subject instanceof ServerPlayer;
			};
		});
		action("self_repair", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue points = f.notNegative("points", f.level("points", 1));
			boolean whispers = f.flag("whispers", false);
			LevelValue whisperChance = f.has("whisper_chance") ? f.chance("whisper_chance") : LevelValue.constant(0.2f);
			return fx -> fx.act = (event, subject) -> {
				ItemStack gear = event.gear();
				if (gear.getDamageValue() == 0) {
					return false;
				}
				gear.setDamageValue(gear.getDamageValue() - fx.whole(points));
				RandomSource random = event.level().getRandom();
				if (whispers && random.nextFloat() < fx.at(whisperChance) && event.holder() instanceof Player player
						&& WHISPERS.tryWhisper(player.getUUID(), Util.getMillis(), Config.LIVING_WHISPERS_PER_MINUTE.get())) {
					player.sendSystemMessage(Component.literal(Util.getRandom(WHISPER_LINES, random)).withStyle(ChatFormatting.GRAY,
							ChatFormatting.ITALIC));
				}
				return true;
			};
		});
		action("count", null, Target.HOLDER, 0, (f, trigger) -> {
			ownGear(f, trigger, "counts");
			needsPace(f, trigger);
			String counter = f.counter("counter");
			f.counted.add(counter);
			boolean set = f.has("set");
			if (set && f.has("add")) {
				throw new JsonParseException(f.at("set") + " and " + f.at("add") + " cannot go together");
			}
			LevelValue amount = set ? f.level("set") : f.level("add", 1);
			LevelValue max = f.optionalLevel("max", 1_000_000);
			LevelValue expiresAfter = f.notNegative("expires_after", f.optionalLevel("expires_after", 0));
			String tooltip = f.decode("tooltip", Codec.STRING, null);
			return fx -> {
				fx.lore = level -> tooltip == null ? null : Modifier.makeComp(tooltip.replace("{count}",
						Integer.toString(fx.trait.counter(counter, level == null ? 0 : level.getGameTime()))), ChatFormatting.GRAY);
				fx.act = (event, subject) -> {
					long time = event.level().getGameTime();
					int before = Counters.get(event.gear(), fx.trait.tagName(), counter, time);
					int after = Math.clamp((long) (set ? fx.whole(amount) : before + fx.whole(amount)), 0, Math.max(0, fx.whole(max)));
					int lasts = Math.round(fx.at(expiresAfter) * 20);
					// Writing to held gear resets the block its holder is mining, so only when there is something to write.
					if (after == before && (lasts == 0 || after == 0)) {
						return false;
					}
					Counters.set(event.gear(), fx.trait.tagName(), counter, after, lasts == 0 ? 0 : time + lasts);
					return true;
				};
			};
		});
		action("block_experience", On.BLOCK_BREAK, Target.HOLDER, 0, (f, trigger) -> {
			if (trigger.on().contains(On.HOLD)) {
				// It counts on the gear, and writing to held gear every tick resets the block being mined.
				throw new JsonParseException(f.at("on") + " cannot be hold here");
			}
			LevelValue blocks = f.count("blocks", 10, 1);
			LevelValue experience = f.count("experience", 3, 0);
			return fx -> {
				LevelValue points = fx.keptWhole("experience", ModifierConstants.POINTS, experience);
				Stored<Integer> count = fx.stored("count", 0);
				fx.lore = level -> fx.unknown(blocks) ? null : Modifier.makeComp(
						String.format("%.0f%% Learned", (float) count.get() / fx.whole(blocks) * 100), ChatFormatting.GRAY);
				fx.act = (event, subject) -> {
					if (subject instanceof Player player) {
						int every = Math.max(1, fx.whole(blocks));
						// More than one lot at once when the number of blocks went down.
						player.giveExperiencePoints((count.get() + 1) / every * fx.whole(points));
						count.set((count.get() + 1) % every);
					}
					return subject instanceof Player;
				};
			};
		});
		passive("attribute", f -> {
			for (String key : List.of("chance", "interval", "cooldown", "every", "block_type")) {
				if (f.has(key)) {
					throw new JsonParseException(f.at(key) + " does not work here: an attribute lasts as long as its when holds");
				}
			}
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
		passive("unbreaking", f -> {
			LevelValue chance = f.chance("chance");
			return fx -> fx.spared = chance;
		}, Conditions::when);
	}

	/** From -1 to 1, another one each interval. The seed keeps each piece of gear on its own schedule. */
	private static float fluctuation(Level level, long seed, long interval) {
		// The large prime spreads the periods out.
		Random random = new Random(seed ^ (level.getGameTime() / interval * 6364136223846793005L));
		return random.nextFloat() * 2 - 1;
	}}
