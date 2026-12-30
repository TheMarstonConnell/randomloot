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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.effect.MobEffectCategory;
import java.util.stream.IntStream;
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

	private static final Set<On> WITH_ITEM = Set.of(On.EAT, On.PICKUP, On.FISH, On.TRADE);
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
			LevelValue share = shareOrAmount(f);
			LevelValue amount = f.notNegative("amount", f.optionalLevel("amount", 0));
			return () -> new BonusDamage(trigger, share, amount);
		});
		action("heal", (f, trigger) -> {
			LevelValue share = shareOrAmount(f);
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
		action("damage_item", (On) null, Target.HOLDER, 0, (f, trigger) -> {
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
		action("count", (On) null, Target.HOLDER, 0, (f, trigger) -> {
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
		bonus("combo", (f, trigger) -> {
			if (trigger.on().contains(On.HOLD)) {
				needsPace(f);
			}
			LevelValue share = f.level("share");
			LevelValue seconds = f.count("seconds", 2, 1);
			return () -> new Combo(trigger, share, seconds);
		});
		bonus("crowd_bonus", (f, trigger) -> {
			LevelValue perMob = f.level("per_mob");
			LevelValue max = f.level("max", 0.5f);
			LevelValue radius = f.notNegative("radius", f.reach("radius", 10));
			return () -> new CrowdBonus(trigger, perMob, max, radius);
		});
		action("execute", On.HIT, null, 0, (f, trigger) -> {
			requireOther(f, trigger);
			LevelValue below = f.level("below");
			return () -> new Execute(trigger, below);
		});
		bonus("first_strike", (f, trigger) -> {
			LevelValue share = f.level("share");
			return () -> new FirstStrike(trigger, share);
		});
		bonus("fluctuating_damage", (f, trigger) -> {
			LevelValue max = f.level("max", 0.5f);
			LevelValue seconds = f.level("seconds", 5);
			return () -> new FluctuatingDamage(trigger, max, seconds);
		});
		action("lightning", On.HIT, null, 0, (f, trigger) -> {
			LevelValue seconds = f.count("seconds", 10, 1);
			return () -> new Lightning(trigger, seconds);
		});
		bonus("low_health_bonus", (f, trigger) -> {
			LevelValue scale = f.level("scale");
			return () -> new LowHealthBonus(trigger, scale);
		});
		action("most_killed_bonus", Set.of(On.HIT, On.KILL), Target.TARGET, 0, (f, trigger) -> {
			if (!trigger.on().contains(On.KILL)) {
				throw new JsonParseException(f.at("on") + " should include kill, which is what it counts");
			}
			if (trigger.target() != Target.TARGET) {
				throw new JsonParseException(f.at("target") + " should be target here");
			}
			LevelValue share = f.level("share");
			return () -> new MostKilledBonus(trigger, share);
		});
		bonus("owner_bonus", (f, trigger) -> {
			LevelValue damage = f.level("damage", 0);
			LevelValue speed = speed(f);
			return () -> new OwnerBonus(trigger, damage, speed);
		});
		action("slam", On.HIT, null, 0, (f, trigger) -> () -> new Slam(trigger));

		// ---- when a block breaks ----
		action("break_blocks", On.BLOCK_BREAK, Target.HOLDER, 0, (f, trigger) -> {
			Shape shape = f.choice("shape", Shape.class);
			LevelValue size = f.notNegative(sizeOf(shape), f.reach(sizeOf(shape), shape == Shape.AREA ? 1 : shape == Shape.TREE ? 32 : 5));
			LevelValue depth = shape == Shape.AREA ? f.notNegative("depth", f.reach("depth", 1)) : LevelValue.constant(1);
			BlockMatch blocks = f.has("blocks") ? blocks(f, "blocks")
					: shape == Shape.TREE ? new BlockMatch(tag("minecraft", "logs")) : null;
			BlockMatch except = blocks(f, "except", List.of());
			LevelValue max = atMost(f, "max", f.count("max", 64, 1), BreakBlocks.MAX_BLOCKS);
			return () -> new BreakBlocks(trigger, shape, size, depth, blocks, except, max);
		});
		action("block_experience", On.BLOCK_BREAK, Target.HOLDER, 0, (f, trigger) -> {
			if (trigger.on().contains(On.HOLD)) {
				// It counts on the gear, and writing to held gear every tick resets the block being mined.
				throw new JsonParseException(f.at("on") + " cannot be hold here");
			}
			LevelValue blocks = f.count("blocks", 10, 1);
			LevelValue experience = f.count("experience", 3, 0);
			return () -> new BlockExperience(trigger, blocks, experience);
		});
		action("explode", On.BLOCK_BREAK, null, 0, (f, trigger) -> {
			LevelValue power = f.notNegative("power", f.level("power", 4));
			return () -> new Explode(trigger, power);
		});
		action("fell_tree", On.BLOCK_BREAK, null, 0, (f, trigger) -> {
			BlockMatch logs = blocks(f, "blocks", tag("minecraft", "logs"));
			LevelValue max = atMost(f, "max", f.count("max", 64, 1), BreakBlocks.MAX_BLOCKS);
			return () -> new FellTree(trigger, logs, max);
		});
		action("find_loot", On.BLOCK_BREAK, null, 0, (f, trigger) -> {
			BlockMatch blocks = f.has("blocks") ? blocks(f, "blocks") : null;
			ResourceKey<LootTable> table = f.key("loot_table", Registries.LOOT_TABLE);
			return () -> new FindLoot(trigger, blocks, table);
		});
		crouching("mine_area", On.BLOCK_BREAK, 0, (f, trigger) -> {
			LevelValue radius = JsonFields.capped(f.count("radius", 1, 1));
			BlockMatch blocks = f.has("blocks") ? blocks(f, "blocks") : null;
			return () -> new MineArea(trigger, radius, blocks);
		});
		crouching("mine_vein", On.BLOCK_BREAK, 0, (f, trigger) -> {
			LevelValue reach = f.notNegative("reach", f.reach("reach", 5));
			return () -> new MineVein(trigger, reach);
		});
		action("pull_drops", On.BLOCK_BREAK, null, 0, (f, trigger) -> {
			ItemMatch items = f.has("items") ? items(f, "items") : null;
			return () -> new PullDrops(trigger, items);
		});
		action("smelt_drops", On.BLOCK_BREAK, null, 0, (f, trigger) -> {
			ItemMatch items = f.has("items") ? items(f, "items") : null;
			return () -> new SmeltDrops(trigger, items);
		});

		// ---- on a right-click ----
		crouching("light_fire", On.USE_ON_BLOCK, 2, (f, trigger) -> {
			Block fire = f.decode("block", BLOCK, null);
			return () -> new LightFire(trigger, fire);
		});
		crouching("place_block", On.USE_ON_BLOCK, 1, (f, trigger) -> {
			Block block = f.decode("block", BLOCK);
			Block wallBlock = f.decode("wall_block", BLOCK, null);
			return () -> new PlaceBlock(trigger, block, wallBlock);
		});
		action("change_blocks", (f, trigger) -> {
			BlockMatch blocks = f.has("blocks") ? blocks(f, "blocks") : null;
			BlockMatch except = blocks(f, "except", List.of());
			Block into = f.decode("into", BLOCK);
			LevelValue radius = f.notNegative("radius", f.reach("radius", 0));
			LevelValue max = atMost(f, "max", f.count("max", 64, 1), BreakBlocks.MAX_BLOCKS);
			return () -> new ChangeBlocks(trigger, blocks, except, into, radius, max);
		});
		action("teleport", On.USE, Target.HOLDER, 10, (f, trigger) -> {
			LevelValue distance = f.reach("distance");
			return () -> new Teleport(trigger, distance);
		});
		action("throw_fireball", On.USE, null, 20, (f, trigger) -> {
			LevelValue power = f.count("power", 1, 0);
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
			LevelValue radius = JsonFields.capped(f.count("radius", 5, 1));
			BlockMatch blocks = blocks(f, "blocks", tag(RandomLoot.MODID, "naturalist_targets"));
			return () -> new BoneMeal(trigger, seconds, radius, blocks);
		});
		action("extend_effects", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue multiplier = f.level("multiplier");
			LevelValue max = f.notNegative("max", f.level("max", 600));
			MobEffectCategory kind = f.choice("kind", MobEffectCategory.class, MobEffectCategory.BENEFICIAL);
			return () -> new ExtendEffects(trigger, multiplier, max, kind);
		});
		action("freeze_water", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue radius = f.reach("radius");
			BlockMatch blocks = f.has("blocks") ? blocks(f, "blocks") : null;
			Block into = f.decode("into", BLOCK, Blocks.FROSTED_ICE);
			return () -> new FreezeWater(trigger, radius, blocks, into);
		});
		action("highlight_blocks", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			BlockMatch blocks = blocks(f, "blocks");
			BlockMatch except = blocks(f, "except", List.of());
			LevelValue radius = f.notNegative("radius", f.reach("radius", 10));
			LevelValue seconds = f.notNegative("seconds", f.level("seconds", 5));
			return () -> new HighlightBlocks(trigger, blocks, except, radius, seconds);
		});
		action("pull_items", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue radius = f.reach("radius");
			LevelValue speed = f.level("speed", 0.15f);
			return () -> new PullItems(trigger, radius, speed);
		});
		action("self_repair", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue points = f.notNegative("points", f.level("points", 1));
			boolean whispers = f.flag("whispers", false);
			LevelValue whisperChance = f.has("whisper_chance") ? f.chance("whisper_chance") : LevelValue.constant(0.2f);
			return () -> new SelfRepair(trigger, points, whispers, whisperChance);
		});
		// Left out, its target is the enemy of a hit and the holder of the rest.
		action("well_fed", Set.of(On.HIT, On.HOLD), null, 0, (f, trigger) -> {
			LevelValue share = f.level("share");
			LevelValue hunger = f.level("hunger", 10);
			boolean slowWhenHungry = f.flag("slow_when_hungry", true);
			Trigger to = f.has("target") ? trigger
					: new Trigger(trigger.on(), null, trigger.radius(), trigger.nearbyType(), trigger.cost());
			return () -> new WellFed(to, share, hunger, slowWhenHungry);
		});

		// ---- when the wearer is hurt ----
		choosing("reduce_damage", Set.of(On.HIT, On.HURT), On.HURT, (f, on) -> {
			LevelValue share = f.level("share");
			only(f, "damage_type", on.equals(Set.of(On.HURT)), "hurt");
			TagKey<DamageType> damageType = f.decode("damage_type", TagKey.hashedCodec(Registries.DAMAGE_TYPE), null);
			Holder<SoundEvent> sound = f.decode("sound", SOUND, null);
			return () -> new ReduceDamage(on, share, damageType, sound);
		});
		action("reflect_damage", On.HURT, Target.TARGET, 0, (f, trigger) -> {
			requireOther(f, trigger);
			LevelValue share = f.level("share");
			return () -> new ReflectDamage(trigger, share);
		});

		// ---- always ----
		constant("stat_boost", f -> {
			LevelValue share = f.level("share");
			if (share.isLive() && f.onArmor) {
				throw new JsonParseException(f.at("share") + " can only follow something in the game on tools; use attribute for armor");
			}
			return () -> new StatBoost(share);
		});
		TYPES.put("unbreaking", f -> {
			LevelValue chance = f.chance("chance");
			List<Check> when = f.has("when") ? Check.readAll(f, "when", Set.of(On.HOLD)) : List.of(When.ALWAYS);
			return declare(f, Set.of(On.HOLD), () -> new Unbreaking(chance), Conditions.when(when, f.path()));
		});
		bonus("wear_bonus", (f, trigger) -> {
			LevelValue damage = f.level("damage", 0);
			LevelValue speed = speed(f);
			return () -> new WearBonus(trigger, damage, speed);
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
			return declare(f, Set.of(On.HOLD), factory, Conditions.NONE);
		});
	}

	/** An action on a hit that hurts somebody else more. */
	private static void bonus(String name, ActionReader reader) {
		action(name, On.HIT, null, 0, (f, trigger) -> {
			requireOther(f, trigger);
			return reader.read(f, trigger);
		});
	}

	/** An action that takes crouching if it is on its usual event and the definition does not say {@code when}. */
	private static void crouching(String name, On on, int cost, ActionReader reader) {
		action(name, Set.of(on), null, cost, When.CROUCHING, reader);
	}

	/** A type for which the definition has to say which of {@code allowed} it happens on. */
	private static void choosing(String name, Set<On> allowed, ChoosingReader reader) {
		choosing(name, allowed, null, reader);
	}

	private static void choosing(String name, Set<On> allowed, @Nullable On usual, ChoosingReader reader) {
		TYPES.put(name, f -> {
			Set<On> on = events(f, usual == null ? null : Set.of(usual));
			if (!allowed.containsAll(on)) {
				throw new JsonParseException(f.at("on") + " should be "
						+ namesOf(allowed) + " or one of them");
			}
			return declare(f, on, reader.read(f, on), conditions(f, on, When.ALWAYS));
		});
	}

	/** A type for which the definition has to say what it happens on. */
	private static void action(String name, ActionReader reader) {
		action(name, (On) null, null, 0, reader);
	}

	/** A type that happens on {@code on}, to {@code target}, for {@code cost} durability unless the definition says otherwise. */
	private static void action(String name, @Nullable On on, @Nullable Target target, int cost, ActionReader reader) {
		action(name, on == null ? null : Set.of(on), target, cost, reader);
	}

	private static void action(String name, @Nullable Set<On> on, @Nullable Target target, int cost, ActionReader reader) {
		action(name, on, target, cost, When.ALWAYS, reader);
	}

	/** @param when what has to hold on the usual event if the definition does not say */
	private static void action(String name, @Nullable Set<On> on, @Nullable Target target, int cost, When when,
			ActionReader reader) {
		ACTIONS.add(name);
		TYPES.put(name, f -> {
			Trigger trigger = trigger(f, on, target, cost);
			// First, so that a reader can use the chance.
			Conditions conditions = conditions(f, trigger.on(), trigger.on().equals(on) ? when : When.ALWAYS);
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
			LevelValue[] weights = one ? new LevelValue[list.size()] : null;
			for (JsonElement json : list) {
				JsonFields effect = f.effect(json, "effects[" + effects.size() + "]");
				effect.group = trigger.on();
				if (one) {
					weights[effects.size()] = atMost(effect, "weight", effect.count("weight", 1, 0), MAX_WEIGHT);
				}
				String type = effect.string("type");
				if (TYPES.containsKey(ModifierRegistry.tagOf(type)) && !ACTIONS.contains(ModifierRegistry.tagOf(type))) {
					throw new JsonParseException(effect.at("type") + ": " + type + " cannot be in a group");
				}
				effects.add(read(effect));
			}
			if (one && Arrays.stream(weights).allMatch(weight -> !weight.isLive()
					&& IntStream.rangeClosed(0, f.steps).allMatch(step -> Math.round(weight.at(step)) == 0))) {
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
						+ namesOf(source.needs));
			}
		}
		return new EffectDeclaration(factory, conditions, Map.copyOf(f.numbers), Map.copyOf(f.words));
	}

	static String namesOf(Set<On> events) {
		return String.join(", ", events.stream().map(event -> event.name().toLowerCase(Locale.ROOT)).sorted().toList());
	}

	/** Refuses {@code value}, read from {@code key}, if it is above {@code max} at any level. One that follows the game stops there. */
	private static LevelValue atMost(JsonFields f, String key, LevelValue value, int max) {
		for (int step = 0; !value.isLive() && step <= f.steps; step++) {
			if (value.at(step) > max) {
				throw new JsonParseException(f.at(key) + " should be at most " + max + ", not " + value.at(step));
			}
		}
		return value.isLive() ? value.within(0, max) : value;
	}

	/** The {@code speed} of a bonus, which holds all the time and so has no place in a group. */
	private static LevelValue speed(JsonFields f) {
		if (f.group != null && f.has("speed")) {
			throw new JsonParseException(f.at("speed") + " does not work in a group");
		}
		return f.level("speed", 0);
	}

	/** What an action happens on: what its group does, or else what it says. */
	private static Set<On> events(JsonFields f, @Nullable Set<On> fallback) {
		if (f.group != null) {
			if (f.has("on")) {
				throw new JsonParseException(f.at("on") + " belongs on the group, not on an effect inside it");
			}
			return f.group;
		}
		if (fallback != null && !f.has("on")) {
			return fallback;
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

	/** Refuses an effect that writes to held gear too often. */
	private static void needsPace(JsonFields f) {
		LevelValue interval = f.still("interval", 0);
		for (int step = 0; step <= f.steps; step++) {
			if (interval.at(step) < MIN_COUNT_INTERVAL) {
				throw new JsonParseException(f.at("interval") + " should be at least " + MIN_COUNT_INTERVAL + " on hold");
			}
		}
	}

	private static Trigger trigger(JsonFields f, @Nullable Set<On> defaultOn, @Nullable Target defaultTarget, int defaultCost) {
		Set<On> on = events(f, defaultOn);

		// An attack is about the enemy; everything else is about the holder.
		boolean attack = Set.of(On.HIT, On.KILL, On.CRITICAL_HIT).containsAll(on);
		Target target = f.choice("target", Target.class,
				defaultTarget != null ? defaultTarget : attack ? Target.TARGET : Target.HOLDER);
		boolean nearby = target.isNearby();
		if (!nearby && f.has("nearby_type")) {
			throw new JsonParseException(f.at("nearby_type") + " only means something with one of the nearby targets");
		}
		if (!nearby && f.has("target_radius")) {
			throw new JsonParseException(f.at("target_radius") + " only means something with one of the nearby targets");
		}
		// Its own name is for effects that have another radius.
		String reach = f.has("target_radius") ? "target_radius" : "radius";
		LevelValue radius = nearby ? f.notNegative(reach, f.reach(reach)) : LevelValue.constant(0);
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
		only(f, "health_below", on.contains(On.LOW_HEALTH), "low_health");
		only(f, "custom_event", on.contains(On.CUSTOM), "custom");
		// Inside a group, the group has asked already.
		LevelValue healthBelow = f.has("health_below") ? f.chance("health_below")
				: on.contains(On.LOW_HEALTH) && f.group == null ? LevelValue.constant(0.3f) : null;
		Identifier customEvent = on.contains(On.CUSTOM) && (f.group == null || f.has("custom_event"))
				? f.decode("custom_event", Identifier.CODEC) : null;
		return new Conditions(when, chance(f), f.notNegative("interval", f.optionalLevel("interval", 0)), f.notNegative("cooldown", f.optionalLevel("cooldown", 0)),
				f.decode("target_type", IDS_OR_TAGS, List.of()), f.has("block_type") ? blocks(f, "block_type") : null,
				f.serverOnly("requirements", REQUIREMENTS), every(f), healthBelow, customEvent, f.path());
	}

	/** Refuses {@code key} for an event that has nobody on the other end. */
	static void needsTarget(JsonFields f, String key, Set<On> on) {
		only(f, key, Trigger.WITH_TARGET.containsAll(on), namesOf(Trigger.WITH_TARGET));
	}

	/** Refuses {@code key} for an event that is not about an item. */
	static void needsItem(JsonFields f, String key, Set<On> on) {
		only(f, key, WITH_ITEM.containsAll(on), namesOf(WITH_ITEM));
	}

	private static LevelValue every(JsonFields f) {
		return f.has("every") ? f.count("every", 1, 1) : f.optionalLevel("every", 1);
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
	static ItemMatch items(JsonFields f, String key) {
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
	private static LevelValue shareOrAmount(JsonFields f) {
		if (!f.has("share") && !f.has("amount")) {
			throw new JsonParseException(f.at("share") + " or " + f.at("amount") + " is missing");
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
