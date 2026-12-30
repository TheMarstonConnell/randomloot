package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.marston.randomloot.loot.modifiers.BlockEffects.Shape;
import dev.marston.randomloot.loot.modifiers.Trigger.Target;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;

/**
 * The building blocks of traits as a page for players, TRAIT_BLOCKS.md: a plain sentence for
 * each, an example to copy, and the mod's own traits that use it. TRAITS.md has every field.
 *
 * <p>The words are here, and what there is to describe comes from the game. {@link #render}
 * fails on a block without an entry or an entry without a block, and the
 * {@code trait_blocks_load} gametest loads every example and every value in the tables.
 */
public final class TraitBlocks {
	private static final String TRAIT_FOLDER = "common/src/main/resources/data/randomloot/randomloot/trait/";

	/** One that needs no other entity, so that it works on any event. */
	private static final String REQUIREMENT = "{ \"type\": \"minecraft:weather_check\", \"thundering\": true }";

	private record Effect(String text, String example) {
	}

	private final Map<String, Map<String, Effect>> effects = new LinkedHashMap<>();
	private final Map<String, String> traits = new LinkedHashMap<>();
	private final Map<String, String> examples = new LinkedHashMap<>();
	private final StringBuilder page = new StringBuilder();
	private Map<String, Effect> section = Map.of();

