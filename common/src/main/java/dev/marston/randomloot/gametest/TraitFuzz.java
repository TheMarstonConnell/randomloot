package dev.marston.randomloot.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.modifiers.TraitDeclaration;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.Trigger.Target;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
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
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import org.jetbrains.annotations.Nullable;

/**
 * Makes up trait definitions: random effects, each with random fields, events, targets and
 * conditions. Every one of them is valid, so whatever goes wrong with one is a bug. The
 * same random source makes the same definitions.
 *
 * <p>Anything a definition may say has a chance to come up. {@code TraitFuzzTest} asks the
 * loader which fields and options there are, and fails for one that never does. Most numbers
 * are small, so that several effects get to work together before somebody dies, and now and
 * then one is as large as it may be. The exception is an explosion: a large one would reach
 * the other gametests.
 */
public final class TraitFuzz {

	/**
	 * What the generator knows about an effect type.
	 *
	 * @param usual  the event it happens on when it names none, or null if it has to
	 * @param target who it happens to when it names nobody, or null for whoever the event is about
	 */
	private record Type(Set<On> events, Kind kind, @Nullable On usual, @Nullable Target target, Set<String> keeps,
			Consumer<Effect> fields) {
	}

	private enum Kind {
		/** Takes {@code on}, {@code target} and {@code cost}. */
		ACTION,
		/** An action that cannot happen to the holder. */
		ACTION_ON_OTHERS,
		/** An action that only happens to the holder. */
		ACTION_ON_HOLDER,
		/** Happens on some of its events, to nobody in particular. */
		CHOICE,
		/** Several actions in one. */
		GROUP,
		/** On for as long as its {@code when} holds. */
		LASTING,
		/** No event sets it off, and no condition stops it. */
		CONSTANT;

		boolean isAction() {
			return this == ACTION || this == ACTION_ON_OTHERS || this == ACTION_ON_HOLDER;
		}
	}

	private static final Set<On> ANY = EnumSet.allOf(On.class);
	private static final Set<On> ATTACKS = EnumSet.of(On.HIT, On.KILL, On.CRITICAL_HIT);
	private static final Set<On> WITH_TARGET = EnumSet.of(On.HIT, On.KILL, On.HURT, On.SHIELD_BLOCK, On.CRITICAL_HIT,
			On.DEATH, On.BREED, On.TRADE);
	private static final Set<On> WITH_ITEM = EnumSet.of(On.EAT, On.PICKUP, On.FISH, On.TRADE);
	private static final Set<On> WITH_DAMAGE = EnumSet.of(On.HIT, On.HURT, On.SHIELD_BLOCK, On.CRITICAL_HIT);
	/** The most a field takes, if that is less than any number. */
	private static final Map<String, Float> MOST = Map.of("target_radius", 64f, "radius", 64f, "reach", 64f, "length", 64f,
			"depth", 64f, "distance", 64f, "weight", 1_000_000f);
	/** What the fuzz arena has, so that these do something more often than the rest. */
	private static final List<String> BLOCKS = List.of("minecraft:stone", "minecraft:coal_ore", "minecraft:oak_log",
			"minecraft:water", "minecraft:air", "#minecraft:logs", "#minecraft:mineable/pickaxe", "#fuzz:missing");
	private static final List<String> ENTITIES = List.of("minecraft:zombie", "minecraft:cow", "minecraft:player",
			"#minecraft:skeletons", "fuzz:missing");
	private static final List<String> ITEMS = List.of("minecraft:coal", "minecraft:leather", "minecraft:bread", "#minecraft:logs");
	private static final List<String> BIOMES = List.of("minecraft:plains", "minecraft:desert", "minecraft:the_end",
			"#minecraft:is_ocean", "#minecraft:is_nether", "fuzz:missing");
	private static final List<String> DIMENSIONS = List.of("minecraft:overworld", "minecraft:the_nether",
			"minecraft:the_end", "fuzz:missing");
	private static final List<String> STATES = List.of("always", "crouching", "standing", "sprinting", "airborne",
			"full_health", "on_fire", "in_water", "underwater", "in_rain", "day", "night", "clear", "raining",
			"thundering");
	/** These are about the holder's gear, so a target has none. */
	private static final List<String> GEAR_STATES = List.of("owner", "first_of_set");
	private static final List<String> SHAPES = List.of("vein", "tree", "area", "line", "box", "disc");
	private static final List<String> TRAITS = List.of("veiny", "randomloot:critical", "fuzz:t1", "fuzz:nobody");
	private static final List<String> SOURCES = List.of("health", "max_health", "missing_health", "health_share", "hunger",
			"armor", "experience_level", "height", "light", "fall_distance", "durability", "durability_used", "trait_level",
			"random", "trait_pieces", "trait_levels", "amount", "gear_level");
	private static final List<String> TARGET_SOURCES = List.of("target_health", "target_max_health",
			"target_missing_health", "target_health_share", "target_armor", "target_distance", "target_crowd");
	private static final List<String> NEARBY = List.of("nearby_monsters", "nearby_players", "nearby_entities");
	private static final List<String> OPERATIONS = Stream.of(AttributeModifier.Operation.values())
			.map(AttributeModifier.Operation::getSerializedName).toList();
	private static final List<String> NEVER = List.of("[\"crouching\", \"standing\"]", "{ \"not\": \"always\" }",
			"{ \"from\": \"health\", \"below\": -1 }", "{ \"has_trait\": \"fuzz:nobody\" }",
			"{ \"any_of\": [{ \"chance\": 0 }, { \"all_of\": [\"day\", \"night\"] }] }");
	private static final List<String> REQUIREMENTS = List.of(
			"{ \"type\": \"minecraft:random_chance\", \"chance\": 0.5 }",
			"{ \"type\": \"minecraft:entity_properties\", \"entity\": \"target_entity\","
					+ " \"predicate\": { \"minecraft:entity_type\": \"minecraft:zombie\" } }",
			"{ \"type\": \"minecraft:entity_properties\", \"entity\": \"this\", \"predicate\": {} }",
			"{ \"type\": \"minecraft:inverted\", \"term\": { \"type\": \"minecraft:weather_check\", \"raining\": true } }",
			"{ \"type\": \"minecraft:any_of\", \"terms\": [{ \"type\": \"minecraft:random_chance\", \"chance\": 0.5 },"
					+ " { \"type\": \"minecraft:location_check\", \"predicate\": {} }] }");

