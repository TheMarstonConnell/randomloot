package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.Validatable;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.Nullable;

import dev.marston.randomloot.loot.modifiers.effects.BreakBlocks.Shape;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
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

	/** The same for a type that works on some events, given the ones the definition chose. */
	@FunctionalInterface
	private interface ChoosingReader {
		Supplier<? extends TraitEffect> read(JsonFields fields, Set<On> on);
	}

	/** Reads a type's own fields and what it happens on. */
	@FunctionalInterface
	private interface Type {
		EffectDeclaration read(JsonFields fields);
	}

	static final Codec<List<TagOrElementLocation>> IDS_OR_TAGS = ExtraCodecs
			.compactListCodec(ExtraCodecs.TAG_OR_ELEMENT_ID);
	private static final Codec<Holder<MobEffect>> EFFECT = BuiltInRegistries.MOB_EFFECT.holderByNameCodec();
	private static final Codec<Holder<SoundEvent>> SOUND = BuiltInRegistries.SOUND_EVENT.holderByNameCodec();
	private static final Codec<Block> BLOCK = BuiltInRegistries.BLOCK.byNameCodec();
	static final Codec<LootItemCondition> REQUIREMENTS = LootItemCondition.DIRECT_CODEC
			.validate(condition -> Validatable.<LootItemCondition>validatorForContext(Conditions.REQUIREMENT_KEYS)
					.apply(condition));

	private static final Codec<Holder<Attribute>> ATTRIBUTE = BuiltInRegistries.ATTRIBUTE.holderByNameCodec();

	private static final Map<String, Type> TYPES = new TreeMap<>();
	/** The types that can happen on any event, which are the ones a group can hold. */
	private static final Set<String> ACTIONS = new HashSet<>();

	/** The most blocks one {@code break_blocks} may break at once. */
	private static final int MAX_BLOCKS = 4096;
	private static final Set<On> WITH_BLOCK = Set.of(On.BLOCK_BREAK, On.USE_ON_BLOCK);
	private static final Set<On> WITH_DROPS = Set.of(On.BLOCK_BREAK, On.KILL);
	private static final Codec<Item> ITEM = BuiltInRegistries.ITEM.byNameCodec();
	private static final int MAX_WEIGHT = 1_000_000;
	/** The least time between counts while held, in seconds: a write to held gear resets the block being mined. */
	private static final float MIN_COUNT_INTERVAL = 0.5f;

	static {
		// ---- general: any event, with conditions ----
		action("apply_effect", (f, trigger) -> {
			Holder<MobEffect> effect = effect(f);
			LevelValue seconds = f.level("seconds");
			LevelValue amplifier = f.level("amplifier", 0);
			if (!amplifier.isLive()) {
				f.numbers.put("tier", step -> amplifier.at(step) + 1);
			}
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
			if (!points.isLive() && !f.isLive("chance")) {
				LevelValue chance = f.numbers.getOrDefault("chance", LevelValue.constant(1));
				f.numbers.put("rate", step -> 1 + chance.at(step) * points.at(step));
			}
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
		action("count", null, Target.HOLDER, 0, (f, trigger) -> {
			if (trigger.target() != Target.HOLDER) {
				throw new JsonParseException(f.at("target") + " should be holder, whose own gear counts");
			}
			if (trigger.on().contains(On.HOLD)) {
				needsPace(f);
			}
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
			return () -> new CountEffect(trigger, counter, amount, set, max, expiresAfter, tooltip);
		});
		group("run_all", false);
		group("pick_one", true);

		// ---- the hit and the drops themselves ----
		choosing("change_damage", Set.of(On.HIT, On.HURT), (f, on) -> {
			if (!f.has("multiply") && !f.has("add") && !f.has("max")) {
				throw new JsonParseException(f.at("multiply") + ", " + f.at("add") + " or " + f.at("max") + " is missing");
			}
			LevelValue multiply = f.notNegative("multiply", f.optionalLevel("multiply", 1));
			LevelValue add = f.optionalLevel("add", 0);
			LevelValue max = f.notNegative("max", f.optionalLevel("max", Float.MAX_VALUE));
			only(f, "damage_type", on.equals(Set.of(On.HURT)), "hurt");
			TagKey<DamageType> damageType = f.decode("damage_type", TagKey.hashedCodec(Registries.DAMAGE_TYPE), null);
			return () -> new ChangeDamage(on, multiply, add, max, damageType);
		});
		choosing("multiply_drops", WITH_DROPS, (f, on) -> {
			LevelValue times = f.notNegative("times", f.level("times"));
			ItemMatch items = f.has("items") ? items(f, "items") : null;
			ItemMatch except = items(f, "except");
			return () -> new MultiplyDrops(on, times, items, except);
		});
		choosing("replace_drops", WITH_DROPS, (f, on) -> {
			boolean smelted = f.flag("smelted", false);
			if (smelted == f.has("with")) {
				throw new JsonParseException(f.at("with") + " or " + f.at("smelted") + " is needed, and not both");
			}
			Item with = f.decode("with", ITEM, null);
			ItemMatch items = f.has("items") ? items(f, "items") : null;
			ItemMatch except = items(f, "except");
			return () -> new ReplaceDrops(on, with, items, except);
		});
		choosing("add_drops", WITH_DROPS, (f, on) -> {
			if (f.has("item") == f.has("loot_table")) {
				throw new JsonParseException(f.at("item") + " or " + f.at("loot_table") + " is needed, and not both");
			}
			if (f.has("loot_table")) {
				ResourceKey<LootTable> table = f.key("loot_table", Registries.LOOT_TABLE);
				return () -> new AddDrops(on, null, LevelValue.constant(0), table);
			}
			Item item = f.decode("item", ITEM);
			LevelValue count = f.notNegative("count", f.level("count", 1));
			return () -> new AddDrops(on, item, count, null);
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
			// Its tooltip shows the bonus, outside of any event.
			LevelValue share = f.still("share");
			return () -> new MostKilledBonus(share);
		});
		type("owner_bonus", Set.of(On.HIT), f -> {
			LevelValue damage = f.level("damage", 0);
			LevelValue speed = f.still("speed", 0);
			return () -> new OwnerBonus(damage, speed);
		});
		action("slam", On.HIT, null, 0, (f, trigger) -> () -> new Slam(trigger));

		// ---- when a block breaks ----
		action("break_blocks", On.BLOCK_BREAK, Target.HOLDER, 0, (f, trigger) -> {
			if (!WITH_BLOCK.containsAll(trigger.on())) {
				throw new JsonParseException(f.at("type") + ": break_blocks only works for block_break and use_on_block");
			}
			if (trigger.target() != Target.HOLDER) {
				throw new JsonParseException(f.at("target") + " should be holder, who breaks the blocks");
			}
			Shape shape = f.choice("shape", Shape.class);
			LevelValue size = f.notNegative(sizeOf(shape), f.reach(sizeOf(shape), shape == Shape.AREA ? 1 : shape == Shape.TREE ? 32 : 5));
			LevelValue depth = shape == Shape.AREA ? f.notNegative("depth", f.reach("depth", 1)) : LevelValue.constant(1);
			BlockMatch blocks = f.has("blocks") ? blocks(f, "blocks")
					: shape == Shape.TREE ? new BlockMatch(tag("minecraft", "logs")) : null;
			BlockMatch except = blocks(f, "except", List.of());
			int max = f.whole("max", 64, 1);
			if (max > MAX_BLOCKS) {
				throw new JsonParseException(f.at("max") + " should be at most " + MAX_BLOCKS + ", not " + max);
			}
			return () -> new BreakBlocks(trigger, shape, size, depth, blocks, except, max);
		});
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
			LevelValue distance = f.reach("distance");
			return () -> new Teleport(trigger, distance);
		});
		action("throw_fireball", On.USE, null, 20, (f, trigger) -> {
			if (f.isLive("cost")) {
				// Gear keeps the cost it was made with.
				throw new JsonParseException(f.at("cost") + " cannot follow something in the game here");
			}
			int power = f.whole("power", 1, 0);
			return () -> new ThrowFireball(trigger, power);
		});

		// ---- while held or worn ----
		TYPES.put("attribute", f -> {
			for (String key : List.of("chance", "interval", "cooldown", "every")) {
				if (f.has(key)) {
					throw new JsonParseException(f.at(key) + " does not work here: an attribute lasts as long as its when holds");
				}
			}
			Holder<Attribute> attribute = f.decode("attribute", ATTRIBUTE);
			f.words.put("attribute", () -> Component.translatable(attribute.value().getDescriptionId()).getString().toLowerCase());
			LevelValue amount = f.level("amount");
			AttributeModifier.Operation operation = f.decode("operation", AttributeModifier.Operation.CODEC,
					AttributeModifier.Operation.ADD_VALUE);
			String path = f.path();
			return declare(f, Set.of(On.HOLD), () -> new AttributeBoost(attribute, amount, operation, path),
					conditions(f, Set.of(On.HOLD), When.ALWAYS));
		});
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
			LevelValue radius = f.reach("radius");
			return () -> new FreezeWater(trigger, radius);
		});
		action("highlight_blocks", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			BlockMatch blocks = blocks(f, "blocks");
			BlockMatch except = blocks(f, "except", List.of());
			return () -> new HighlightBlocks(trigger, blocks, except);
		});
		action("pull_items", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue radius = f.reach("radius");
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
			LevelValue speed = f.still("speed", 0);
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
		TYPES.put(name, f -> {
			Supplier<? extends TraitEffect> factory = reader.read(f);
			if (!f.live.isEmpty()) {
				throw new JsonParseException(f.at("type") + ": " + name + " is always on, so its numbers cannot follow something in the game");
			}
			return declare(f, Set.of(), factory, Conditions.NONE);
		});
	}

	/** A type that always happens on {@code on}. */
	private static void type(String name, Set<On> on, Reader reader) {
		type(name, on, When.ALWAYS, reader);
	}

	/** @param when what has to hold if the definition does not say */
	private static void type(String name, Set<On> on, When when, Reader reader) {
		TYPES.put(name, f -> declare(f, on, reader.read(f), conditions(f, on, when)));
	}

	/** A type for which the definition has to say which of {@code allowed} it happens on. */
	private static void choosing(String name, Set<On> allowed, ChoosingReader reader) {
		TYPES.put(name, f -> {
			Set<On> on = events(f, null);
			if (!allowed.containsAll(on)) {
				throw new JsonParseException(f.at("on") + " should be "
						+ allowed.stream().map(event -> event.name().toLowerCase(Locale.ROOT)).sorted().toList() + " or one of them");
			}
			return declare(f, on, reader.read(f, on), conditions(f, on, When.ALWAYS));
		});
	}

	/** A type for which the definition has to say what it happens on. */
	private static void action(String name, ActionReader reader) {
		action(name, null, null, 0, reader);
	}

	/** A type that happens on {@code on}, to {@code target}, for {@code cost} durability unless the definition says otherwise. */
	private static void action(String name, @Nullable On on, @Nullable Target target, int cost, ActionReader reader) {
		ACTIONS.add(name);
		TYPES.put(name, f -> {
			Trigger trigger = trigger(f, on, target, cost);
			// First, so that a reader can use the chance.
			Conditions conditions = conditions(f, trigger.on(), When.ALWAYS);
			return declare(f, trigger.on(), reader.read(f, trigger), conditions);
		});
	}

	/** A type that holds actions, and does {@code one} or all of them. */
	private static void group(String name, boolean one) {
		ACTIONS.add(name);
		TYPES.put(name, f -> {
			LevelValue cost = f.notNegative("cost", f.optionalLevel("cost", 0));
			Trigger trigger = new Trigger(events(f, null), Target.HOLDER, LevelValue.constant(0), List.of(), cost);
			Conditions conditions = conditions(f, trigger.on(), When.ALWAYS);
			if (!(f.require("effects") instanceof JsonArray list) || list.isEmpty()) {
				throw new JsonParseException(f.at("effects") + " should be a list with at least one effect");
			}
			List<EffectDeclaration> effects = new ArrayList<>();
			int[] weights = one ? new int[list.size()] : null;
			for (JsonElement json : list) {
				JsonFields effect = f.effect(json, "effects[" + effects.size() + "]");
				effect.group = trigger.on();
				if (one) {
					int weight = effect.whole("weight", 1, 0);
					if (weight > MAX_WEIGHT) {
						throw new JsonParseException(effect.at("weight") + " should be at most " + MAX_WEIGHT + ", not " + weight);
					}
					weights[effects.size()] = weight;
				}
				String type = effect.string("type");
				if (TYPES.containsKey(ModifierRegistry.tagOf(type)) && !ACTIONS.contains(ModifierRegistry.tagOf(type))) {
					throw new JsonParseException(effect.at("type") + ": " + type + " has an event of its own, so it cannot be in a group");
				}
				effects.add(read(effect));
			}
			if (one && Arrays.stream(weights).allMatch(weight -> weight == 0)) {
				throw new JsonParseException(f.at("effects") + " should have at least one weight above 0");
			}
			List<EffectDeclaration> declared = List.copyOf(effects);
			return declare(f, trigger.on(), () -> new EffectGroup(trigger, declared, weights), conditions);
		});
	}

	/** @param on what the effect happens on, which has to have whatever its numbers follow */
	private static EffectDeclaration declare(JsonFields f, Set<On> on, Supplier<? extends TraitEffect> factory,
			Conditions conditions) {
		for (LiveValue.Source source : f.live) {
			if (!source.needs.isEmpty() && !source.needs.containsAll(on)) {
				throw new JsonParseException(f.at("type") + ": " + source.name().toLowerCase(Locale.ROOT) + " only works for "
						+ source.needs.stream().map(event -> event.name().toLowerCase(Locale.ROOT)).sorted().toList());
			}
		}
		return new EffectDeclaration(factory, conditions, Map.copyOf(f.numbers), Map.copyOf(f.words));
	}

	/** What an action happens on: what its group does, or else what it says. */
	private static Set<On> events(JsonFields f, @Nullable On fallback) {
		if (f.group != null) {
			if (f.has("on")) {
				throw new JsonParseException(f.at("on") + " belongs on the group, not on an effect inside it");
			}
			return f.group;
		}
		if (fallback != null && !f.has("on")) {
			return EnumSet.of(fallback);
		}
		List<On> on = f.choices("on", On.class);
		if (on.isEmpty()) {
			throw new JsonParseException(f.at("on") + " should name at least one event");
		}
		return EnumSet.copyOf(on);
	}

	/** What a {@link Shape}'s size is called. */
	private static String sizeOf(Shape shape) {
		return switch (shape) {
		case VEIN, TREE -> "reach";
		case AREA -> "radius";
		case LINE -> "length";
		};
	}

	/** Refuses a count that writes to held gear too often. */
	private static void needsPace(JsonFields f) {
		LevelValue interval = f.still("interval", 0);
		for (int step = 0; step <= f.steps; step++) {
			if (interval.at(step) < MIN_COUNT_INTERVAL) {
				throw new JsonParseException(f.at("interval") + " should be at least " + MIN_COUNT_INTERVAL + " to count on hold");
			}
		}
	}

	private static Trigger trigger(JsonFields f, @Nullable On defaultOn, @Nullable Target defaultTarget, int defaultCost) {
		Set<On> on = events(f, defaultOn);

		// A hit and a kill are about the enemy; everything else is about the holder.
		boolean attack = EnumSet.of(On.HIT, On.KILL).containsAll(on);
		Target target = f.choice("target", Target.class,
				defaultTarget != null ? defaultTarget : attack ? Target.TARGET : Target.HOLDER);
		boolean nearby = target.isNearby();
		if (!nearby && f.has("nearby_type")) {
			throw new JsonParseException(f.at("nearby_type") + " only means something with one of the nearby targets");
		}
		LevelValue radius = nearby ? f.notNegative("radius", f.reach("radius")) : LevelValue.constant(0);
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
		List<Check> when = f.has("when") ? Check.readAll(f, "when", on) : List.of(defaultWhen);
		only(f, "interval", on.contains(On.HOLD), "hold");
		only(f, "every", !on.contains(On.HOLD), "events other than hold, which has interval");
		needsTarget(f, "target_type", on);
		needsBlock(f, "block_type", on);
		return new Conditions(when, chance(f), f.notNegative("interval", f.optionalLevel("interval", 0)), f.notNegative("cooldown", f.optionalLevel("cooldown", 0)),
				f.decode("target_type", IDS_OR_TAGS, List.of()), f.has("block_type") ? blocks(f, "block_type") : null,
				f.serverOnly("requirements", REQUIREMENTS), f.whole("every", 1, 1), f.path());
	}

	/** Refuses {@code key} for an event that has nobody on the other end. */
	static void needsTarget(JsonFields f, String key, Set<On> on) {
		only(f, key, Trigger.WITH_TARGET.containsAll(on), "hit, kill, hurt and shield_block");
	}

	/** Refuses {@code key} for an event that is not about a block. */
	static void needsBlock(JsonFields f, String key, Set<On> on) {
		only(f, key, WITH_BLOCK.containsAll(on), "block_break and use_on_block");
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
	static BlockMatch blocks(JsonFields f, String key) {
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

	/** A field of item ids and tags, which matches nothing when it is left out. */
	private static ItemMatch items(JsonFields f, String key) {
		List<TagOrElementLocation> entries = f.decode(key, IDS_OR_TAGS, List.of());
		try {
			return new ItemMatch(entries);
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
