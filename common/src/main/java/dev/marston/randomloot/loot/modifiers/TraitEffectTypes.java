package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.modifiers.Conditions.When;
import dev.marston.randomloot.loot.modifiers.TraitAction.Target;
import dev.marston.randomloot.loot.modifiers.TraitAction.Trigger;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.effects.*;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.Validatable;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Trait effect types: every {@code type} a trait definition's effects can have, with the
 * fields each one takes and what a field is when it is left out. TRAITS.md lists the
 * same for pack authors; {@code TraitDefinitionTest} holds the two together.
 */
public final class TraitEffectTypes {

	/** Reads a type's own fields once, and returns what makes an instance for each trait. */
	@FunctionalInterface
	private interface Reader {
		Supplier<? extends TraitEffect> read(JsonFields fields);
	}

	/** A {@link Reader} for an effect that can happen on any event. */
	@FunctionalInterface
	private interface ActionReader {
		Supplier<? extends TraitEffect> read(JsonFields fields, Trigger trigger);
	}

	/** Reads a type's own fields and what it happens on. */
	@FunctionalInterface
	private interface Type {
		EffectDeclaration read(JsonFields fields);
	}

	private static final Codec<List<TagOrElementLocation>> IDS_OR_TAGS = ExtraCodecs
			.compactListCodec(ExtraCodecs.TAG_OR_ELEMENT_ID);
	private static final Codec<Holder<MobEffect>> EFFECT = BuiltInRegistries.MOB_EFFECT.holderByNameCodec();
	private static final Codec<Holder<SoundEvent>> SOUND = BuiltInRegistries.SOUND_EVENT.holderByNameCodec();
	private static final Codec<Block> BLOCK = BuiltInRegistries.BLOCK.byNameCodec();
	private static final Codec<LootItemCondition> REQUIREMENTS = LootItemCondition.DIRECT_CODEC
			.validate(condition -> Validatable.<LootItemCondition>validatorForContext(Conditions.REQUIREMENT_KEYS)
					.apply(condition));

	private static final Map<String, Type> TYPES = new TreeMap<>();