	/** Every type, with all the fields that any of them needs. The rest is ignored. */
	private static final List<String> PARTICLES = BuiltInRegistries.PARTICLE_TYPE.keySet().stream()
			.map(type -> "{ \"type\": \"" + type + "\", \"color\": 16711680, \"from_color\": 255, \"to_color\": 65280, \"scale\": 1, \"power\": 1,"
					+ " \"block_state\": \"minecraft:stone\", \"item\": \"minecraft:stick\", \"roll\": 1, \"delay\": 1, \"radius\": 1,"
					+ " \"water_blocks\": 1, \"burst_impulse_base\": 1, \"target\": [0, 0, 0], \"duration\": 5, \"arrival_in_ticks\": 5,"
					+ " \"destination\": { \"type\": \"minecraft:block\", \"pos\": [0, 0, 0] } }").toList();
	/** The game lists chests and the like, and every block and entity knows its own. */
	private static final List<String> LOOT_TABLES = Stream.concat(Stream.of("fuzz:missing"), Stream.of(
			BuiltInLootTables.all().stream(),
			BuiltInRegistries.BLOCK.stream().flatMap(block -> block.getLootTable().stream()),
			BuiltInRegistries.ENTITY_TYPE.stream().flatMap(entity -> entity.getDefaultLootTable().stream()))
			.flatMap(tables -> tables).map(table -> table.identifier().toString()).distinct().sorted()).toList();

	private static final Map<String, Type> TYPES = new TreeMap<>();