	private TraitBlocks() {
		section("Damage");
		effect("bonus_damage", "Deals extra damage: a share of the weapon's damage, a fixed amount, or both.",
				"'on': 'hit', 'share': 0.25");
		effect("change_damage", "Changes the hit itself. Use it to multiply, add to, limit or cancel damage. `hit` is what you deal, `hurt` is what you take.",
				"'on': 'hurt', 'multiply': 0.5, 'chance': 0.2");
		effect("combo", "More damage for attacks in quick succession.", "'share': 0.1, 'seconds': 2");
		effect("crowd_bonus", "More damage for each nearby mob of the same kind.", "'per_mob': 0.05, 'max': 0.5");
		effect("low_health_bonus", "More damage the lower your health is.", "'scale': 0.5");
		effect("most_killed_bonus", "More damage to the kind of mob the weapon has killed most.", "'share': 0.2");
		effect("owner_bonus", "More damage and mining speed for the gear's first owner.", "'damage': 0.2, 'speed': 0.2");
		effect("wear_bonus", "More damage and mining speed as the gear wears down.", "'damage': 0.5, 'speed': 0.5");
		effect("execute", "Kills the target. Say below what health with `when`.",
				"'on': 'hit', 'when': { 'from': 'target_health_share', 'at_most': 0.1 }");

		section("Protection");
		effect("reduce_damage", "Takes a share off the damage you take, and can be limited to one kind of damage. With `hit`, off what you deal.",
				"'share': 0.2, 'damage_type': '#minecraft:is_fire'");
		effect("reflect_damage", "Sends a share of the damage back at the attacker.", "'share': 0.25");

		section("Health, food and potion effects");
		effect("heal", "Restores health.", "'on': 'kill', 'target': 'holder', 'amount': 2");
		effect("apply_effect", "Gives any potion effect.",
				"'on': 'hit', 'effect': 'minecraft:slowness', 'seconds': 3");
		effect("remove_effect", "Takes a potion effect away.", "'on': 'eat', 'effect': 'minecraft:poison'");
		effect("extend_effects", "Potion effects last longer: slowly while you hold the gear, or at once on any other event.", "'multiplier': 1.5");
		effect("drain_food", "Uses up hunger.", "'on': 'use', 'points': 2");
		effect("well_fed", "Mine faster and hit harder while your hunger bar is at least half full. Below that you mine slower, unless `slow_when_hungry` is `false`. `hunger` moves the line.", "'share': 0.2");

		section("Doing things to a target");
		effect("ignite", "Sets on fire.", "'on': 'hit', 'seconds': 4");
		effect("knockback", "Throws back and up.", "'on': 'hit', 'strength': 1.5, 'lift': 0.5");
		effect("slam", "Slams into the ground.", "'on': 'hit'");
		effect("explode", "Makes an explosion.", "'on': 'kill', 'power': 2");
		effect("summon", "Spawns any entity. A `minecraft:lightning_bolt` strikes the target, and nobody else.", "'on': 'kill', 'chance': 0.1, 'entity': 'minecraft:bee'");

		section("Breaking blocks");
		effect("break_blocks", "Breaks more blocks at once in a [shape](#shapes-for-break_blocks).",
				"'on': 'block_break', 'shape': 'area', 'radius': 1");
		effect("mine_vein", "Breaks connected blocks of the same kind, while you crouch.", "'reach': 5");
		effect("mine_area", "Breaks a flat square, while you crouch. `blocks` limits it to some blocks.", "'radius': 1");
		effect("fell_tree", "Breaks the connected logs, or any other `blocks`.", "'max': 64");

		section("Drops and experience");
		effect("multiply_drops", "Drops more, less or nothing. Works with `block_break` and `kill`. Careful: blocks that players placed count too.",
				"'on': 'kill', 'times': 2");
		effect("replace_drops", "Drops another item instead. Works with `block_break` and `kill`.",
				"'on': 'kill', 'items': 'minecraft:rotten_flesh', 'with': 'minecraft:leather'");
		effect("add_drops", "Drops something extra. Works with `block_break` and `kill`.",
				"'on': 'kill', 'chance': 0.05, 'item': 'minecraft:emerald'");
		effect("smelt_drops", "Smelts what drops, or only some `items`.", "'items': '#minecraft:logs'");
		effect("pull_drops", "Brings what drops to you, or only some `items`.", "");
		effect("find_loot", "Drops loot from any loot table.",
				"'on': 'block_break', 'chance': 0.01, 'loot_table': 'minecraft:chests/simple_dungeon'");
		effect("block_experience", "Gives experience every few times it happens. Works with everything but `hold`.",
				"'on': 'block_break', 'blocks': 10, 'experience': 3");
		effect("pull_items", "Pulls in items lying nearby. `speed` is how hard.", "'on': 'hold', 'radius': 5, 'speed': 0.15");

		section("The world around you");
		effect("change_blocks", "Turns blocks into other blocks: the one you click or break, or the one somebody stands on, and those around it.",
				"'on': 'use_on_block', 'blocks': 'minecraft:stone', 'into': 'minecraft:gold_block', 'radius': 1, 'max': 5");
		effect("place_block", "Places a block where you right-click, while you crouch.", "'block': 'minecraft:torch', 'wall_block': 'minecraft:wall_torch'");
		effect("light_fire", "Lights a fire where you right-click, while you crouch. `block` picks another fire.", "'cost': 2, 'block': 'minecraft:soul_fire'");
		effect("bone_meal", "Grows a nearby plant.", "'on': 'hold', 'radius': 5, 'seconds': 10");
		effect("freeze_water", "Freezes the water under you, or turns other `blocks` `into` something. This one makes lava safe to walk on.", "'on': 'hold', 'radius': 2, 'blocks': 'minecraft:lava', 'into': 'minecraft:obsidian'");
		effect("highlight_blocks", "Makes blocks glow through walls.", "'on': 'hold', 'blocks': 'minecraft:diamond_ore', 'radius': 10, 'seconds': 5");

		section("Moving and shooting");
		effect("teleport", "Teleports the way you look.", "'on': 'use', 'distance': 8, 'cost': 10");
		effect("throw_fireball", "Throws a fireball.", "'on': 'use', 'power': 1, 'cost': 20");

		section("Stats and durability");
		effect("attribute", "Changes any attribute while the gear is in use, such as reach, speed, step height or maximum health. With `fluctuates`, the bonus changes every so many seconds.",
				"'attribute': 'minecraft:max_health', 'amount': 4");
		effect("stat_boost", "Raises a tool's mining speed or armor's defense, always.", "'share': 0.2");
		effect("unbreaking", "A chance to lose no durability. Add a `when` to limit it.", "'chance': 0.3");
		effect("self_repair", "Repairs the gear.", "'on': 'hold', 'interval': 60, 'points': 1");
		effect("damage_item", "Costs the gear durability.", "'on': 'hit', 'points': 2");

		section("Looks and sounds");
		effect("particles", "Shows particles.", "'on': 'hit', 'particle': { 'type': 'minecraft:crit' }");
		effect("play_sound", "Plays a sound.", "'on': 'kill', 'sound': 'minecraft:entity.player.levelup'");

		section("Combining and going further");
		effect("run_all", "Does several effects together, behind one roll of the chance.",
				"'on': 'hit', 'chance': 0.2, 'effects': [{ 'type': 'ignite', 'seconds': 4 }, { 'type': 'slam' }]");
		effect("pick_one", "Does one of several effects at random. A higher `weight` makes one more likely.",
				"'on': 'hit', 'effects': [{ 'type': 'ignite', 'seconds': 4, 'weight': 3 }, { 'type': 'summon', 'entity': 'minecraft:lightning_bolt' }]");
		effect("count", "Remembers a number on the gear, for other effects of the trait to use.",
				"'on': 'kill', 'counter': 'kills', 'max': 10, 'tooltip': 'Kills: {count}'");
		effect("run_function", "Runs your own `.mcfunction`, for anything there is no block for.",
				"'on': 'hit', 'function': 'mypack:my_function'");

		trait("The simplest kind: one event, one effect.", """
				{
				  "name": "Toxic",
				  "color": "green",
				  "description": "Poisons the target for {seconds} seconds.",
				  "fits": ["#weapons"],
				  "effects": [
				    { "type": "apply_effect", "on": "hit", "effect": "minecraft:poison", "seconds": 4 }
				  ]
				}""");
		trait("With levels, a chance and a condition. It only works at night, and the chance doubles each level: 10%, 20%, 40%. The `operation` says how a level changes the number, and without one it adds. See [numbers](#numbers).", """
				{
				  "name": "Moonlit",
				  "color": "blue",
				  "description": "{chance:percent}% chance at night to heal when you hit.",
				  "fits": ["#weapons"],
				  "levels": { "max": 3 },
				  "effects": [
				    { "type": "heal", "on": "hit", "target": "holder", "amount": 2, "when": "night",
				      "chance": { "base": 0.1, "per_level": 1, "operation": "add_multiplied_total" } }
				  ]
				}""");
		trait("Two effects that work together. Kills build up a charge, and your next hit after a jump spends it.", """
				{
				  "name": "Pent Up",
				  "color": "gold",
				  "description": "Each kill stores power. Hit in the air to release it.",
				  "fits": ["sword"],
				  "effects": [
				    { "type": "count", "on": "kill", "counter": "power", "max": 5, "tooltip": "Power: {count}" },
				    { "type": "bonus_damage", "on": "hit", "when": "airborne",
				      "amount": { "from": "counter", "counter": "power", "times": 2 } },
				    { "type": "count", "on": "hit", "when": "airborne", "counter": "power", "set": 0 }
				  ]
				}""");
		trait("A set bonus: speed while you wear three pieces with this trait.", """
				{
				  "name": "Pack Runner",
				  "color": "aqua",
				  "description": "Wear three pieces to run faster.",
				  "fits": ["#armor"],
				  "effects": [
				    { "type": "apply_effect", "on": "hold", "interval": 1, "effect": "minecraft:speed", "seconds": 2,
				      "when": ["first_of_set", { "from": "trait_pieces", "at_least": 3 }] }
				  ]
				}""");
	}

