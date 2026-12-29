package dev.marston.randomloot.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.marston.randomloot.loot.modifiers.TraitAction.Target;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Makes up trait definitions: one to four random effects, each with random fields, events,
 * targets and conditions. Every one of them is valid, so whatever goes wrong with one is a
 * bug. The same random source makes the same definitions.
 *
 * <p>Numbers are kept small, since the {@code trait_fuzz} gametest runs them for real.
 */
public final class TraitFuzz {

	/** What the generator knows about an effect type. */
	private record Type(Set<On> events, Kind kind, Set<String> keeps, Consumer<Effect> fields) {
	}

	private enum Kind {
		/** Takes {@code on}, {@code target} and {@code cost}. */
		ACTION,
		/** An action that cannot happen to the holder. */
		ACTION_ON_OTHERS,
		/** An action that only happens to the holder. */
		ACTION_ON_HOLDER,
		/** Its events are fixed, and it takes conditions. */
		FIXED,
		/** No event sets it off. */
		CONSTANT
	}

	private static final Set<On> ANY = EnumSet.allOf(On.class);
	private static final Set<On> WITH_TARGET = EnumSet.of(On.HIT, On.KILL, On.HURT);
	private static final Set<On> WITH_BLOCK = EnumSet.of(On.BLOCK_BREAK, On.USE_ON_BLOCK);
	private static final List<String> BLOCKS = List.of("minecraft:stone", "minecraft:coal_ore", "minecraft:oak_log",
			"#minecraft:logs", "#minecraft:mineable/pickaxe");
	private static final List<String> ENTITIES = List.of("minecraft:zombie", "minecraft:cow", "minecraft:player",
			"#minecraft:skeletons");
	private static final List<String> SOUNDS = List.of("minecraft:block.anvil.land", "minecraft:entity.cow.ambient");
	private static final List<String> STATES = List.of("always", "crouching", "standing", "sprinting", "airborne",
			"on_fire", "in_water", "underwater", "in_rain", "day", "night");
	private static final List<String> REQUIREMENTS = List.of(
			"{ \"type\": \"minecraft:random_chance\", \"chance\": 0.5 }",
			"{ \"type\": \"minecraft:entity_properties\", \"entity\": \"target_entity\","
					+ " \"predicate\": { \"minecraft:entity_type\": \"minecraft:zombie\" } }",
			"{ \"type\": \"minecraft:entity_properties\", \"entity\": \"this\", \"predicate\": {} }");

	private static final Map<String, Type> TYPES = new TreeMap<>();