	static {
		action("apply_effect", e -> e.effect("effect").level("seconds", 0, 5).maybe(() -> e.level("amplifier", -1, 3))
				.flag("ambient").flag("particles").flag("only_if_absent"));
		action("give", e -> {
			e.pick("what", e.target == Target.HOLDER ? List.of("health", "food", "experience", "fire", "durability")
					: List.of("health", "food", "experience", "fire"));
			switch (e.json.get("what").getAsString()) {
			case "health" -> e.shareOrAmount();
			case "fire" -> e.level("amount", 0, 3);
			default -> e.level("amount", -4, 5).keep("points", "keep_amount");
			}
		});
		action("message", e -> e.pickJson("text", List.of("\"hi\"", "[\"hi\", { \"text\": \"ho\", \"color\": \"red\" }]",
				"{ \"translate\": \"item.minecraft.stick\", \"hover_event\": { \"action\": \"show_text\", \"value\": \"ho\" } }"))
				.flag("whisper"));
		action("drop", e -> {
			if (e.random.nextBoolean()) {
				e.id("item", BuiltInRegistries.ITEM, "minecraft:stick", "minecraft:diamond_sword").maybe(() -> e.level("count", 0, 5));
			} else {
				e.pick("loot_table", e.random.nextBoolean() ? List.of("minecraft:blocks/stone", "minecraft:entities/cow") : LOOT_TABLES);
			}
		});
		action("pull_items", On.HOLD, null, Set.of(), e -> {
			// The nearby targets take their radius from the same field, unless they have one of their own.
			if (!e.json.has("radius")) {
				e.level("radius", 0, 4);
			}
			e.maybe(() -> e.ids("items", BuiltInRegistries.ITEM, ITEMS)).flag("instant");
			if (!e.json.has("instant") || !e.json.get("instant").getAsBoolean()) {
				e.maybe(() -> e.level("speed", 0, 1));
			}
		});
		TYPES.put("bonus_damage", new Type(ANY, Kind.ACTION_ON_OTHERS, null, null, Set.of(), Effect::shareOrAmount));
		action("launch", e -> e.direction(e.target != Target.HOLDER).level("strength", -1, 2).maybe(() -> e.level("lift", -1, 1)));
		action("particles", e -> e.pickJson("particle", PARTICLES));
		action("play_sound", e -> e.sound("sound").maybe(() -> e.level("volume", 0, 1)).maybe(() -> e.level("pitch", 0, 2)));
		action("summon", e -> {
			e.id("entity", BuiltInRegistries.ENTITY_TYPE, "minecraft:cow", "minecraft:zombie", "minecraft:lightning_bolt",
					"minecraft:experience_orb", "minecraft:snowball", "minecraft:fireball");
			boolean fireball = e.json.get("entity").getAsString().equals("minecraft:fireball");
			if (fireball) {
				e.maybe(() -> e.level("power", 0, 1));
			}
			if (fireball || e.random.nextBoolean()) {
				e.direction(false).maybe(() -> e.level("strength", -1, 2));
			}
			e.keep("DAMAGE", "keep_cost");
		});
		action("run_function", e -> e.pick("function", "fuzz:missing"));
		action("explode", On.BLOCK_BREAK, null, Set.of("power"), e -> e.put("power", e.number(0, 1.5f, 6, true)));
		action("teleport", On.USE, Target.HOLDER, Set.of(), e -> {
			e.level("distance", -4, 4).direction(true);
			if (e.json.has("direction") && e.json.get("direction").getAsString().equals("down")) {
				e.flag("into_blocks");
			}
		});
		action("bone_meal", On.HOLD, Target.HOLDER, Set.of(), e -> e.shape(false).paced());
		action("highlight_blocks", On.HOLD, Target.HOLDER, Set.of(),
				e -> e.maybe(() -> e.level("seconds", 0, 3)).shape(false).blocks("blocks"));
		TYPES.put("count", new Type(ANY, Kind.ACTION_ON_HOLDER, null, Target.HOLDER, Set.of(), Effect::count));
		action("break_blocks", On.BLOCK_BREAK, Target.HOLDER, Set.of(), e -> e.shape(true));
		choice("change_damage", EnumSet.of(On.HIT, On.HURT), e -> {
			e.change().maybe(() -> e.sound("sound"));
			if (e.on.equals(EnumSet.of(On.HURT))) {
				e.maybe(() -> e.pick("damage_type", "#minecraft:is_fire", "#minecraft:is_player_attack", "#fuzz:missing"));
			}
		});
		choice("change_drops", EnumSet.of(On.BLOCK_BREAK, On.KILL), e -> {
			switch (e.random.nextInt(3)) {
			case 0 -> e.id("with", BuiltInRegistries.ITEM, "minecraft:stick", "minecraft:diamond_sword").flag("smelted", false);
			case 1 -> e.json("smelted", "true");
			default -> e.level("times", 0, 3).flag("smelted", false);
			}
			if (!e.json.has("times")) {
				e.maybe(() -> e.level("times", 0, 3));
			}
			e.maybe(() -> e.ids("items", BuiltInRegistries.ITEM, ITEMS)).maybe(() -> e.ids("except", BuiltInRegistries.ITEM, ITEMS));
		});
		TYPES.put("run_all", new Type(ANY, Kind.GROUP, null, null, Set.of(), e -> e.group(false)));
		TYPES.put("pick_one", new Type(ANY, Kind.GROUP, null, null, Set.of(), e -> e.group(true)));
		lasting("attribute", e -> e.id("attribute", BuiltInRegistries.ATTRIBUTE, "minecraft:max_health", "minecraft:movement_speed",
				"minecraft:attack_damage", "minecraft:armor").word("attribute").level("amount", -2, 4)
				.maybe(() -> e.pick("operation", OPERATIONS)).maybe(() -> {
					if (e.kept.add("chaoticSeed")) {
						e.level("fluctuates", 0, 1);
					}
				}));
		lasting("change_durability", e -> e.change().rarely(() -> e.chance("chance")));
		action("place_block", On.USE_ON_BLOCK, null, Set.of("DAMAGE"),
				e -> e.id("block", BuiltInRegistries.BLOCK, "minecraft:torch", "minecraft:dirt", "minecraft:fire", "minecraft:soul_fire")
						.maybe(() -> e.id("wall_block", BuiltInRegistries.BLOCK, "minecraft:wall_torch")));
		action("change_blocks", e -> e.id("into", BuiltInRegistries.BLOCK, "minecraft:glass", "minecraft:sand", "minecraft:air",
				"minecraft:torch").shape(false));
		action("change_effects", e -> {
			e.some(() -> e.level("multiply", 0, 4), () -> e.level("add_seconds", -10, 10).paced(),
					() -> e.level("add_levels", -2, 2).paced()).maybe(() -> e.level("max", 0, 60));
			switch (e.random.nextInt(3)) {
			case 0 -> e.pick("kind", "beneficial", "harmful", "neutral");
			case 1 -> e.effect("effect");
			default -> {
			}
			}
		});
		TYPES.put("stat_boost", new Type(EnumSet.of(On.HOLD), Kind.CONSTANT, null, null, Set.of(), e -> {
			if (e.forTools) {
				// The client works out its own mining speed, so it has to know the answer.
				e.clientOnly = true;
				e.level("share", 0, 1).maybe(() -> e.put("when", e.checks(2)));
			} else {
				e.put("share", e.still(0, 1, Float.MAX_VALUE, true)).shows("share");
			}
		}));
	}