	private void section(String name) {
		this.section = new LinkedHashMap<>();
		this.effects.put(name, this.section);
	}

	/** @param fields everything of the example but its type, with ' for " */
	private void effect(String type, String text, String fields) {
		String example = "{ 'type': '" + type + "'" + (fields.isEmpty() ? "" : ", " + fields) + " }";
		this.section.put(type, new Effect(text, example.replace('\'', '"')));
	}

	private void trait(String text, String definition) {
		this.traits.put(text, definition);
	}

	/** A definition for every example and every value on the page, by a name for it. */
	public static Map<String, String> examples() {
		TraitBlocks blocks = new TraitBlocks();
		blocks.write(Modifier::name);
		return blocks.examples;
	}

	/** Keeps {@code effect} for {@link #examples}, in a trait of its own. */
	private void loads(String effect) {
		loadsTrait("{ \"name\": \"X\", \"description\": \"x\", \"fits\": [\"#any\"], \"effects\": [" + effect + "] }");
	}

	private void loadsTrait(String definition) {
		this.examples.put("example" + this.examples.size(), definition);
	}

	/** Keeps {@code fields} as part of an effect that can happen on {@code on}. */
	private void loadsWith(String on, String fields) {
		loads(heal(on, fields));
	}

	private static String heal(String on, String fields) {
		return "{ \"type\": \"heal\", \"on\": \"" + on + "\", \"target\": \"holder\", " + fields + " }";
	}

