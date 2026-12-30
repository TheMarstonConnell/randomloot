package dev.marston.randomloot.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.Trigger.Target;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.util.RandomSource;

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
		/** An action on kills and other events with somebody on the other end, that only happens to them. */
		ACTION_ON_TARGET,
		/** Happens on some of its events, to nobody in particular. */
		CHOICE,
		/** Several actions in one. */
		GROUP,
		/** On for as long as its {@code when} holds. */
		LASTING,
		/** No event sets it off. */
		CONSTANT
	}

	private static final Set<On> ANY = EnumSet.allOf(On.class);
	private static final Set<On> WITH_TARGET = EnumSet.of(On.HIT, On.KILL, On.HURT, On.SHIELD_BLOCK, On.CRITICAL_HIT,
			On.DEATH, On.BREED, On.TRADE);
	private static final Set<On> WITH_ITEM = EnumSet.of(On.EAT, On.PICKUP, On.FISH, On.TRADE);
	private static final List<String> BLOCKS = List.of("minecraft:stone", "minecraft:coal_ore", "minecraft:oak_log",
			"#minecraft:logs", "#minecraft:mineable/pickaxe");
	private static final List<String> ENTITIES = List.of("minecraft:zombie", "minecraft:cow", "minecraft:player",
			"#minecraft:skeletons");
	private static final List<String> SOUNDS = List.of("minecraft:block.anvil.land", "minecraft:entity.cow.ambient");
	private static final List<String> STATES = List.of("always", "crouching", "standing", "sprinting", "airborne",
			"full_health", "on_fire", "in_water", "underwater", "in_rain", "day", "night", "clear", "raining",
			"thundering");
	private static final List<String> DIRECTIONS = List.of("look", "away", "up", "down");
	private static final List<String> SHAPES = List.of("vein", "tree", "area", "line", "box", "disc");
	/** These are about the holder's gear, so a target has none. */
	private static final List<String> GEAR_STATES = List.of("owner", "first_of_set");
	private static final List<String> TRAITS = List.of("veiny", "randomloot:critical", "fuzz:t1", "fuzz:nobody");
	private static final List<String> ITEMS = List.of("minecraft:coal", "minecraft:leather", "#minecraft:logs");
	private static final List<String> SOURCES = List.of("health", "max_health", "missing_health", "health_share", "hunger",
			"armor", "experience_level", "height", "light", "fall_distance", "durability", "durability_used", "trait_level",
			"random", "trait_pieces", "trait_levels", "amount", "gear_level");
	private static final List<String> TARGET_SOURCES = List.of("target_health", "target_max_health",
			"target_missing_health", "target_health_share", "target_armor", "target_distance", "target_crowd");
	private static final List<String> NEARBY = List.of("nearby_monsters", "nearby_players", "nearby_entities");
	private static final List<String> NEVER = List.of("[\"crouching\", \"standing\"]", "{ \"not\": \"always\" }",
			"{ \"from\": \"health\", \"below\": -1 }", "{ \"has_trait\": \"fuzz:nobody\" }",
			"{ \"any_of\": [{ \"chance\": 0 }, { \"all_of\": [\"day\", \"night\"] }] }");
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
		action("give", e -> {
			boolean holder = e.json.get("target").getAsString().equals("holder");
			e.pick("what", holder ? List.of("health", "food", "experience", "fire", "durability")
					: List.of("health", "food", "experience", "fire"));
			switch (e.json.get("what").getAsString()) {
			case "health" -> e.shareOrAmount();
			case "fire" -> e.level("amount", 0, 3);
			default -> {
				e.level("amount", -4, 5);
				e.rarely(() -> {
					if (e.kept.add("points")) {
						e.json.addProperty("keep_amount", true);
					}
				});
			}
			}
		});
		action("message", e -> e.json("text", e.random.nextBoolean() ? "\"hi\"" : "[\"hi\", { \"text\": \"ho\", \"color\": \"red\" }]").flag("whisper"));
		action("drop", e -> {
			if (e.random.nextBoolean()) {
				e.pick("item", "minecraft:stick", "minecraft:diamond_sword").maybe(() -> e.level("count", 0, 5));
			} else {
				e.pick("loot_table", "minecraft:blocks/stone", "minecraft:entities/cow", "fuzz:missing");
			}
		});
		action("pull_items", e -> {
			e.level("radius", 0, 4).maybe(() -> e.pick("items", ITEMS));
			if (e.random.nextBoolean()) {
				e.json.addProperty("instant", true);
			} else {
				e.maybe(() -> e.level("speed", 0, 1));
			}
		});
		TYPES.put("bonus_damage", new Type(ANY, Kind.ACTION_ON_OTHERS, Set.of(), Effect::shareOrAmount));
		action("launch", e -> e.direction().level("strength", -1, 2).maybe(() -> e.level("lift", 0, 1)));
		action("particles", e -> e.json("particle", "{ \"type\": \"minecraft:crit\" }"));
		action("play_sound", e -> e.pick("sound", SOUNDS).maybe(() -> e.level("volume", 0, 1))
				.maybe(() -> e.level("pitch", 0, 2)));
		action("summon", e -> {
			e.pick("entity", "minecraft:cow", "minecraft:zombie", "minecraft:lightning_bolt",
				"minecraft:experience_orb", "minecraft:snowball", "minecraft:fireball");
			e.maybe(() -> e.level("strength", -1, 2));
			boolean fireball = e.json.get("entity").getAsString().equals("minecraft:fireball");
			if (fireball) {
				e.level("power", 0, 1);
			}
			if (fireball || e.json.has("strength")) {
				e.direction();
			}
			e.rarely(() -> {
				if (e.kept.add("DAMAGE")) {
					e.json.addProperty("keep_cost", true);
				}
			});
		});
		action("run_function", e -> e.pick("function", "fuzz:missing"));
		action("explode", Set.of("power"), e -> e.level("power", 0, 1.5f));
		action("teleport", e -> e.level("distance", 0, 4).maybe(() -> {
			e.direction();
			if (e.json.get("direction").getAsString().equals("down")) {
				e.flag("into_blocks");
			}
		}));
		action("bone_meal", e -> e.maybe(e::shape).paced());
		action("highlight_blocks", e -> e.maybe(() -> e.level("seconds", 0, 3)).maybe(e::shape).blocks("blocks"));

		TYPES.put("count", new Type(ANY, Kind.ACTION_ON_HOLDER, Set.of(), Effect::count));
		TYPES.put("break_blocks", new Type(ANY, Kind.ACTION, Set.of(), Effect::shape));
		TYPES.put("change_damage", new Type(EnumSet.of(On.HIT, On.HURT), Kind.CHOICE, Set.of(), Effect::damageChange));
		drops("change_drops", e -> {
			switch (e.random.nextInt(3)) {
			case 0 -> e.pick("with", "minecraft:stick", "minecraft:diamond_sword");
			case 1 -> e.json("smelted", "true");
			default -> e.level("times", 0, 3);
			}
			if (!e.json.has("times")) {
				e.maybe(() -> e.level("times", 0, 3));
			}
			e.maybe(() -> e.pick("items", ITEMS)).maybe(() -> e.pick("except", ITEMS));
		});
		TYPES.put("run_all", new Type(ANY, Kind.GROUP, Set.of(), e -> e.group(false)));
		TYPES.put("pick_one", new Type(ANY, Kind.GROUP, Set.of(), e -> e.group(true)));
		TYPES.put("attribute", new Type(EnumSet.of(On.HOLD), Kind.LASTING, Set.of(), e -> e
				.pick("attribute", "minecraft:max_health", "minecraft:movement_speed", "minecraft:attack_damage", "minecraft:armor")
				.level("amount", 0, 4)
				.maybe(() -> e.pick("operation", "add_value", "add_multiplied_base", "add_multiplied_total")).maybe(() -> {
				if (e.kept.add("chaoticSeed")) {
					e.level("fluctuates", 0, 1);
				}
			})));

		action("place_block", Set.of("DAMAGE"), e -> e.pick("block", "minecraft:torch", "minecraft:dirt", "minecraft:fire", "minecraft:soul_fire")
				.maybe(() -> e.pick("wall_block", "minecraft:wall_torch")));
		action("change_blocks", e -> e.pick("into", "minecraft:glass", "minecraft:sand", "minecraft:air", "minecraft:torch")
				.maybe(e::shape));
		action("change_effects", e -> {
			e.maybe(() -> e.level("multiply", 0, 4)).maybe(() -> e.level("max", 0, 60));
			if (!e.json.has("multiply") || e.random.nextBoolean()) {
				e.level("add_seconds", -10, 10).maybe(() -> e.level("add_levels", -2, 2)).paced();
			}
			if (e.random.nextBoolean()) {
				e.pick("kind", "beneficial", "harmful", "neutral");
			} else {
				e.maybe(() -> e.pick("effect", "minecraft:slowness", "minecraft:speed"));
			}
		});

		TYPES.put("stat_boost", new Type(Set.of(), Kind.CONSTANT, Set.of(), e -> {
			e.level("share", 0, 1);
			if (e.forTools) {
				e.maybe(() -> e.pick("when", "crouching", "standing", "owner"));
			}
		}));
		TYPES.put("change_durability", new Type(EnumSet.of(On.HOLD), Kind.CONSTANT, Set.of(), e -> {
			e.maybe(() -> e.level("multiply", 0, 3)).maybe(() -> e.level("reduce", 0, 1)).level("max", 0, 5);
			e.rarely(() -> e.level("chance", 0, 1));
			e.rarely(() -> e.json.add("when", e.when(1)));
		}));
	}

	private TraitFuzz() {
	}

	private static void action(String name, Consumer<Effect> fields) {
		action(name, Set.of(), fields);
	}

	private static void action(String name, Set<String> keeps, Consumer<Effect> fields) {
		TYPES.put(name, new Type(ANY, Kind.ACTION, keeps, fields));
	}

	private static void drops(String name, Consumer<Effect> fields) {
		TYPES.put(name, new Type(EnumSet.of(On.BLOCK_BREAK, On.KILL), Kind.CHOICE, Set.of(), fields));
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
		boolean forTools = random.nextInt(4) == 0;
		fits.add(forTools ? "#hand_held" : "#any");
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
		Set<Counter> counted = new LinkedHashSet<>();
		List<String> names = List.copyOf(TYPES.keySet());
		int count = 1 + random.nextInt(4);
		while (effects.size() < count) {
			String name = names.get(random.nextInt(names.size()));
			Type type = TYPES.get(name);
			if (inert && type.kind() == Kind.CONSTANT || type.keeps().stream().anyMatch(kept::contains)) {
				continue;
			}
			kept.addAll(type.keeps());
			Effect effect = new Effect(random, kept, counted);
			effect.forTools = forTools;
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

	/** What a {@code count} keeps, for all or for each kind of entity. */
	private record Counter(String name, boolean perType) {
	}

	/** One effect being made up. */
	private static final class Effect {
		private final RandomSource random;
		private final JsonObject json = new JsonObject();
		/** The fields a description can show. */
		private final Set<String> numbers = new HashSet<>();
		private Set<On> on = Set.of();
		/** What the trait stores already, and the counters it has, shared by its effects. */
		private final Set<String> kept;
		private final Set<Counter> counted;
		private boolean forTools;
		private boolean inGroup;
		private boolean inert;
		private boolean lasting;

		private Effect(RandomSource random, Set<String> kept, Set<Counter> counted) {
			this.random = random;
			this.kept = kept;
			this.counted = counted;
		}

		private void fill(Type type, boolean inert) {
			this.inert = inert;
			this.lasting = type.kind() == Kind.LASTING;
			if (!this.inGroup) {
				this.on = type.events();
			}
			if (EnumSet.of(Kind.ACTION, Kind.ACTION_ON_OTHERS, Kind.ACTION_ON_HOLDER, Kind.ACTION_ON_TARGET, Kind.GROUP).contains(type.kind())) {
				if (!this.inGroup) {
					pickEvents();
					if (type.kind() == Kind.ACTION_ON_TARGET && this.on.add(On.KILL)) {
						JsonArray names = new JsonArray();
						this.on.forEach(event -> names.add(event.name().toLowerCase(Locale.ROOT)));
						this.json.add("on", names);
					}
				}
				if (type.kind() != Kind.GROUP) {
					pickTarget(type.kind());
				}
				maybe(() -> level("cost", 0, 4));
				rarely(() -> {
					if (!this.kept.contains("charged") && this.kept.add("points")) {
						this.kept.add("charged");
						if (this.random.nextBoolean()) {
							level("charge", 1, 2);
						} else {
							level("within", 1, 2);
							paced();
						}
					}
				});
			}
			if (type.kind() == Kind.CHOICE) {
				pickEvents();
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
			} else if (kind == Kind.ACTION_ON_TARGET) {
				targets.retainAll(List.of(Target.TARGET));
			}
			Target target = targets.get(this.random.nextInt(targets.size()));
			this.json.addProperty("target", target.name().toLowerCase(Locale.ROOT));
			if (target.name().startsWith("NEARBY")) {
				level(this.random.nextInt(4) == 0 ? "target_radius" : "radius", 0, 4);
				maybe(() -> pick("nearby_type", ENTITIES));
			}
		}

		private void conditions(boolean inert) {
			if (inert) {
				json("when", NEVER.get(this.random.nextInt(NEVER.size())));
			} else if (this.random.nextInt(3) == 0) {
				this.json.add("when", when(2));
			}
			rarely(() -> json("requirements", REQUIREMENTS.get(this.random.nextInt(REQUIREMENTS.size()))));
			if (this.lasting) {
				return;
			}
			rarely(() -> level("chance", 0, 1));
			rarely(() -> level("cooldown", 0, 1));
			if (!this.on.contains(On.HOLD)) {
				rarely(() -> {
					level("every", 1, 3);
					if (!this.lasting && this.json.has("target")) {
						maybe(() -> pick("every_tooltip", "{count} is {percent}%"));
					}
				});
			} else if (!this.json.has("interval")) {
				rarely(() -> level("interval", 0, 0.5f));
			}
			if (WITH_TARGET.containsAll(this.on)) {
				rarely(() -> pick("target_type", ENTITIES));
			}
			rarely(() -> blocks("block_type"));
			if (this.on.contains(On.LOW_HEALTH)) {
				rarely(() -> level("health_below", 0, 1));
			}
			if (this.on.contains(On.CUSTOM) && !this.inGroup) {
				pick("custom_event", "fuzz:event", "fuzz:other");
			}
		}

		private String holderState() {
			List<String> states = this.random.nextInt(6) == 0 ? GEAR_STATES : STATES;
			return states.get(this.random.nextInt(states.size()));
		}

		/** Something {@code when} takes, up to {@code depth} levels deep. */
		private JsonElement when(int depth) {
			JsonObject made = new JsonObject();
			switch (this.random.nextInt(depth == 0 ? 7 : 10)) {
			case 0, 1 -> {
				return new JsonPrimitive(holderState());
			}
			case 2 -> made.addProperty("chance", between(0, 1));
			case 3 -> {
				source(made);
				made.addProperty(List.of("at_least", "at_most", "above", "below").get(this.random.nextInt(4)), between(0, 20));
			}
			case 4 -> {
				if (WITH_TARGET.containsAll(this.on) && this.random.nextBoolean()) {
					Optional<Counter> perType = this.counted.stream().filter(Counter::perType).findFirst();
					if (perType.isEmpty() || this.random.nextBoolean()) {
						made.addProperty("target", STATES.get(this.random.nextInt(STATES.size())));
					} else {
						made.addProperty("most_counted", perType.get().name());
					}
				} else if (this.random.nextInt(4) == 0) {
					made.addProperty("holder", holderState());
				} else {
					made.addProperty("has_trait", TRAITS.get(this.random.nextInt(TRAITS.size())));
				}
			}
			case 5 -> made.addProperty("biome", this.random.nextBoolean() ? "minecraft:plains" : "#minecraft:is_ocean");
			case 6 -> {
				if (WITH_ITEM.containsAll(this.on)) {
					made.addProperty("item_type", ITEMS.get(this.random.nextInt(ITEMS.size())));
				} else {
					made.addProperty("dimension", "minecraft:overworld");
				}
			}
			case 7 -> made.add("not", when(depth - 1));
			default -> {
				JsonArray parts = new JsonArray();
				for (int i = this.random.nextInt(3); i >= 0; i--) {
					parts.add(when(depth - 1));
				}
				made.add(this.random.nextBoolean() ? "any_of" : "all_of", parts);
			}
			}
			return made;
		}

		/** Something in the game that a number can follow, during any of the effect's events. */
		private void source(JsonObject into) {
			List<String> sources = new ArrayList<>(SOURCES);
			sources.addAll(NEARBY);
			if (WITH_TARGET.containsAll(this.on)) {
				sources.addAll(TARGET_SOURCES);
			}
			if (EnumSet.of(On.HIT, On.HURT, On.SHIELD_BLOCK, On.CRITICAL_HIT).containsAll(this.on)) {
				sources.add("damage");
			}
			if (!this.counted.isEmpty()) {
				sources.add("counter");
			}
			String source = sources.get(this.random.nextInt(sources.size()));
			into.addProperty("from", source);
			if (source.equals("counter")) {
				Counter counter = List.copyOf(this.counted).get(this.random.nextInt(this.counted.size()));
				into.addProperty("counter", counter.name());
				if (counter.perType()) {
					into.addProperty("per_type", true);
				}
			} else if (source.startsWith("trait_")) {
				if (this.random.nextBoolean()) {
					into.addProperty("trait", TRAITS.get(this.random.nextInt(TRAITS.size())));
				}
			} else if (NEARBY.contains(source) || source.equals("target_crowd")) {
				into.addProperty("radius", 1 + this.random.nextInt(8));
			}
		}

		private void count() {
			boolean perType = WITH_TARGET.containsAll(this.on) && this.random.nextBoolean();
			String name = List.of("a", "b", "c").get(this.random.nextInt(3));
			if (perType) {
				this.json.addProperty("per_type", true);
			}
			this.json.addProperty("counter", name);
			if (this.random.nextInt(4) == 0) {
				level("set", 0, 5);
			} else {
				maybe(() -> level("add", -2, 4));
			}
			maybe(() -> level("max", 0, 9)).maybe(() -> level("expires_after", 0, 2));
			maybe(() -> pick("tooltip", "{count} counted", "{most}: {count}")).maybe(() -> pick("tooltip_zero", "nothing yet"));
			paced();
			this.counted.add(new Counter(name, perType));
		}

		/** What writes to the gear cannot do so on every tick. */
		private void paced() {
			if (this.on.contains(On.HOLD)) {
				number("interval", 0.5f, 1);
			}
		}

		private Effect direction() {
			List<String> directions = this.json.get("target").getAsString().equals("holder") ? List.of("look", "up", "down") : DIRECTIONS;
			return pick("direction", directions);
		}

		private void shape() {
			String shape = SHAPES.get(this.random.nextInt(SHAPES.size()));
			this.json.addProperty("shape", shape);
			switch (shape) {
			case "area" -> maybe(() -> level("radius", 0, 2)).maybe(() -> level("depth", 0, 3));
			case "line" -> maybe(() -> level("length", 0, 4));
			case "box", "disc" -> maybe(() -> level("radius", 0, 3));
			default -> maybe(() -> level("reach", 0, 4));
			}
			maybe(() -> pick("center", "block", "feet", "below")).maybe(() -> blocks("blocks")).maybe(() -> blocks("except")).maybe(() -> level("max", 1, 12));
			rarely(() -> {
				if (this.kept.add("power")) {
					this.json.addProperty("keep_size", true);
				}
			});
		}

		private void group(boolean one) {
			JsonArray effects = new JsonArray();
			List<String> names = List.copyOf(TYPES.keySet());
			int count = 1 + this.random.nextInt(3);
			while (effects.size() < count) {
				String name = names.get(this.random.nextInt(names.size()));
				Type type = TYPES.get(name);
				if (!Set.of(Kind.ACTION, Kind.ACTION_ON_HOLDER, Kind.ACTION_ON_OTHERS).contains(type.kind())
						|| !type.events().containsAll(this.on) || type.keeps().stream().anyMatch(this.kept::contains)) {
					continue;
				}
				this.kept.addAll(type.keeps());
				Effect effect = new Effect(this.random, this.kept, this.counted);
				effect.inGroup = true;
				effect.on = this.on;
				effect.json.addProperty("type", name);
				effect.fill(type, this.inert);
				if (one && !effects.isEmpty()) { // the first keeps its 1: not all of them can be 0
					effect.maybe(() -> effect.level("weight", 0, 3));
				}
				for (String number : effect.numbers) {
					this.numbers.add(effects.size() + "." + number);
				}
				effects.add(effect.json);
			}
			this.json.add("effects", effects);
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
			if (!this.on.isEmpty() && this.random.nextInt(4) == 0) {
				JsonObject live = new JsonObject();
				source(live);
				maybe(() -> live.addProperty("power", between(0, 2)));
				live.addProperty("times", between(-1, 2));
				live.addProperty("min", min);
				live.addProperty("max", max);
				this.json.add(key, live);
				this.numbers.remove(key);
				this.numbers.add(key + "_max");
				return this;
			}
			return still(key, min, max);
		}

		private Effect still(String key, float min, float max) {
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
				if (this.random.nextBoolean()) {
					growing.addProperty("per_level", (between(min, max) - base) / 4);
				} else {
					// Multiplying leaves the range, which is what the bounds are for.
					JsonArray changes = new JsonArray();
					for (int i = this.random.nextInt(3); i >= 0; i--) {
						JsonObject change = new JsonObject();
						change.addProperty("amount", between(-1, 3));
						maybe(() -> change.addProperty("operation", List.of("add_value", "add_multiplied_base", "add_multiplied_total").get(this.random.nextInt(3))));
						changes.add(change);
					}
					growing.add("per_level", changes);
					growing.addProperty("min", min);
					growing.addProperty("max", max);
				}
				this.json.add(key, growing);
			}
			}
			this.numbers.remove(key + "_max");
			this.numbers.add(key);
			return this;
		}

		private Effect number(String key, float min, float max) {
			this.numbers.remove(key + "_max");
			this.json.addProperty(key, between(min, max));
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

		private void damageChange() {
			level("multiply", 0, 3).maybe(() -> level("reduce", 0, 1)).maybe(() -> pick("sound", SOUNDS)).maybe(() -> level("add", -3, 3)).maybe(() -> level("max", 0, 9));
			if (this.on.equals(EnumSet.of(On.HURT))) {
				maybe(() -> pick("damage_type", "#minecraft:is_fire"));
			}
		}

		private void shareOrAmount() {
			boolean share = this.random.nextBoolean();
			if (share) {
				level("share", 0, 2);
			}
			if (!share || this.random.nextBoolean()) {
				level("amount", 0, 6);
			}
		}
	}
}