	private TraitFuzz() {
	}

	private static void action(String name, Consumer<Effect> fields) {
		action(name, null, null, Set.of(), fields);
	}

	/** @param keeps what it stores on gear; two effects that store the same thing cannot share a trait */
	private static void action(String name, @Nullable On usual, @Nullable Target target, Set<String> keeps, Consumer<Effect> fields) {
		TYPES.put(name, new Type(ANY, Kind.ACTION, usual, target, keeps, fields));
	}

	private static void choice(String name, Set<On> events, Consumer<Effect> fields) {
		TYPES.put(name, new Type(events, Kind.CHOICE, null, null, Set.of(), fields));
	}

	private static void lasting(String name, Consumer<Effect> fields) {
		TYPES.put(name, new Type(EnumSet.of(On.HOLD), Kind.LASTING, null, null, Set.of(), fields));
	}

	/** The effect types the generator can make. A test checks that these are all there are. */
	public static Set<String> types() {
		return TYPES.keySet();
	}

	/** A random definition. */
	public static JsonObject definition(RandomSource random) {
		return new Maker(random).definition(false);
	}

	/** A random definition whose effects all have a condition that never holds. */
	public static JsonObject inertDefinition(RandomSource random) {
		return new Maker(random).definition(true);
	}

	/** What a {@code count} keeps, for all or for each kind of entity. */
	private record Counter(String name, boolean perType) {
	}

	/** One trait being made up, and what all its effects share. */
	private static class Maker {
		final RandomSource random;
		/** What the trait stores already, and the counters it has. */
		final Set<String> kept;
		final Set<Counter> counted;
		/** How many levels there are above the first. */
		int steps;
		boolean forTools;

		private Maker(RandomSource random) {
			this(random, new HashSet<>(), new LinkedHashSet<>());
		}

		private Maker(RandomSource random, Set<String> kept, Set<Counter> counted) {
			this.random = random;
			this.kept = kept;
			this.counted = counted;
		}

		<T> T one(List<T> options) {
			return options.get(this.random.nextInt(options.size()));
		}

		private JsonObject definition(boolean inert) {
			JsonObject trait = new JsonObject();
			trait.addProperty("name", one(List.of("Fuzz", "", "Größe 50% $1 \\")));
			fits(trait);
			// Few have many levels, since a test goes through all of them.
			int highest = this.random.nextInt(100) == 0 ? this.random.nextInt(1001) : this.random.nextInt(this.random.nextInt(8) == 0 ? 15 : 4);
			if (highest > 0) {
				JsonObject range = new JsonObject();
				int lowest = this.random.nextInt(Math.min(highest, 3) + 1);
				if (lowest != 1 || this.random.nextBoolean()) {
					range.addProperty("min", lowest);
				}
				range.addProperty("max", highest);
				trait.add("levels", range);
				this.steps = highest - lowest;
			}
			rest(trait);

			JsonArray effects = new JsonArray();
			StringBuilder description = new StringBuilder("Fuzz.");
			int count = 1 + this.random.nextInt(this.random.nextInt(10) == 0 ? 10 : 4);
			while (effects.size() < count) {
				Effect effect = effect(null, inert);
				if (effect == null) {
					continue;
				}
				for (String number : effect.shown) {
					description.append(" {").append(effects.size()).append('.').append(number)
							.append(one(List.of("", "", ":percent", ":percent.1", ":roman", ":.2"))).append('}');
				}
				effects.add(effect.json);
			}
			trait.add("effects", effects);
			trait.addProperty("description", description.toString());
			return trait;
		}

		private void fits(JsonObject trait) {
			JsonArray fits = new JsonArray();
			switch (this.random.nextInt(4)) {
			case 0 -> fits.add("#hand_held");
			case 1, 2 -> fits.add("#any");
			default -> {
				List<String> names = new ArrayList<>(List.of("#weapons", "#mining_tools", "#armor", "#hand_held"));
				Stream.of(ToolType.values()).forEach(type -> names.add(type.name().toLowerCase(Locale.ROOT)));
				for (int i = this.random.nextInt(3); i >= 0; i--) {
					fits.add(one(names));
				}
			}
			}
			trait.add("fits", fits);
			Set<String> armor = new HashSet<>(Set.of("#armor", "#any"));
			Stream.of(ToolType.values()).filter(ToolType::isArmor).forEach(type -> armor.add(type.name().toLowerCase(Locale.ROOT)));
			this.forTools = fits.asList().stream().noneMatch(entry -> armor.contains(entry.getAsString()));
		}