	/**
	 * The page.
	 *
	 * @param name what the docs call a trait
	 * @throws IllegalStateException when a block has no entry, or an entry no block
	 */
	public static String render(Function<Modifier, String> name) {
		TraitBlocks blocks = new TraitBlocks();
		blocks.write(name);
		return blocks.page.toString();
	}

	private void write(Function<Modifier, String> name) {
		line("# Trait Building Blocks");
		line("");
		line("Everything you can build a trait from, with an example of each to copy. You need no code, only a datapack.");
		line("");
		line("This page keeps it short. [TRAITS.md](TRAITS.md) has the details: how to set up the pack, every field, and what to do when something is wrong.");
		line("");
		line("- [How a trait works](#how-a-trait-works)");
		line("- [Whole traits to start from](#whole-traits-to-start-from)");
		line("- [When: events](#when-events)");
		line("- [Who: targets](#who-targets)");
		line("- [Only if: conditions](#only-if-conditions)");
		line("- [Numbers](#numbers)");
		line("- [What: effects](#what-effects)");
		line("");

		line("## How a trait works");
		line("");
		line("A trait is a list of effects. Each effect answers four questions:");
		line("");
		line("| Question | Field | Example |");
		line("|---|---|---|");
		line("| **What** happens? | `type` | `\"type\": \"ignite\"` |");
		line("| **When** does it happen? | `on` | `\"on\": \"hit\"` |");
		line("| **Who** does it happen to? | `target` | `\"target\": \"nearby_monsters\"` |");
		line("| **Only if** what? | `chance`, `when` and others | `\"chance\": 0.5, \"when\": \"night\"` |");
		line("");
		line("Together: half the time, a hit at night sets every monster near you on fire.");
		line("");
		effectCode("{ \"type\": \"ignite\", \"on\": \"hit\", \"target\": \"nearby_monsters\", \"radius\": 5, \"chance\": 0.5, \"when\": \"night\", \"seconds\": 4 }");
		line("An effect goes inside the `effects` list of a trait, like the ones below.");
		line("");

		line("## Whole traits to start from");
		line("");
		line("Save one as `data/mypack/randomloot/trait/mytrait.json` in a datapack and run `/reload`. Then `/randomloot trait add mypack:mytrait` puts it on the gear in your hand.");
		line("");
		line("`fits` says which gear can have the trait: `pickaxe`, `axe`, `shovel`, `sword`, `helmet`, `chestplate`, `leggings`, `boots`, or a group: `#weapons`, `#mining_tools`, `#hand_held`, `#armor`, `#any`.");
		line("");
		this.traits.forEach((text, definition) -> {
			line(text);
			line("");
			loadsTrait(definition);
			code(definition);
		});

		line("## When: events");
		line("");
		line("Use these for `on`. A list, such as `[\"hit\", \"kill\"]`, means any of them.");
		line("");
		table("`on`", "When it happens", On.values(), Map.ofEntries(
				Map.entry("hit", "You hit something."),
				Map.entry("kill", "You kill something."),
				Map.entry("block_break", "You break a block."),
				Map.entry("use", "You right-click."),
				Map.entry("use_on_block", "You right-click a block."),
				Map.entry("hold", "All the time while you hold or wear the gear. Add an `interval` in seconds."),
				Map.entry("hurt", "You are about to take damage. Armor only."),
				Map.entry("shield_block", "Your shield stops damage."),
				Map.entry("jump", "You jump."),
				Map.entry("land", "You land."),
				Map.entry("sneak", "You start to sneak."),
				Map.entry("unsneak", "You stop sneaking."),
				Map.entry("eat", "You finish eating or drinking."),
				Map.entry("equip", "You take the gear in hand or put it on."),
				Map.entry("critical_hit", "You land a critical hit."),
				Map.entry("low_health", "Your health drops below 30%. Set another line with `health_below`."),
				Map.entry("death", "You are about to die. If you `heal` the `holder` now, you live."),
				Map.entry("item_break", "The gear is about to break. If you `self_repair` it now, it does not."),
				Map.entry("level_up", "The gear gains a level."),
				Map.entry("pickup", "You pick up an item."),
				Map.entry("pickup_experience", "You pick up an experience orb."),
				Map.entry("enter_biome", "You come into another biome."),
				Map.entry("enter_dimension", "You come into another dimension."),
				Map.entry("sleep", "You get up after a full night's sleep."),
				Map.entry("fish", "You catch something with a fishing rod."),
				Map.entry("breed", "You breed two animals."),
				Map.entry("trade", "You trade with a villager."),
				Map.entry("custom", "Somebody runs `/randomloot trigger <players> <name>`. Name it with `custom_event`.")),
				value -> loadsWith(value, "\"amount\": 1" + (value.equals("custom") ? ", \"custom_event\": \"mypack:thing\"" : "")));
		line("`custom` lets anything that can run a command set off a trait: a function, a command block, an advancement or a quest. This one answers `/randomloot trigger @a mypack:blessing`:");
		line("");
		effectCode("{ \"type\": \"heal\", \"on\": \"custom\", \"custom_event\": \"mypack:blessing\", \"amount\": 10 }");

		line("## Who: targets");
		line("");
		line("Use these for `target`. Left out, it is whoever you hit or killed, and otherwise you. The nearby ones need a `radius` in blocks.");
		line("");
		table("`target`", "Who it is", Target.values(), Map.of(
				"holder", "You.",
				"target", "Whoever you hit or killed, who hurt you, whom you traded with, or the baby you bred.",
				"nearby_monsters", "Every monster near you.",
				"nearby_players", "Every other player near you.",
				"nearby_entities", "Every other living thing near you."),
				value -> loads("{ \"type\": \"ignite\", \"on\": \"hit\", \"seconds\": 4, \"target\": \"" + value + "\""
						+ (value.startsWith("nearby") ? ", \"radius\": 5" : "") + " }"));
		line("Some effects are choosy. `bonus_damage` and `execute` never happen to you, so on an event such as `jump` give them a nearby target. The other damage bonuses are the same. `count` and `damage_item` are always about you and your gear.");
		line("");

		line("## Only if: conditions");
		line("");
		line("Add any of these to an effect. All of them have to hold. `stat_boost` takes none, `unbreaking` only `when`, and `attribute` only `when` and `requirements`.");
		line("");
		line("| Field | What it does | Example |");
		line("|---|---|---|");
		condition("chance", "Happens only some of the time.", "hit", "0.25", " is 25%");
		condition("cooldown", "Waits this many seconds before it can happen again.", "hit", "10", "");
		condition("charge", "Charges up for this many seconds first, and again after each time. The gear shows how full it is.", "hit", "10", "");
		condition("interval", "With `hold`: happens once in this many seconds.", "hold", "5", "");
		condition("every", "Happens every so many times.", "hit", "10", " is every 10th hit");
		condition("target_type", "Only for these mobs.", "hit", "\"minecraft:zombie\"", "");
		condition("block_type", "Only for these blocks: the one you broke or clicked, or else the one you stand on.", "block_break", "\"#minecraft:logs\"", "");
		condition("when", "Only in one of the states below.", "hit", "\"crouching\"", "");
		condition("requirements", "Any vanilla [loot condition](https://minecraft.wiki/w/Predicate).", "hit",
				REQUIREMENT, "");
		line("");
		table("`when`", "It holds when", Conditions.When.values(), Map.ofEntries(
				Map.entry("always", "Always."),
				Map.entry("crouching", "You crouch."),
				Map.entry("standing", "You do not crouch."),
				Map.entry("sprinting", "You sprint."),
				Map.entry("airborne", "You are in the air."),
				Map.entry("full_health", "Your health is full."),
				Map.entry("on_fire", "You are on fire."),
				Map.entry("in_water", "You are in water."),
				Map.entry("underwater", "Your head is under water."),
				Map.entry("in_rain", "Rain falls on you."),
				Map.entry("day", "It is day."),
				Map.entry("night", "It is night."),
				Map.entry("clear", "The weather is clear."),
				Map.entry("raining", "It rains or snows somewhere in the world."),
				Map.entry("thundering", "There is a thunderstorm."),
				Map.entry("first_of_set", "This is the first of your pieces with the trait. Use it so a set bonus comes once.")),
				value -> loadsWith("hit", "\"amount\": 1, \"when\": \"" + value + "\""));
		line("`when` can also ask a question:");
		line("");
		line("| Write | It holds when |");
		line("|---|---|");
		Map<String, String[]> questions = new LinkedHashMap<>();
		questions.put("from", new String[] { "{ \"from\": \"health\", \"below\": 10 }", "A [number from the game](#numbers) is `below`, `above`, `at_least` or `at_most` something." });
		questions.put("not", new String[] { "{ \"not\": \"in_water\" }", "The thing inside does not hold." });
		questions.put("any_of", new String[] { "{ \"any_of\": [\"crouching\", \"in_rain\"] }", "At least one of the list holds." });
		questions.put("all_of", new String[] { "{ \"all_of\": [\"crouching\", \"in_rain\"] }", "All of the list hold." });
		questions.put("has_trait", new String[] { "{ \"has_trait\": \"veiny\" }", "The same gear also has that trait." });
		questions.put("chance", new String[] { "{ \"chance\": 0.5 }", "A roll succeeds." });
		questions.put("target", new String[] { "{ \"target\": \"full_health\" }", "The target is in that state, any of the ones above but `first_of_set`. For a hit, `full_health` is from before it landed." });
		questions.put("holder", new String[] { "{ \"holder\": \"full_health\" }", "You are in that state. The same as writing just the state." });
		questions.put("target_type", new String[] { "{ \"target_type\": \"minecraft:zombie\" }", "The mob is of that kind." });
		questions.put("block_type", new String[] { "{ \"block_type\": \"minecraft:stone\" }", "The block is of that kind." });
		questions.put("biome", new String[] { "{ \"biome\": \"#minecraft:is_ocean\" }", "You are in one of these biomes." });
		questions.put("dimension", new String[] { "{ \"dimension\": \"minecraft:the_nether\" }", "You are in one of these dimensions." });
		questions.put("item_type", new String[] { "{ \"item_type\": \"minecraft:cod\" }", "The item is of that kind. For `eat`, `pickup`, `fish` and `trade`." });
		questions.put("requirements", new String[] { "{ \"requirements\": " + REQUIREMENT + " }", "The loot condition passes. This one needs a thunderstorm." });
		same("questions for when", Check.KINDS, questions.keySet());
		questions.forEach((kind, question) -> {
			line("| `" + question[0] + "` | " + question[1] + " |");
			loadsWith(kind.equals("item_type") ? "fish" : "hit", "\"amount\": 1, \"when\": " + question[0]);
		});
		line("");

		line("## Numbers");
		line("");
		line("Almost every number can be written in any of these ways:");
		line("");
		line("| Write | What you get |");
		line("|---|---|");
		number("5", "Always 5.");
		number("{ \"base\": 5, \"per_level\": 2 }", "Each level adds 2: 5, 7, 9. The same as `\"operation\": \"add_value\"`.");
		number("{ \"base\": 4, \"per_level\": 0.5, \"operation\": \"add_multiplied_base\" }", "Each level adds half of the base: 4, 6, 8.");
		number("{ \"base\": 4, \"per_level\": 0.5, \"operation\": \"add_multiplied_total\", \"max\": 20 }", "Each level is half more than the last: 4, 6, 9, 13.5, and never above 20.");
		number("{ \"base\": 4, \"per_level\": [{ \"amount\": 1 }, { \"amount\": 0.5, \"operation\": \"add_multiplied_base\" }] }", "Both at once: add 1, then half more: 4, 7.5, 12.");
		number("[5, 8, 20]", "One number for each level.");
		number("{ \"from\": \"missing_health\", \"times\": 0.5, \"max\": 5 }", "Follows the game: here, more the more you are hurt, up to 5.");
		number("{ \"from\": \"nearby_monsters\", \"radius\": 10 }", "Counts what is near you.");
		number("{ \"from\": \"trait_level\", \"trait\": \"veiny\" }", "Reads another trait on the same gear. Without `trait`, it is this one.");
		line("");
		line("The `operation` says what each level does with `per_level`. They are the ones Minecraft's attributes use. The numbers here are for a `base` of 4 and a `per_level` of 0.5:");
		line("");
		table("`operation`", "What each level does", Operation.values(), Map.of(
				"add_value", "Adds the number: 4, 4.5, 5, 5.5. This is what you get without an `operation`.",
				"add_multiplied_base", "Adds that share of the `base`, so always the same step: 4, 6, 8, 10.",
				"add_multiplied_total", "Multiplies what the last level had by 1 plus the number, so the steps keep growing: 4, 6, 9, 13.5."),
				value -> loadsWith("hit", "\"amount\": { \"base\": 4, \"per_level\": 0.5, \"operation\": \"" + value + "\" }"));
		line("These are the numbers `from` can follow. The `target_` ones and `damage` need another entity, as with `hit`.");
		line("");
		table("`from`", "What it is", LiveValue.Source.values(), Map.ofEntries(
				Map.entry("health", "Your health. A heart is 2."),
				Map.entry("max_health", "Your health when full."),
				Map.entry("missing_health", "How much health you have lost."),
				Map.entry("health_share", "Your health from 0 to 1."),
				Map.entry("hunger", "Your food, from 0 to 20."),
				Map.entry("armor", "Your armor points."),
				Map.entry("experience_level", "Your experience level."),
				Map.entry("height", "How high up you are."),
				Map.entry("light", "How bright it is, from 0 to 15."),
				Map.entry("fall_distance", "How far you have fallen."),
				Map.entry("durability", "The durability the gear has left."),
				Map.entry("durability_used", "How worn the gear is, from 0 to 1."),
				Map.entry("trait_level", "The trait's level, or that of another one named by `trait`."),
				Map.entry("trait_pieces", "How many of your pieces have the trait, or the one named by `trait`."),
				Map.entry("trait_levels", "The trait's levels on all your pieces, added up."),
				Map.entry("random", "A random number from 0 to 1."),
				Map.entry("damage", "The damage of the hit."),
				Map.entry("amount", "How much of the event there was: the damage, blocks fallen, items or experience picked up, the gear's new level, or the number of a `custom` event."),
				Map.entry("gear_level", "The level of the gear itself."),
				Map.entry("target_health", "The target's health."),
				Map.entry("target_max_health", "The target's health when full."),
				Map.entry("target_missing_health", "How much health the target has lost."),
				Map.entry("target_health_share", "The target's health from 0 to 1."),
				Map.entry("target_armor", "The target's armor points."),
				Map.entry("target_distance", "How far away the target is."),
				Map.entry("nearby_monsters", "How many monsters are near you. Add a `radius`."),
				Map.entry("nearby_players", "How many other players are near you. Add a `radius`."),
				Map.entry("nearby_entities", "How many living things are near you. Add a `radius`."),
				Map.entry("counter", "A number that `count` remembers. Name it with `counter`.")),
				value -> {
					if (value.equals("counter")) {
						// Reading a counter needs something that counts it.
						loads(heal("hit", "\"amount\": { \"from\": \"counter\", \"counter\": \"x\" }")
								+ ", { \"type\": \"count\", \"on\": \"hit\", \"counter\": \"x\" }");
					} else {
						loadsWith("hit", "\"amount\": { \"from\": \"" + value + "\"" + (value.startsWith("nearby") ? ", \"radius\": 5" : "") + " }");
					}
				});

		line("## What: effects");
		line("");
		line("Almost every effect works on any event: add an `on`. An example without one does its usual thing. The ones that say \"while you crouch\" only need that on their usual event, until you add a `when`. Most effects also take a `cost`: the durability the gear pays each time.");
		line("");
		line("Only a few are tied to something: `change_damage` and `reduce_damage` to `hit` and `hurt`, the three `_drops` effects that say so to `block_break` and `kill`, and `attribute`, `stat_boost` and `unbreaking` to the gear being in use.");
		line("");
		line("\"See it in\" links to traits of the mod that use the block. Their files are good ones to copy from.");
		line("");
		for (String section : this.effects.keySet()) {
			line("- [" + section + "](#" + anchor(section) + ")");
		}
		line("");
		Set<String> described = new TreeSet<>();
		Map<String, List<String>> uses = uses(name);
		this.effects.forEach((section, effects) -> {
			line("### " + section);
			line("");
			effects.forEach((type, effect) -> {
				described.add(type);
				line("**`" + type + "`**: " + effect.text()
						+ (uses.containsKey(type) ? " See it in " + String.join(", ", uses.get(type)) + "." : ""));
				line("");
				effectCode(effect.example());
			});
		});
		same("effect types", TraitEffectTypes.names(), described);

		line("### Shapes for `break_blocks`");
		line("");
		Map<String, String[]> shapes = new LinkedHashMap<>();
		shapes.put("vein", new String[] { "\"reach\": 5", "Connected blocks of the same kind." });
		shapes.put("tree", new String[] { "\"reach\": 32", "Connected logs, upwards." });
		shapes.put("area", new String[] { "\"radius\": 1, \"depth\": 2", "A square in front of you, here 3x3 and 2 deep." });
		shapes.put("line", new String[] { "\"length\": 5", "A straight tunnel." });
		same("shapes", names(Shape.values()), shapes.keySet());
		line("| What it breaks | Write |");
		line("|---|---|");
		shapes.forEach((shape, text) -> {
			String fields = "\"shape\": \"" + shape + "\", " + text[0];
			line("| " + text[1] + " | `" + fields + "` |");
			loads("{ \"type\": \"break_blocks\", \"on\": \"block_break\", " + fields + " }");
		});
	}

