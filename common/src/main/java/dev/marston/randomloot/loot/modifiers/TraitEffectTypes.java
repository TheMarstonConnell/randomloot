package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.modifiers.effects.*;
import dev.marston.randomloot.loot.modifiers.effects.TraitAction.On;
import dev.marston.randomloot.loot.modifiers.effects.TraitAction.Target;
import dev.marston.randomloot.loot.modifiers.effects.TraitAction.Trigger;
import dev.marston.randomloot.loot.modifiers.effects.TraitAction.When;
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

	/** Reads a type's fields once, and returns what makes an instance for each trait. */
	@FunctionalInterface
	private interface Type {
		Supplier<? extends TraitEffect> read(JsonFields fields);
	}

	/** An {@link Type} that also has everything {@link Trigger} says. */
	@FunctionalInterface
	private interface ActionType {
		Supplier<? extends TraitEffect> read(JsonFields fields, Trigger trigger);
	}

	private static final Codec<List<TagOrElementLocation>> IDS_OR_TAGS = ExtraCodecs
			.compactListCodec(ExtraCodecs.TAG_OR_ELEMENT_ID);
	private static final Codec<Holder<MobEffect>> EFFECT = BuiltInRegistries.MOB_EFFECT.holderByNameCodec();
	private static final Codec<Holder<SoundEvent>> SOUND = BuiltInRegistries.SOUND_EVENT.holderByNameCodec();
	private static final Codec<Block> BLOCK = BuiltInRegistries.BLOCK.byNameCodec();
	private static final Codec<LootItemCondition> REQUIREMENTS = LootItemCondition.DIRECT_CODEC
			.validate(condition -> Validatable.<LootItemCondition>validatorForContext(TraitAction.REQUIREMENT_KEYS)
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
			LevelValue amount = f.optionalLevel("amount");
			return () -> new BonusDamage(trigger, share, amount);
		});
		action("heal", (f, trigger) -> {
			LevelValue share = shareOrAmount(f, trigger);
			LevelValue amount = f.optionalLevel("amount");
			return () -> new Heal(trigger, share, amount);
		});
		action("knockback", (f, trigger) -> {
			LevelValue strength = f.level("strength");
			LevelValue lift = f.level("lift", 0.3f);
			return () -> new Knockback(trigger, strength, lift);
		});
		action("drain_food", (f, trigger) -> {
			LevelValue points = f.level("points", 1);
			return () -> new DrainFood(trigger, points);
		});
		action("damage_item", (f, trigger) -> {
			if (trigger.target() != Target.HOLDER) {
				throw new JsonParseException(f.at("target") + " should be holder, whose own gear pays");
			}
			LevelValue points = f.level("points", 1);
			f.numbers.put("rate", step -> 1 + trigger.chance().at(step) * points.at(step));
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
		type("combo", f -> {
			LevelValue share = f.level("share");
			int seconds = f.whole("seconds", 2, 1);
			return () -> new Combo(share, seconds);
		});
		type("crowd_bonus", f -> {
			LevelValue perMob = f.level("per_mob");
			LevelValue max = f.level("max", 0.5f);
			float radius = f.number("radius", 10);
			return () -> new CrowdBonus(perMob, max, radius);
		});
		type("execute", f -> {
			LevelValue below = f.level("below");
			return () -> new Execute(below);
		});
		type("first_strike", f -> {
			LevelValue share = f.level("share");
			return () -> new FirstStrike(share);
		});
		type("fluctuating_damage", f -> {
			float max = f.number("max", 0.5f);
			float seconds = f.number("seconds", 5);
			return () -> new FluctuatingDamage(max, seconds);
		});
		type("lightning", f -> {
			int seconds = f.whole("seconds", 10, 1);
			return () -> new Lightning(seconds);
		});
		type("low_health_bonus", f -> {
			LevelValue scale = f.level("scale");
			return () -> new LowHealthBonus(scale);
		});
		type("most_killed_bonus", f -> {
			LevelValue share = f.level("share");
			return () -> new MostKilledBonus(share);
		});
		type("owner_bonus", f -> {
			LevelValue damage = f.level("damage", 0);
			LevelValue speed = f.level("speed", 0);
			return () -> new OwnerBonus(damage, speed);
		});
		type("slam", f -> Slam::new);

		// ---- when a block breaks ----
		type("block_experience", f -> {
			int blocks = f.whole("blocks", 10, 1);
			int experience = f.whole("experience", 3, 0);
			return () -> new BlockExperience(blocks, experience);
		});
		type("explode", f -> {
			float power = f.number("power", 4);
			return () -> new Explode(power);
		});
		type("fell_tree", f -> {
			BlockMatch logs = blocks(f, "blocks", tag("minecraft", "logs"));
			int max = f.whole("max", 64, 1);
			return () -> new FellTree(logs, max);
		});
		type("find_loot", f -> {
			LevelValue chance = f.chance("chance");
			BlockMatch blocks = blocks(f, "blocks");
			ResourceKey<LootTable> table = f.key("loot_table", Registries.LOOT_TABLE);
			return () -> new FindLoot(chance, blocks, table);
		});
		type("mine_area", f -> {
			int radius = f.whole("radius", 1, 1);
			return () -> new MineArea(radius);
		});
		type("mine_vein", f -> {
			float reach = f.number("reach", 5);
			return () -> new MineVein(reach);
		});
		type("pull_drops", f -> PullDrops::new);
		type("smelt_drops", f -> SmeltDrops::new);

		// ---- on a right-click ----
		type("light_fire", f -> {
			int cost = f.whole("cost", 2, 0);
			return () -> new LightFire(cost);
		});
		type("place_block", f -> {
			Block block = f.decode("block", BLOCK);
			Block wallBlock = f.decode("wall_block", BLOCK, null);
			int cost = f.whole("cost", 1, 0);
			return () -> new PlaceBlock(block, wallBlock, cost);
		});
		type("teleport", f -> {
			LevelValue distance = f.level("distance");
			int cost = f.whole("cost", 10, 0);
			return () -> new Teleport(distance, cost);
		});
		type("throw_fireball", f -> {
			int power = f.whole("power", 1, 0);
			int cost = f.whole("cost", 20, 0);
			return () -> new ThrowFireball(power, cost);
		});

		// ---- while held or worn ----
		type("bone_meal", f -> {
			LevelValue seconds = f.level("seconds");
			int radius = f.whole("radius", 5, 1);
			BlockMatch blocks = blocks(f, "blocks", tag(RandomLoot.MODID, "naturalist_targets"));
			return () -> new BoneMeal(seconds, radius, blocks);
		});
		type("extend_effects", f -> {
			LevelValue multiplier = f.level("multiplier");
			return () -> new ExtendEffects(multiplier);
		});
		type("freeze_water", f -> {
			LevelValue radius = f.level("radius");
			return () -> new FreezeWater(radius);
		});
		type("highlight_blocks", f -> {
			BlockMatch blocks = blocks(f, "blocks");
			BlockMatch except = blocks(f, "except", List.of());
			return () -> new HighlightBlocks(blocks, except);
		});
		type("pull_items", f -> {
			LevelValue radius = f.level("radius");
			return () -> new PullItems(radius);
		});
		type("self_repair", f -> {
			LevelValue chance = f.chance("chance");
			boolean whispers = f.flag("whispers", false);
			return () -> new SelfRepair(chance, whispers);
		});
		type("well_fed", f -> {
			LevelValue share = f.level("share");
			return () -> new WellFed(share);
		});

		// ---- when the wearer is hurt ----
		type("reduce_damage", f -> {
			LevelValue share = f.level("share");
			LevelValue chance = f.chance("chance", 1);
			TagKey<DamageType> damageType = f.decode("damage_type", TagKey.hashedCodec(Registries.DAMAGE_TYPE), null);
			Holder<SoundEvent> sound = f.decode("sound", SOUND, null);
			return () -> new ReduceDamage(share, chance, damageType, sound);
		});
		type("reflect_damage", f -> {
			LevelValue share = f.level("share");
			return () -> new ReflectDamage(share);
		});

		// ---- always ----
		type("stat_boost", f -> {
			LevelValue share = f.level("share");
			return () -> new StatBoost(share);
		});
		type("unbreaking", f -> {
			LevelValue chance = f.chance("chance");
			return () -> new Unbreaking(chance);
		});
		type("wear_bonus", f -> {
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
		Supplier<? extends TraitEffect> factory = type.read(fields);
		fields.finish();
		return new EffectDeclaration(factory, Map.copyOf(fields.numbers), Map.copyOf(fields.words));
	}

	private static void type(String name, Type type) {
		TYPES.put(name, type);
	}

	private static void action(String name, ActionType type) {
		type(name, fields -> type.read(fields, trigger(fields)));
	}

	private static Trigger trigger(JsonFields f) {
		EnumSet<On> on = EnumSet.noneOf(On.class);
		on.addAll(f.choices("on", On.class));

		// A hit and a kill are about the enemy; everything else is about the holder.
		boolean attack = EnumSet.of(On.HIT, On.KILL).containsAll(on);
		Target target = f.choice("target", Target.class, attack ? Target.TARGET : Target.HOLDER);
		LevelValue radius = target == Target.NEARBY_MONSTERS ? f.level("radius") : LevelValue.constant(0);
		LevelValue chance = f.chance("chance", 1);
		if (f.has("interval") && !on.equals(EnumSet.of(On.HOLD))) {
			throw new JsonParseException(f.at("interval") + " only means something with on: hold");
		}
		LevelValue interval = f.level("interval", 0);
		When when = f.choice("when", When.class, When.ALWAYS);
		List<TagOrElementLocation> targetType = f.decode("target_type", IDS_OR_TAGS, List.of());
		LootItemCondition requirements = f.serverOnly("requirements", REQUIREMENTS);
		try {
			return new Trigger(on, target, radius, chance, interval, when, targetType, requirements);
		} catch (JsonParseException e) {
			throw new JsonParseException(f.at("on") + ": " + e.getMessage());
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
		return f.optionalLevel("share");
	}

	/** For something nobody would do to themselves. */
	private static void requireOther(JsonFields f, Trigger trigger) {
		if (trigger.target() == Target.HOLDER) {
			throw new JsonParseException(f.at("target") + " cannot be the holder here");
		}
	}
}