		/** What says nothing about how the trait works. */
		private void rest(JsonObject trait) {
			// In one order, or the same seed would not make the same definitions.
			for (String[] field : new String[][] { { "maxed_name", "\"Fuzziest\"" }, { "named_after_forger", "true" }, { "weight", "0" },
					{ "excludes", "[\"veiny\", \"fuzz:t2\"]" },
					{ "found_in", "{ \"description\": \"somewhere\", \"any_of\": [{ \"biome_contains\": \"ocean\" },"
							+ " { \"min_temperature\": 0.5, \"max_temperature\": 1, \"dimension\": \"minecraft:overworld\" }] }" } }) {
				if (this.random.nextInt(8) == 0) {
					trait.add(field[0], JsonParser.parseString(field[1]));
				}
			}
			if (this.random.nextInt(4) == 0) {
				// The first sixteen formats are the colours.
				trait.addProperty("color", one(List.of(ChatFormatting.values()).subList(0, 16)).name().toLowerCase(Locale.ROOT));
			}
			if (this.random.nextInt(4) == 0) {
				JsonArray groups = new JsonArray();
				groups.add(one(List.of(TraitDeclaration.Group.values())).name().toLowerCase(Locale.ROOT));
				trait.add("wiki_groups", groups);
			}
		}

		/** One more effect, or null if the one that came up does not go with the rest. {@code group} is the one it is in. */
		@Nullable
		Effect effect(@Nullable Effect group, boolean inert) {
			String name = one(List.copyOf(TYPES.keySet()));
			Type type = TYPES.get(name);
			if (group == null ? inert && type.kind() == Kind.CONSTANT
					: !type.kind().isAction() && (type.kind() != Kind.GROUP || group.depth >= 2)) {
				return null;
			}
			if (!Collections.disjoint(type.keeps(), this.kept)) {
				return null;
			}
			this.kept.addAll(type.keeps());
			Effect effect = new Effect(this, group);
			// The namespace is optional.
			effect.json.addProperty("type", this.random.nextInt(20) == 0 ? "randomloot:" + name : name);
			effect.fill(type, inert);
			return effect;
		}
	}

	/** One effect being made up. */
	private static final class Effect extends Maker {
		private final JsonObject json = new JsonObject();
		/** The fields a description can show. */
		private final Set<String> shown = new LinkedHashSet<>();
		private Set<On> on = Set.of();
		@Nullable
		private Target target;
		private final boolean inGroup;
		private final int depth;
		private boolean inert;
		/** Whether conditions have to be ones that a client can answer. */
		private boolean clientOnly;

		private Effect(Maker trait, @Nullable Effect group) {
			super(trait.random, trait.kept, trait.counted);
			this.steps = trait.steps;
			this.forTools = trait.forTools;
			this.inGroup = group != null;
			this.depth = group == null ? 0 : group.depth + 1;
			if (group != null) {
				this.on = group.on;
			}
		}

		private void fill(Type type, boolean inert) {
			this.inert = inert;
			Kind kind = type.kind();
			if (kind == Kind.LASTING || kind == Kind.CONSTANT) {
				this.on = type.events();
			} else if (!this.inGroup) {
				pickEvents(type);
			}
			boolean timed = kind.isAction() || kind == Kind.GROUP;
			if (kind.isAction()) {
				pickTarget(type);
			}
			if (timed) {
				maybe(() -> level("cost", 0, 4));
				rarely(() -> {
					if (!this.kept.contains("charged") && this.kept.add("points")) {
						this.kept.add("charged");
						if (this.random.nextBoolean()) {
							level("charge", 1, 2);
						} else {
							level("within", 1, 2).paced();
						}
					}
				});
			}
			type.fields().accept(this);
			if (kind != Kind.CONSTANT) {
				conditions(timed, kind == Kind.LASTING);
			}
		}

		private void pickEvents(Type type) {
			if (type.usual() != null && this.random.nextInt(4) == 0) {
				this.on = EnumSet.of(type.usual());
				return;
			}
			this.on = EnumSet.noneOf(On.class);
			JsonArray names = new JsonArray();
			for (int i = this.random.nextInt(this.random.nextInt(8) == 0 ? 8 : 3); i >= 0; i--) {
				On event = one(List.copyOf(type.events()));
				if (this.on.add(event)) {
					names.add(event.name().toLowerCase(Locale.ROOT));
				}
			}
			this.json.add("on", names.size() == 1 && this.random.nextInt(8) > 0 ? names.get(0) : names);
		}

		private void pickTarget(Type type) {
			Target usual = type.target() != null ? type.target() : ATTACKS.containsAll(this.on) ? Target.TARGET : Target.HOLDER;
			if (this.random.nextInt(4) == 0 && !(type.kind() == Kind.ACTION_ON_OTHERS && usual == Target.HOLDER)) {
				this.target = usual;
				return;
			}
			List<Target> targets = new ArrayList<>(List.of(Target.values()));
			if (!WITH_TARGET.containsAll(this.on)) {
				targets.remove(Target.TARGET);
			}
			if (type.kind() == Kind.ACTION_ON_OTHERS) {
				targets.remove(Target.HOLDER);
			} else if (type.kind() == Kind.ACTION_ON_HOLDER) {
				targets.retainAll(List.of(Target.HOLDER));
			}
			this.target = one(targets);
			this.json.addProperty("target", this.target.name().toLowerCase(Locale.ROOT));
			if (this.target.name().startsWith("NEARBY")) {
				level(this.random.nextBoolean() ? "target_radius" : "radius", 0, 4);
				maybe(() -> ids("nearby_type", BuiltInRegistries.ENTITY_TYPE, ENTITIES));
			}
		}