	private void condition(String field, String text, String on, String value, String after) {
		String example = "\"" + field + "\": " + value;
		line("| `" + field + "` | " + text + " | `" + example + "`" + after + " |");
		loadsWith(on, "\"amount\": 1, " + example);
	}

	private void number(String example, String text) {
		line("| `" + example + "` | " + text + " |");
		loadsWith("hit", "\"amount\": " + example);
	}

	private static Set<String> names(Enum<?>[] values) {
		return Arrays.stream(values).map(value -> value.name().toLowerCase(Locale.ROOT)).collect(Collectors.toCollection(LinkedHashSet::new));
	}

	/** The mod's own traits that use each effect type, as links to their files. */
	private static Map<String, List<String>> uses(Function<Modifier, String> name) {
		Map<String, List<String>> uses = new TreeMap<>();
		new TreeMap<>(ModifierRegistry.builtIn()).forEach((tag, declaration) -> {
			Set<String> types = new TreeSet<>();
			collectTypes(declaration.source.getAsJsonObject().getAsJsonArray("effects"), types);
			String link = "[" + name.apply(declaration.create()) + "](" + TRAIT_FOLDER + tag + ".json)";
			types.forEach(type -> uses.computeIfAbsent(type, key -> new ArrayList<>()).add(link));
		});
		return uses;
	}