	static {
		action("apply_effect", e -> e.pick("effect", "minecraft:slowness", "minecraft:speed", "minecraft:instant_damage",
				"minecraft:absorption").level("seconds", 0, 5).maybe(() -> e.level("amplifier", 0, 3))
				.flag("ambient").flag("particles").flag("only_if_absent"));
		action("remove_effect", e -> e.pick("effect", "minecraft:slowness", "minecraft:speed"));
		action("ignite", e -> e.level("seconds", 0, 3));
		TYPES.put("bonus_damage", new Type(ANY, Kind.ACTION_ON_OTHERS, Set.of(), Effect::shareOrAmount));
		action("heal", Effect::shareOrAmount);
		action("knockback", e -> e.level("strength", -1, 2).maybe(() -> e.level("lift", 0, 1)));
		action("drain_food", e -> e.maybe(() -> e.level("points", 0, 4)));
		TYPES.put("damage_item", new Type(ANY, Kind.ACTION_ON_HOLDER, Set.of(),
				e -> e.maybe(() -> e.level("points", 0, 5))));
		action("particles", e -> e.json("particle", "{ \"type\": \"minecraft:crit\" }"));
		action("play_sound", e -> e.pick("sound", SOUNDS).maybe(() -> e.level("volume", 0, 1))
				.maybe(() -> e.level("pitch", 0, 2)));
		action("summon", e -> e.pick("entity", "minecraft:cow", "minecraft:zombie", "minecraft:lightning_bolt",
				"minecraft:experience_orb"));
		action("run_function", e -> e.pick("function", "fuzz:missing"));
		TYPES.put("execute", new Type(ANY, Kind.ACTION_ON_OTHERS, Set.of(), e -> e.level("below", 0, 1)));
		action("lightning", Set.of("charged", "points"), e -> e.maybe(() -> e.whole("seconds", 1, 3)));
		action("slam", e -> { });
		TYPES.put("block_experience", new Type(EnumSet.complementOf(EnumSet.of(On.HOLD)), Kind.ACTION,
				Set.of("count", "points"),
				e -> e.maybe(() -> e.whole("blocks", 1, 4)).maybe(() -> e.whole("experience", 0, 5))));
		action("explode", Set.of("power"), e -> e.number("power", 0, 1.5f));
		action("find_loot", Set.of("totalFinds"), e -> e.pick("loot_table", "minecraft:blocks/stone",
				"minecraft:entities/cow", "fuzz:missing").maybe(() -> e.blocks("blocks")));
		action("teleport", e -> e.level("distance", 0, 4));
		action("throw_fireball", Set.of("DAMAGE"), e -> e.maybe(() -> e.whole("power", 0, 1)));
		action("bone_meal", e -> e.maybe(() -> e.level("seconds", 0, 0.2f)).whole("radius", 1, 3)
				.maybe(() -> e.blocks("blocks")));
		action("freeze_water", e -> e.level("radius", 0, 3));
		action("highlight_blocks", e -> e.blocks("blocks").maybe(() -> e.blocks("except")));
		action("pull_items", e -> e.level("radius", 0, 4));
		action("self_repair", e -> e.maybe(() -> e.level("points", 0, 20)).flag("whispers"));

		fixed("combo", Set.of(On.HIT), Set.of("charged", "points"),
				e -> e.level("share", 0, 2).maybe(() -> e.whole("seconds", 1, 3)));
		fixed("crowd_bonus", Set.of(On.HIT), Set.of(), e -> e.level("per_mob", 0, 1).maybe(() -> e.level("max", 0, 2))
				.maybe(() -> e.number("radius", 0, 5)));
		fixed("first_strike", Set.of(On.HIT), Set.of(), e -> e.level("share", 0, 2));
		fixed("fluctuating_damage", Set.of(On.HIT), Set.of("chaoticSeed"),
				e -> e.maybe(() -> e.number("max", 0, 1)).maybe(() -> e.number("seconds", 0, 1)));
		fixed("low_health_bonus", Set.of(On.HIT), Set.of(), e -> e.level("scale", 0, 2));
		fixed("most_killed_bonus", Set.of(On.HIT, On.KILL), Set.of("killCounts"), e -> e.level("share", 0, 2));
		fixed("owner_bonus", Set.of(On.HIT), Set.of(), Effect::damageAndSpeed);
		fixed("wear_bonus", Set.of(On.HIT), Set.of(), Effect::damageAndSpeed);
		fixed("fell_tree", Set.of(On.BLOCK_BREAK), Set.of(),
				e -> e.maybe(() -> e.blocks("blocks")).whole("max", 1, 16));
		fixed("mine_area", Set.of(On.BLOCK_BREAK), Set.of(), e -> e.maybe(() -> e.whole("radius", 1, 2)));
		fixed("mine_vein", Set.of(On.BLOCK_BREAK), Set.of("power"), e -> e.maybe(() -> e.number("reach", 0, 4)));
		fixed("pull_drops", Set.of(On.BLOCK_BREAK), Set.of(), e -> { });
		fixed("smelt_drops", Set.of(On.BLOCK_BREAK), Set.of(), e -> { });
		fixed("light_fire", Set.of(On.USE_ON_BLOCK), Set.of("DAMAGE"), e -> e.maybe(() -> e.whole("cost", 0, 5)));
		fixed("place_block", Set.of(On.USE_ON_BLOCK), Set.of("DAMAGE"), e -> {
			e.pick("block", "minecraft:torch", "minecraft:dirt");
			e.maybe(() -> e.pick("wall_block", "minecraft:wall_torch")).maybe(() -> e.whole("cost", 0, 5));
		});
		fixed("extend_effects", Set.of(On.HOLD), Set.of(), e -> e.level("multiplier", 0, 4));
		fixed("well_fed", Set.of(On.HIT, On.HOLD), Set.of(), e -> e.level("share", 0, 1));
		fixed("reduce_damage", Set.of(On.HURT), Set.of(), e -> e.level("share", 0, 1)
				.maybe(() -> e.pick("damage_type", "#minecraft:is_fire")).maybe(() -> e.pick("sound", SOUNDS)));
		fixed("reflect_damage", Set.of(On.HURT), Set.of(), e -> e.level("share", 0, 3));

		TYPES.put("stat_boost", new Type(Set.of(), Kind.CONSTANT, Set.of(), e -> e.level("share", 0, 1)));
		TYPES.put("unbreaking", new Type(Set.of(), Kind.CONSTANT, Set.of(), e -> e.level("chance", 0, 1)));
	}