		private void conditions(boolean timed, boolean lasting) {
			if (this.inert) {
				json("when", one(NEVER));
			} else if (this.random.nextInt(3) == 0) {
				put("when", checks(this.random.nextInt(8) == 0 ? 4 : 2));
			}
			rarely(() -> pickJson("requirements", REQUIREMENTS));
			if (lasting) {
				return;
			}
			rarely(() -> chance("chance"));
			rarely(() -> level("cooldown", 0, 1));
			if (!this.on.contains(On.HOLD)) {
				rarely(() -> {
					level("every", 1, 3);
					if (timed) {
						maybe(() -> pick("every_tooltip", "{count} is {percent}%", "soon"));
					}
				});
			} else if (!this.json.has("interval")) {
				rarely(() -> level("interval", 0, 0.5f));
			}
			if (WITH_TARGET.containsAll(this.on)) {
				rarely(() -> ids("target_type", BuiltInRegistries.ENTITY_TYPE, ENTITIES));
			}
			rarely(() -> blocks("block_type"));
			if (this.on.contains(On.LOW_HEALTH)) {
				rarely(() -> chance("health_below"));
			}
			if (this.on.contains(On.CUSTOM) && (!this.inGroup || this.random.nextInt(4) == 0)) {
				pick("custom_event", "fuzz:event", "fuzz:event", "fuzz:other");
			}
		}

		// ---- conditions ----

		private String holderState() {
			return one(this.random.nextInt(6) == 0 ? GEAR_STATES : STATES);
		}

		/** What {@code when} takes: one check, or a list. */
		private JsonElement checks(int depth) {
			if (this.random.nextInt(4) > 0) {
				return check(depth);
			}
			JsonArray checks = new JsonArray();
			for (int i = this.random.nextInt(3); i >= 0; i--) {
				checks.add(check(depth));
			}
			return checks;
		}

		private JsonElement check(int depth) {
			if (this.random.nextInt(4) == 0) {
				return new JsonPrimitive(holderState());
			}
			List<String> kinds = new ArrayList<>(List.of("has_trait", "holder", "biome", "dimension", "block_type"));
			if (depth > 0) {
				kinds.addAll(List.of("not", "any_of", "all_of"));
			}
			if (!this.clientOnly) {
				kinds.addAll(List.of("chance", "from", "from", "requirements"));
			}
			if (WITH_TARGET.containsAll(this.on)) {
				kinds.addAll(List.of("target", "target_type"));
				if (perType().isPresent()) {
					kinds.add("most_counted");
				}
			}
			if (WITH_ITEM.containsAll(this.on)) {
				kinds.add("item_type");
			}
			JsonObject made = new JsonObject();
			String kind = one(kinds);
			switch (kind) {
			case "has_trait" -> made.addProperty(kind, one(TRAITS));
			case "holder" -> made.addProperty(kind, holderState());
			case "target" -> made.addProperty(kind, one(STATES));
			case "biome" -> made.add(kind, listed(BIOMES));
			case "dimension" -> made.add(kind, listed(DIMENSIONS));
			case "block_type" -> made.add(kind, idsOf(BuiltInRegistries.BLOCK, BLOCKS));
			case "target_type" -> made.add(kind, idsOf(BuiltInRegistries.ENTITY_TYPE, ENTITIES));
			case "item_type" -> made.add(kind, idsOf(BuiltInRegistries.ITEM, ITEMS));
			case "most_counted" -> made.addProperty(kind, perType().orElseThrow().name());
			case "requirements" -> made.add(kind, JsonParser.parseString(one(REQUIREMENTS)));
			case "chance" -> made.add(kind, number(0, 1, 1, false));
			case "from" -> {
				source(made);
				List<String> bounds = List.of("at_least", "at_most", "above", "below");
				for (int i = this.random.nextInt(2); i >= 0; i--) {
					made.add(one(bounds), still(0, 20, Float.MAX_VALUE, false));
				}
			}
			default -> made.add(kind, checks(depth - 1));
			}
			return made;
		}

		private Optional<Counter> perType() {
			return this.counted.stream().filter(Counter::perType).findFirst();
		}

		// ---- numbers ----