	private static void collectTypes(JsonArray effects, Set<String> types) {
		for (JsonElement element : effects) {
			JsonObject effect = element.getAsJsonObject();
			types.add(effect.get("type").getAsString());
			if (effect.has("effects")) {
				collectTypes(effect.getAsJsonArray("effects"), types);
			}
		}
	}

	/** One row for each of the game's values, in the game's order. */
	private void table(String heading, String meaning, Enum<?>[] values, Map<String, String> texts, Consumer<String> loads) {
		Set<String> names = names(values);
		same(heading, names, texts.keySet());
		line("| " + heading + " | " + meaning + " |");
		line("|---|---|");
		names.forEach(value -> {
			line("| `" + value + "` | " + texts.get(value) + " |");
			loads.accept(value);
		});
		line("");
	}

	private static void same(String what, Set<String> inGame, Set<String> described) {
		if (!inGame.equals(described)) {
			Set<String> missing = new TreeSet<>(inGame);
			missing.removeAll(described);
			Set<String> gone = new TreeSet<>(described);
			gone.removeAll(inGame);
			throw new IllegalStateException("TraitBlocks, " + what + ": no entry for " + missing + ", and there is no " + gone);
		}
	}

	private static String anchor(String heading) {
		return heading.toLowerCase(Locale.ROOT).chars().filter(c -> Character.isLetterOrDigit(c) || c == ' ' || c == '-')
				.mapToObj(c -> c == ' ' ? "-" : String.valueOf((char) c)).collect(Collectors.joining());
	}

	private void effectCode(String effect) {
		loads(effect);
		code(effect);
	}

	private void code(String json) {
		line("```json");
		line(json);
		line("```");
		line("");
	}

	private void line(String text) {
		this.page.append(text).append('\n');
	}
}