	static {
		// ---- general: any event, with conditions ----
		action("apply_effect", (f, trigger) -> {
			Holder<MobEffect> effect = effect(f);
			LevelValue seconds = f.level("seconds");
			LevelValue amplifier = f.level("amplifier", 0);
			f.numbers.put("tier", step -> amplifier.at(step) + 1);
			boolean ambient = f.flag("ambient", false);
			boolean particles = f.flag("particles", false);
			boolean onlyIfAbsent = f.flag("only_if_absent", false);
			return () -> new ApplyEffect(trigger, effect, seconds, amplifier, ambient, particles, onlyIfAbsent);
		});
		action("remove_effect", (f, trigger) -> {
			Holder<MobEffect> effect = effect(f);
			return () -> new RemoveEffect(trigger, effect);
		});
		action("ignite", (f, trigger) -> {
			LevelValue seconds = f.level("seconds");
			return () -> new Ignite(trigger, seconds);
		});
		action("bonus_damage", (f, trigger) -> {
			requireOther(f, trigger);
			LevelValue share = shareOrAmount(f, trigger);
			LevelValue amount = f.notNegative("amount", f.optionalLevel("amount", 0));
			return () -> new BonusDamage(trigger, share, amount);
		});
		action("heal", (f, trigger) -> {
			LevelValue share = shareOrAmount(f, trigger);
			LevelValue amount = f.notNegative("amount", f.optionalLevel("amount", 0));
			return () -> new Heal(trigger, share, amount);
		});
		action("knockback", (f, trigger) -> {
			LevelValue strength = f.level("strength");
			LevelValue lift = f.level("lift", 0.3f);
			return () -> new Knockback(trigger, strength, lift);
		});
		action("drain_food", (f, trigger) -> {
			LevelValue points = f.notNegative("points", f.level("points", 1));
			return () -> new DrainFood(trigger, points);
		});
		action("damage_item", null, Target.HOLDER, 0, (f, trigger) -> {
			if (trigger.target() != Target.HOLDER) {
				throw new JsonParseException(f.at("target") + " should be holder, whose own gear pays");
			}
			LevelValue points = f.notNegative("points", f.level("points", 1));
			LevelValue chance = f.numbers.getOrDefault("chance", LevelValue.constant(1));
			f.numbers.put("rate", step -> 1 + chance.at(step) * points.at(step));
			return () -> new DamageItem(trigger, points);
		});
		action("particles", (f, trigger) -> {
			ParticleOptions particle = f.decode("particle", ParticleTypes.CODEC);
			return () -> new Particles(trigger, particle);
		});
		action("play_sound", (f, trigger) -> {
			Holder<SoundEvent> sound = f.decode("sound", SOUND);
			LevelValue volume = f.level("volume", 1);
			LevelValue pitch = f.level("pitch", 1);
			return () -> new PlaySound(trigger, sound, volume, pitch);
		});
		action("summon", (f, trigger) -> {
			EntityType<?> entity = f.decode("entity", EntityType.CODEC);
			return () -> new Summon(trigger, entity);
		});
		action("run_function", (f, trigger) -> {
			Identifier function = f.decode("function", Identifier.CODEC);
			return () -> new RunFunction(trigger, function);
		});

		// ---- on a hit ----
		type("combo", Set.of(On.HIT), f -> {
			LevelValue share = f.level("share");
			int seconds = f.whole("seconds", 2, 1);
			return () -> new Combo(share, seconds);
		});
		type("crowd_bonus", Set.of(On.HIT), f -> {
			LevelValue perMob = f.level("per_mob");
			LevelValue max = f.level("max", 0.5f);
			float radius = f.number("radius", 10);
			return () -> new CrowdBonus(perMob, max, radius);
		});
		action("execute", On.HIT, null, 0, (f, trigger) -> {
			requireOther(f, trigger);
			LevelValue below = f.level("below");
			return () -> new Execute(trigger, below);
		});
		type("first_strike", Set.of(On.HIT), f -> {
			LevelValue share = f.level("share");
			return () -> new FirstStrike(share);
		});
		type("fluctuating_damage", Set.of(On.HIT), f -> {
			float max = f.number("max", 0.5f);
			float seconds = f.number("seconds", 5);
			return () -> new FluctuatingDamage(max, seconds);
		});
		action("lightning", On.HIT, null, 0, (f, trigger) -> {
			int seconds = f.whole("seconds", 10, 1);
			return () -> new Lightning(trigger, seconds);
		});
		type("low_health_bonus", Set.of(On.HIT), f -> {
			LevelValue scale = f.level("scale");
			return () -> new LowHealthBonus(scale);
		});
		type("most_killed_bonus", Set.of(On.HIT, On.KILL), f -> {
			LevelValue share = f.level("share");
			return () -> new MostKilledBonus(share);
		});
		type("owner_bonus", Set.of(On.HIT), f -> {
			LevelValue damage = f.level("damage", 0);
			LevelValue speed = f.level("speed", 0);
			return () -> new OwnerBonus(damage, speed);
		});
		action("slam", On.HIT, null, 0, (f, trigger) -> () -> new Slam(trigger));

		// ---- when a block breaks ----
		action("block_experience", On.BLOCK_BREAK, Target.HOLDER, 0, (f, trigger) -> {
			if (trigger.on().contains(On.HOLD)) {
				// It counts on the gear, and writing to held gear every tick resets the block being mined.
				throw new JsonParseException(f.at("on") + " cannot be hold here");
			}
			int blocks = f.whole("blocks", 10, 1);
			int experience = f.whole("experience", 3, 0);
			return () -> new BlockExperience(trigger, blocks, experience);
		});
		action("explode", On.BLOCK_BREAK, null, 0, (f, trigger) -> {
			float power = f.number("power", 4);
			return () -> new Explode(trigger, power);
		});
		type("fell_tree", Set.of(On.BLOCK_BREAK), f -> {
			BlockMatch logs = blocks(f, "blocks", tag("minecraft", "logs"));
			int max = f.whole("max", 64, 1);
			return () -> new FellTree(logs, max);
		});
		action("find_loot", On.BLOCK_BREAK, null, 0, (f, trigger) -> {
			BlockMatch blocks = f.has("blocks") ? blocks(f, "blocks") : null;
			ResourceKey<LootTable> table = f.key("loot_table", Registries.LOOT_TABLE);
			return () -> new FindLoot(trigger, blocks, table);
		});
		type("mine_area", Set.of(On.BLOCK_BREAK), When.CROUCHING, f -> {
			int radius = f.whole("radius", 1, 1);
			return () -> new MineArea(radius);
		});
		type("mine_vein", Set.of(On.BLOCK_BREAK), When.CROUCHING, f -> {
			float reach = f.number("reach", 5);
			return () -> new MineVein(reach);
		});
		type("pull_drops", Set.of(On.BLOCK_BREAK), f -> PullDrops::new);
		type("smelt_drops", Set.of(On.BLOCK_BREAK), f -> SmeltDrops::new);

		// ---- on a right-click ----
		type("light_fire", Set.of(On.USE_ON_BLOCK), When.CROUCHING, f -> {
			int cost = f.whole("cost", 2, 0);
			return () -> new LightFire(cost);
		});
		type("place_block", Set.of(On.USE_ON_BLOCK), When.CROUCHING, f -> {
			Block block = f.decode("block", BLOCK);
			Block wallBlock = f.decode("wall_block", BLOCK, null);
			int cost = f.whole("cost", 1, 0);
			return () -> new PlaceBlock(block, wallBlock, cost);
		});
		action("teleport", On.USE, Target.HOLDER, 10, (f, trigger) -> {
			LevelValue distance = f.level("distance");
			return () -> new Teleport(trigger, distance);
		});
		action("throw_fireball", On.USE, null, 20, (f, trigger) -> {
			int power = f.whole("power", 1, 0);
			return () -> new ThrowFireball(trigger, power);
		});

		// ---- while held or worn ----
		action("bone_meal", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue seconds = f.level("seconds", 10);
			int radius = f.whole("radius", 5, 1);
			BlockMatch blocks = blocks(f, "blocks", tag(RandomLoot.MODID, "naturalist_targets"));
			return () -> new BoneMeal(trigger, seconds, radius, blocks);
		});
		type("extend_effects", Set.of(On.HOLD), f -> {
			LevelValue multiplier = f.level("multiplier");
			return () -> new ExtendEffects(multiplier);
		});
		action("freeze_water", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue radius = f.level("radius");
			return () -> new FreezeWater(trigger, radius);
		});
		action("highlight_blocks", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			BlockMatch blocks = blocks(f, "blocks");
			BlockMatch except = blocks(f, "except", List.of());
			return () -> new HighlightBlocks(trigger, blocks, except);
		});
		action("pull_items", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue radius = f.level("radius");
			return () -> new PullItems(trigger, radius);
		});
		action("self_repair", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue points = f.notNegative("points", f.level("points", 1));
			boolean whispers = f.flag("whispers", false);
			return () -> new SelfRepair(trigger, points, whispers);
		});
		type("well_fed", Set.of(On.HIT, On.HOLD), f -> {
			LevelValue share = f.level("share");
			return () -> new WellFed(share);
		});

		// ---- when the wearer is hurt ----
		type("reduce_damage", Set.of(On.HURT), f -> {
			LevelValue share = f.level("share");
			TagKey<DamageType> damageType = f.decode("damage_type", TagKey.hashedCodec(Registries.DAMAGE_TYPE), null);
			Holder<SoundEvent> sound = f.decode("sound", SOUND, null);
			return () -> new ReduceDamage(share, damageType, sound);
		});
		type("reflect_damage", Set.of(On.HURT), f -> {
			LevelValue share = f.level("share");
			return () -> new ReflectDamage(share);
		});

		// ---- always ----
		constant("stat_boost", f -> {
			LevelValue share = f.level("share");
			return () -> new StatBoost(share);
		});
		constant("unbreaking", f -> {
			LevelValue chance = f.chance("chance");
			return () -> new Unbreaking(chance);
		});
		type("wear_bonus", Set.of(On.HIT), f -> {
			LevelValue damage = f.level("damage", 0);
			LevelValue speed = f.level("speed", 0);
			return () -> new WearBonus(damage, speed);
		});
	}

	private TraitEffectTypes() {
	}

	/** The names of every type, sorted. */
	public static Set<String> names() {
		return Collections.unmodifiableSet(TYPES.keySet());
	}

	/** Reads one entry of a definition's {@code effects}. */
	static EffectDeclaration read(JsonFields fields) {
		String name = fields.string("type");
		// Types are the mod's own, so the namespace may be left off or written out.
		Type type = TYPES.get(ModifierRegistry.tagOf(name));
		if (type == null) {
			throw new JsonParseException(fields.at("type") + ": there is no effect type " + name);
		}
		EffectDeclaration effect = type.read(fields);
		fields.finish();
		return effect;
	}

	/** A type that no event sets off, so that it cannot have conditions. */
	private static void constant(String name, Reader reader) {
		TYPES.put(name, f -> declare(f, reader.read(f), Conditions.NONE));
	}

	/** A type that always happens on {@code on}. */
	private static void type(String name, Set<On> on, Reader reader) {
		type(name, on, When.ALWAYS, reader);
	}

	/** @param when what has to hold if the definition does not say */
	private static void type(String name, Set<On> on, When when, Reader reader) {
		TYPES.put(name, f -> declare(f, reader.read(f), conditions(f, on, when)));
	}

	/** A type for which the definition has to say what it happens on. */
	private static void action(String name, ActionReader reader) {
		action(name, null, null, 0, reader);
	}

	/** A type that happens on {@code on}, to {@code target}, for {@code cost} durability unless the definition says otherwise. */
	private static void action(String name, @Nullable On on, @Nullable Target target, int cost, ActionReader reader) {
		TYPES.put(name, f -> {
			Trigger trigger = trigger(f, on, target, cost);
			// First, so that a reader can use the chance.
			Conditions conditions = conditions(f, trigger.on(), When.ALWAYS);
			return declare(f, reader.read(f, trigger), conditions);
		});
	}

	private static EffectDeclaration declare(JsonFields f, Supplier<? extends TraitEffect> factory, Conditions conditions) {
		return new EffectDeclaration(factory, conditions, Map.copyOf(f.numbers), Map.copyOf(f.words));
	}

	private static Trigger trigger(JsonFields f, @Nullable On defaultOn, @Nullable Target defaultTarget, int defaultCost) {
		EnumSet<On> on = EnumSet.noneOf(On.class);
		if (defaultOn != null && !f.has("on")) {
			on.add(defaultOn);
		} else {
			on.addAll(f.choices("on", On.class));
		}

		// A hit and a kill are about the enemy; everything else is about the holder.
		boolean attack = EnumSet.of(On.HIT, On.KILL).containsAll(on);
		Target target = f.choice("target", Target.class,
				defaultTarget != null ? defaultTarget : attack ? Target.TARGET : Target.HOLDER);
		boolean nearby = target.isNearby();
		if (!nearby && f.has("nearby_type")) {
			throw new JsonParseException(f.at("nearby_type") + " only means something with one of the nearby targets");
		}
		LevelValue radius = nearby ? f.notNegative("radius", f.level("radius")) : LevelValue.constant(0);
		List<TagOrElementLocation> nearbyType = nearby ? f.decode("nearby_type", IDS_OR_TAGS, List.of()) : List.of();
		LevelValue cost = f.notNegative("cost",
				defaultCost == 0 ? f.optionalLevel("cost", 0) : f.level("cost", defaultCost));
		try {
			return new Trigger(on, target, radius, nearbyType, cost);
		} catch (JsonParseException e) {
			throw new JsonParseException(f.at("on") + ": " + e.getMessage());
		}
	}

	/** The fields every type shares, for one that happens on {@code on}. */
	private static Conditions conditions(JsonFields f, Set<On> on, When defaultWhen) {
		EnumSet<When> when = EnumSet.noneOf(When.class);
		if (f.has("when")) {
			when.addAll(f.choices("when", When.class));
		} else {
			when.add(defaultWhen);
		}
		only(f, "interval", on.contains(On.HOLD), "hold");
		only(f, "target_type", Trigger.WITH_TARGET.containsAll(on), "hit, kill and hurt");
		only(f, "block_type", Set.of(On.BLOCK_BREAK, On.USE_ON_BLOCK).containsAll(on), "block_break and use_on_block");
		return new Conditions(when, chance(f), f.notNegative("interval", f.optionalLevel("interval", 0)), f.notNegative("cooldown", f.optionalLevel("cooldown", 0)),
				f.decode("target_type", IDS_OR_TAGS, List.of()), f.has("block_type") ? blocks(f, "block_type") : null,
				f.serverOnly("requirements", REQUIREMENTS));
	}

	private static LevelValue chance(JsonFields f) {
		return f.has("chance") ? f.chance("chance") : f.optionalLevel("chance", 1);
	}

	private static void only(JsonFields f, String key, boolean allowed, String events) {
		if (f.has(key) && !allowed) {
			throw new JsonParseException(f.at(key) + " only works for " + events);
		}
	}

	/** The {@code effect} field, which a description can name as {@code {effect}}. */
	private static Holder<MobEffect> effect(JsonFields f) {
		Holder<MobEffect> effect = f.decode("effect", EFFECT);
		f.words.put("effect", () -> effect.value().getDisplayName().getString().toLowerCase());
		return effect;
	}

	/** A required field of block ids and tags. */
	private static BlockMatch blocks(JsonFields f, String key) {
		f.require(key);
		return blocks(f, key, List.of());
	}

	private static BlockMatch blocks(JsonFields f, String key, List<TagOrElementLocation> fallback) {
		List<TagOrElementLocation> entries = f.decode(key, IDS_OR_TAGS, fallback);
		try {
			return new BlockMatch(entries);
		} catch (JsonParseException e) {
			throw new JsonParseException(f.at(key) + ": " + e.getMessage());
		}
	}

	private static List<TagOrElementLocation> tag(String namespace, String path) {
		return List.of(new TagOrElementLocation(Identifier.fromNamespaceAndPath(namespace, path), true));
	}

	/** The {@code share} of the weapon's damage, for a type that takes one, an {@code amount} or both. */
	private static LevelValue shareOrAmount(JsonFields f, Trigger trigger) {
		if (!f.has("share") && !f.has("amount")) {
			throw new JsonParseException(f.at("share") + " or " + f.at("amount") + " is missing");
		}
		if (f.has("share") && !Set.of(On.HIT, On.KILL).containsAll(trigger.on())) {
			throw new JsonParseException(f.at("share") + " is of the damage a weapon deals, so it needs on: hit or kill");
		}
		return f.notNegative("share", f.optionalLevel("share", 0));
	}

	/** For something nobody would do to themselves. */
	private static void requireOther(JsonFields f, Trigger trigger) {
		if (trigger.target() == Target.HOLDER) {
			throw new JsonParseException(f.at("target") + " cannot be the holder here");
		}
	}
}