		/** Something in the game that a number can follow, during any of the effect's events. */
		private void source(JsonObject into) {
			List<String> sources = new ArrayList<>(SOURCES);
			sources.addAll(NEARBY);
			if (WITH_TARGET.containsAll(this.on)) {
				sources.addAll(TARGET_SOURCES);
			}
			if (WITH_DAMAGE.containsAll(this.on)) {
				sources.add("damage");
			}
			if (!this.counted.isEmpty()) {
				sources.add("counter");
			}
			String source = one(sources);
			into.addProperty("from", source);
			if (source.equals("counter")) {
				Counter counter = one(List.copyOf(this.counted));
				into.addProperty("counter", counter.name());
				if (counter.perType()) {
					into.addProperty("per_type", true);
				}
			} else if (source.startsWith("trait_")) {
				if (this.random.nextBoolean()) {
					into.addProperty("trait", one(TRAITS));
				}
			} else if (this.random.nextBoolean() && (NEARBY.contains(source) || source.equals("target_crowd"))) {
				into.add("radius", still(1, 8, 64, false));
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

		/** Mostly from {@code min} to {@code max}, and now and then as far as {@code most}, or as far below 0 if it goes there. */
		private float rolled(float min, float max, float most) {
			if (most <= max || this.random.nextInt(25) > 0) {
				return between(min, max);
			}
			float far = this.random.nextInt(4) == 0 ? most : Math.min(most, (float) Math.pow(10, this.random.nextInt(8)));
			return min < 0 && this.random.nextBoolean() ? -far : Math.max(min, far);
		}

		/** A number in any of the ways to write one. */
		private JsonElement number(float min, float max, float most, boolean bounded) {
			if (this.random.nextInt(4) > 0) {
				return still(min, max, most, bounded);
			}
			JsonObject live = new JsonObject();
			source(live);
			maybe(() -> live.add("power", still(0, 2, Float.MAX_VALUE, false)));
			maybe(() -> live.add("times", still(-1, 2, Float.MAX_VALUE, false)));
			maybe(() -> live.add("plus", still(-1, 2, Float.MAX_VALUE, false)));
			maybe(() -> live.add("min", still(min, max, most, true)));
			if (bounded || this.random.nextInt(4) > 0) {
				live.add("max", still(min, max, most, true));
			}
			return live;
		}

		/** One that the level alone decides. */
		private JsonElement still(float min, float max, float most, boolean bounded) {
			switch (this.random.nextInt(3)) {
			case 0 -> {
				return new JsonPrimitive(rolled(min, max, most));
			}
			case 1 -> {
				JsonArray values = new JsonArray();
				for (int i = this.random.nextInt(4); i >= 0; i--) {
					values.add(rolled(min, max, most));
				}
				return values;
			}
			default -> {
				float base = between(min, max);
				JsonObject growing = new JsonObject();
				growing.addProperty("base", base);
				if (this.random.nextBoolean()) {
					// Stays in range at every level.
					growing.addProperty("per_level", (between(min, max) - base) / (this.steps + 1));
					return growing;
				}
				// These leave it, which is what the bounds are for.
				if (this.random.nextInt(4) == 0) {
					change(growing, "per_level");
				} else {
					JsonArray changes = new JsonArray();
					for (int i = this.random.nextInt(3); i >= 0; i--) {
						JsonObject change = new JsonObject();
						change(change, "amount");
						changes.add(change);
					}
					growing.add("per_level", changes);
				}
				growing.addProperty("min", min);
				growing.addProperty("max", max);
				return growing;
			}
			}
		}

		private void change(JsonObject into, String amount) {
			into.addProperty(amount, rolled(-1, 3, 1_000_000));
			maybe(() -> into.addProperty("operation", one(OPERATIONS)));
		}

		private Effect level(String key, float min, float max) {
			float most = MOST.getOrDefault(key, Float.MAX_VALUE);
			return put(key, number(min, max, most, false)).shows(key);
		}

		private Effect chance(String key) {
			return put(key, number(0, 1, 1, false)).shows(key);
		}

		/** Lets the description show the number at {@code key}. */
		private Effect shows(String key) {
			this.shown.remove(key);
			this.shown.remove(key + "_max");
			if (!(this.json.get(key) instanceof JsonObject object) || !object.has("from")) {
				return word(key);
			}
			return object.has("max") ? word(key + "_max") : this;
		}

		private Effect word(String key) {
			this.shown.add(key);
			return this;
		}

		// ---- what several types have ----

		/** What writes to the gear cannot do so on every tick. */
		private Effect paced() {
			if (this.on.contains(On.HOLD)) {
				put("interval", still(0.5f, 1, Float.MAX_VALUE, true)).shows("interval");
			}
			return this;
		}

		private void count() {
			boolean perType = WITH_TARGET.containsAll(this.on) && this.random.nextBoolean();
			String name = one(List.of("a", "b", "c", "hits_" + this.random.nextInt(100)));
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
			maybe(() -> pick("tooltip", "{count} counted", "{most}: {count}", this.shown.contains("max") ? "{count} of {max}" : "{count}"))
					.maybe(() -> pick("tooltip_zero", "nothing yet", "{count}"));
			paced();
			this.counted.add(new Counter(name, perType));
		}

		/** @param optional whether the effect can do without one */
		private Effect direction(boolean optional) {
			if (optional && this.random.nextInt(4) == 0) {
				return this;
			}
			return pick("direction", this.target == Target.HOLDER ? List.of("look", "up", "down") : List.of("look", "away", "up", "down"));
		}

		private Effect shape(boolean required) {
			String shape = one(SHAPES);
			if (required || this.random.nextInt(4) > 0) {
				this.json.addProperty("shape", shape);
			} else {
				shape = "box";
			}
			switch (shape) {
			case "line" -> maybe(() -> level("length", 0, 4));
			case "vein", "tree" -> maybe(() -> level("reach", 0, 4));
			default -> {
				// A nearby target may have the same field, and the smaller limit is for both.
				if (this.json.has("radius") || this.random.nextBoolean()) {
					put("radius", number(0, 2, 16, false)).shows("radius");
				}
				if (shape.equals("area")) {
					maybe(() -> level("depth", 0, 3));
				}
			}
			}
			maybe(() -> pick("center", "block", "feet", "below")).maybe(() -> blocks("blocks")).maybe(() -> blocks("except"));
			maybe(() -> put("max", number(1, 12, 4096, false)).shows("max"));
			return keep("power", "keep_size");
		}

		private void group(boolean one) {
			JsonArray effects = new JsonArray();
			int count = 1 + this.random.nextInt(this.random.nextInt(8) == 0 ? 6 : 3);
			while (effects.size() < count) {
				Effect effect = effect(this, this.inert);
				if (effect == null) {
					continue;
				}
				if (one && !effects.isEmpty()) { // the first keeps its 1: not all of them can be 0
					effect.maybe(() -> effect.level("weight", 0, 3));
				}
				for (String number : effect.shown) {
					word(effects.size() + "." + number);
				}
				effects.add(effect.json);
			}
			this.json.add("effects", effects);
		}

		/** The fields that change an amount. */
		private Effect change() {
			return some(() -> level("multiply", 0, 3), () -> chance("reduce"), () -> level("add", -3, 3), () -> level("max", 0, 9));
		}

		private void shareOrAmount() {
			some(() -> level("share", 0, 2), () -> level("amount", 0, 6));
		}

		// ---- fields ----

		private Effect put(String key, JsonElement value) {
			this.json.add(key, value);
			return this;
		}

		private Effect maybe(Runnable field) {
			if (this.random.nextBoolean()) {
				field.run();
			}
			return this;
		}

		private Effect rarely(Runnable field) {
			if (this.random.nextInt(5) == 0) {
				field.run();
			}
			return this;
		}

		/** At least one of them. */
		private Effect some(Runnable... fields) {
			int sure = this.random.nextInt(fields.length);
			for (int i = 0; i < fields.length; i++) {
				if (i == sure || this.random.nextInt(3) == 0) {
					fields[i].run();
				}
			}
			return this;
		}

		private Effect flag(String key) {
			return flag(key, this.random.nextBoolean());
		}

		private Effect flag(String key, boolean value) {
			return maybe(() -> this.json.addProperty(key, value));
		}

		/** Now and then, the gear keeps what it was made with, if nothing else is stored there. */
		private Effect keep(String stored, String key) {
			rarely(() -> {
				if (this.kept.add(stored)) {
					this.json.addProperty(key, true);
				}
			});
			return this;
		}

		private Effect pick(String key, String... options) {
			return pick(key, List.of(options));
		}

		private Effect pick(String key, List<String> options) {
			this.json.addProperty(key, one(options));
			return this;
		}

		private Effect json(String key, String value) {
			return put(key, JsonParser.parseString(value));
		}

		private Effect pickJson(String key, List<String> options) {
			return json(key, one(options));
		}

		/** Half of the time one of {@code usual}, and else anything there is. */
		private String idOf(Registry<?> registry, List<String> usual) {
			return this.random.nextBoolean() ? one(usual)
					: registry.getRandom(this.random).orElseThrow().unwrapKey().orElseThrow().identifier().toString();
		}

		private Effect id(String key, Registry<?> registry, String... usual) {
			this.json.addProperty(key, idOf(registry, List.of(usual)));
			return this;
		}

		private JsonElement idsOf(Registry<?> registry, List<String> usual) {
			return listed(Stream.generate(() -> idOf(registry, usual)).limit(3).toList());
		}

		/** One of them, or a list. */
		private JsonElement listed(Collection<String> options) {
			List<String> all = List.copyOf(options);
			if (this.random.nextInt(4) > 0) {
				return new JsonPrimitive(one(all));
			}
			JsonArray some = new JsonArray();
			for (int i = this.random.nextInt(3); i >= 0; i--) {
				some.add(one(all));
			}
			return some;
		}

		private Effect ids(String key, Registry<?> registry, List<String> usual) {
			return put(key, idsOf(registry, usual));
		}

		private Effect blocks(String key) {
			return ids(key, BuiltInRegistries.BLOCK, BLOCKS);
		}

		private Effect effect(String key) {
			return id(key, BuiltInRegistries.MOB_EFFECT, "minecraft:slowness", "minecraft:speed", "minecraft:instant_damage",
					"minecraft:absorption").word(key);
		}

		private Effect sound(String key) {
			return id(key, BuiltInRegistries.SOUND_EVENT, "minecraft:block.anvil.land", "minecraft:entity.cow.ambient");
		}
	}
}