	private TraitFuzz() {
	}

	private static void action(String name, Consumer<Effect> fields) {
		action(name, Set.of(), fields);
	}

	private static void action(String name, Set<String> keeps, Consumer<Effect> fields) {
		TYPES.put(name, new Type(ANY, Kind.ACTION, keeps, fields));
	}

	/** @param keeps what it stores on gear; two effects that store the same thing cannot share a trait */
	private static void fixed(String name, Set<On> events, Set<String> keeps, Consumer<Effect> fields) {
		TYPES.put(name, new Type(events, Kind.FIXED, keeps, fields));
	}

	/** The effect types the generator can make. A test checks that these are all there are. */
	public static Set<String> types() {
		return TYPES.keySet();
	}

	/** A random definition. */
	public static JsonObject definition(RandomSource random) {
		return definition(random, false);
	}

	/** A random definition whose effects all have a condition that never holds. */
	public static JsonObject inertDefinition(RandomSource random) {
		return definition(random, true);
	}

	private static JsonObject definition(RandomSource random, boolean inert) {
		JsonObject trait = new JsonObject();
		trait.addProperty("name", "Fuzz");
		JsonArray fits = new JsonArray();
		fits.add("#any");
		trait.add("fits", fits);

		int levels = random.nextInt(4);
		if (levels > 0) {
			JsonObject range = new JsonObject();
			range.addProperty("min", random.nextInt(2));
			range.addProperty("max", levels);
			trait.add("levels", range);
		}

		JsonArray effects = new JsonArray();
		StringBuilder description = new StringBuilder("Fuzz.");
		Set<String> kept = new HashSet<>();
		List<String> names = List.copyOf(TYPES.keySet());
		int count = 1 + random.nextInt(4);
		while (effects.size() < count) {
			String name = names.get(random.nextInt(names.size()));
			Type type = TYPES.get(name);
			if (inert && type.kind() == Kind.CONSTANT || type.keeps().stream().anyMatch(kept::contains)) {
				continue;
			}
			kept.addAll(type.keeps());
			Effect effect = new Effect(random);
			effect.json.addProperty("type", name);
			effect.fill(type, inert);
			for (String number : effect.numbers) {
				description.append(" {").append(effects.size()).append('.').append(number).append('}');
			}
			effects.add(effect.json);
		}
		trait.add("effects", effects);
		trait.addProperty("description", description.toString());
		return trait;
	}

	/** One effect being made up. */
	private static final class Effect {
		private final RandomSource random;
		private final JsonObject json = new JsonObject();
		/** The fields a description can show. */
		private final Set<String> numbers = new HashSet<>();
		private Set<On> on = Set.of();

		private Effect(RandomSource random) {
			this.random = random;
		}

		private void fill(Type type, boolean inert) {
			this.on = type.events();
			if (type.kind() != Kind.FIXED && type.kind() != Kind.CONSTANT) {
				pickEvents();
				pickTarget(type.kind());
				maybe(() -> level("cost", 0, 4));
			}
			type.fields().accept(this);
			if (type.kind() != Kind.CONSTANT) {
				conditions(inert);
			}
		}

		private void pickEvents() {
			EnumSet<On> events = EnumSet.noneOf(On.class);
			JsonArray names = new JsonArray();
			for (int i = this.random.nextInt(3); i >= 0 || events.isEmpty(); i--) {
				On event = On.values()[this.random.nextInt(On.values().length)];
				if (this.on.contains(event) && events.add(event)) {
					names.add(event.name().toLowerCase(Locale.ROOT));
				}
			}
			this.on = events;
			this.json.add("on", names.size() == 1 ? names.get(0) : names);
		}

		private void pickTarget(Kind kind) {
			List<Target> targets = new ArrayList<>(List.of(Target.values()));
			if (!WITH_TARGET.containsAll(this.on)) {
				targets.remove(Target.TARGET);
			}
			if (kind == Kind.ACTION_ON_OTHERS) {
				targets.remove(Target.HOLDER);
			} else if (kind == Kind.ACTION_ON_HOLDER) {
				targets.retainAll(List.of(Target.HOLDER));
			}
			Target target = targets.get(this.random.nextInt(targets.size()));
			this.json.addProperty("target", target.name().toLowerCase(Locale.ROOT));
			if (target.name().startsWith("NEARBY")) {
				level("radius", 0, 4);
				maybe(() -> pick("nearby_type", ENTITIES));
			}
		}

		private void conditions(boolean inert) {
			if (inert) {
				json("when", "[\"crouching\", \"standing\"]");
			} else if (this.random.nextInt(3) == 0) {
				pick("when", STATES);
			}
			rarely(() -> level("chance", 0, 1));
			rarely(() -> level("cooldown", 0, 1));
			if (this.on.contains(On.HOLD)) {
				rarely(() -> level("interval", 0, 0.5f));
			}
			if (WITH_TARGET.containsAll(this.on)) {
				rarely(() -> pick("target_type", ENTITIES));
			}
			if (WITH_BLOCK.containsAll(this.on)) {
				rarely(() -> blocks("block_type"));
			}
			rarely(() -> json("requirements", REQUIREMENTS.get(this.random.nextInt(REQUIREMENTS.size()))));
		}

		private Effect maybe(Runnable field) {
			if (this.random.nextBoolean()) {
				field.run();
			}
			return this;
		}

		private void rarely(Runnable field) {
			if (this.random.nextInt(5) == 0) {
				field.run();
			}
		}

		private float between(float min, float max) {
			// The ends are where mistakes hide.
			return switch (this.random.nextInt(8)) {
			case 0 -> min;
			case 1 -> max;
			default -> min + this.random.nextFloat() * (max - min);
			};
		}

		/** A number in any of the three ways to write one that grows with the level. */
		private Effect level(String key, float min, float max) {
			switch (this.random.nextInt(3)) {
			case 0 -> this.json.addProperty(key, between(min, max));
			case 1 -> {
				JsonArray values = new JsonArray();
				for (int i = this.random.nextInt(3); i >= 0; i--) {
					values.add(between(min, max));
				}
				this.json.add(key, values);
			}
			default -> {
				// Stays in range for the four levels a definition has at most.
				float base = between(min, max);
				JsonObject growing = new JsonObject();
				growing.addProperty("base", base);
				growing.addProperty("per_level", (between(min, max) - base) / 4);
				this.json.add(key, growing);
			}
			}
			this.numbers.add(key);
			return this;
		}

		private Effect number(String key, float min, float max) {
			this.json.addProperty(key, between(min, max));
			this.numbers.add(key);
			return this;
		}

		private Effect whole(String key, int min, int max) {
			this.json.addProperty(key, min + this.random.nextInt(max - min + 1));
			this.numbers.add(key);
			return this;
		}

		private Effect flag(String key) {
			return maybe(() -> this.json.addProperty(key, this.random.nextBoolean()));
		}

		private Effect pick(String key, String... options) {
			return pick(key, List.of(options));
		}

		private Effect pick(String key, List<String> options) {
			this.json.addProperty(key, options.get(this.random.nextInt(options.size())));
			return this;
		}

		private Effect blocks(String key) {
			return pick(key, BLOCKS);
		}

		private Effect json(String key, String value) {
			this.json.add(key, JsonParser.parseString(value));
			return this;
		}

		private void shareOrAmount() {
			boolean share = EnumSet.of(On.HIT, On.KILL).containsAll(this.on) && this.random.nextBoolean();
			if (share) {
				level("share", 0, 2);
			}
			if (!share || this.random.nextBoolean()) {
				level("amount", 0, 6);
			}
		}

		private void damageAndSpeed() {
			maybe(() -> level("damage", 0, 1)).maybe(() -> level("speed", 0, 1));
		}
	}
}
