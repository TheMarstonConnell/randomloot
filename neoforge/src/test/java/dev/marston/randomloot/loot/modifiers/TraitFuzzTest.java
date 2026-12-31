package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import dev.marston.randomloot.gametest.TraitFuzz;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.util.TreeSet;
import java.util.TreeMap;
import java.util.Set;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Made-up trait definitions: valid ones have to load and survive being saved, broken ones have to say what is wrong. */
class TraitFuzzTest {

	/** All that the loader knows but may refuse in that place. Anything else has to come up. */
	private static final Pattern REFUSED = Pattern.compile("(attribute|change_durability): (cooldown|interval)"
			+ "|change_(damage|drops): interval|bonus_damage\\.target: holder|count\\.target: (?!holder).*"
			+ "|change_damage\\.on: (?!(hit|hurt)$).*|change_drops\\.on: (?!(block_break|kill)$).*|trait\\.color: §.");

	private static final int DEFINITIONS = 5000;
	private static final RegistryOps<JsonElement> OPS = RegistryOps.create(JsonOps.INSTANCE,
			RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));

	@AfterEach
	void restore() {
		ModifierRegistry.replace(ModifierRegistry.builtIn().values());
	}

	@Test
	void theGeneratorKnowsEveryEffectType() {
		assertEquals(TraitEffectTypes.names(), TraitFuzz.types());
	}

	@Test
	void validDefinitionsLoadAndSurviveBeingSaved() {
		RandomSource random = RandomSource.create(1);
		List<JsonObject> definitions = new ArrayList<>();
		List<TraitDeclaration> declarations = new ArrayList<>();
		for (int i = 0; i < DEFINITIONS; i++) {
			JsonObject json = TraitFuzz.definition(random);
			definitions.add(json);
			try {
				declarations.add(TraitDeclaration.read("fuzz:" + i, json, OPS, false));
			} catch (RuntimeException e) {
				throw new AssertionError("refused: " + e.getMessage() + "\n" + json, e);
			}
		}
		ModifierRegistry.replace(declarations);

		for (int i = 0; i < DEFINITIONS; i++) {
			String tag = "fuzz:" + i;
			String json = definitions.get(i).toString();
			Modifier client = TraitDeclaration.read(tag, definitions.get(i), OPS, true).create();
			Modifier trait = ModifierRegistry.getModifier(tag).granted(random);
			while (true) {
				CompoundTag saved = trait.toNBT();
				Modifier loaded = ModifierRegistry.loadModifier(tag, saved);
				assertEquals(saved, loaded.toNBT(), json);
				assertEquals(trait.name(), loaded.name(), json);
				assertEquals(trait.description(), loaded.description(), json);
				assertEquals(trait.description(), client.fromNBT(saved).description(), json);
				assertFalse(trait.description().contains("{"), json);
				if (!trait.canLevel()) {
					break;
				}
				trait.levelUp();
			}
		}
	}

	@Test
	void numbersThatMakeNoSenseAreRefused() {
		for (String[] wrong : new String[][] {
				{ "cost", "'type': 'teleport', 'distance': 5, 'cost': -1" },
				{ "cost", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': 1, 'cost': { 'base': 1, 'per_level': -1 }" },
				{ "cooldown", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': 1, 'cooldown': -1" },
				{ "interval", "'type': 'give', 'what': 'health', 'on': 'hold', 'amount': 1, 'interval': -1" },
				{ "amount", "'type': 'give', 'what': 'food', 'on': 'hit'" },
				{ "share", "'type': 'give', 'what': 'food', 'on': 'hit', 'amount': 1, 'share': 1" },
				{ "keep_amount", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': 1, 'keep_amount': true" },
				{ "text", "'type': 'message', 'on': 'hit', 'text': []" },
				{ "count", "'type': 'drop', 'on': 'hit', 'loot_table': 'minecraft:blocks/stone', 'count': 2" },
				{ "speed", "'type': 'pull_items', 'radius': 5, 'instant': true, 'speed': 1" },
				{ "amount", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': -1" },
				{ "every_tooltip", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': 1, 'every_tooltip': 'x'" },
				{ "amount.from", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': { 'from': 'nonsense' }" },
				{ "amount.tims", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': { 'from': 'health', 'tims': 2 }" },
				{ "type", "'type': 'give', 'what': 'health', 'on': 'jump', 'amount': { 'from': 'damage' }" },
				{ "type", "'type': 'give', 'what': 'health', 'on': 'hold', 'amount': 1, 'when': { 'from': 'target_health', 'below': 5 }" },
				{ "share", "'type': 'stat_boost', 'share': { 'from': 'health' }" },
				{ "per_type", "'type': 'count', 'on': 'jump', 'counter': 'x', 'per_type': true" },
				{ "when.most_counted", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': 1, 'when': { 'most_counted': 'x' }" },
				{ "health_below", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': 1, 'health_below': 0.5" },
				{ "custom_event", "'type': 'give', 'what': 'health', 'on': 'custom', 'amount': 1" },
				{ "into", "'type': 'change_blocks', 'on': 'jump'" },
				{ "power", "'type': 'summon', 'on': 'jump', 'entity': 'minecraft:cow', 'power': 1" },
				{ "strength", "'type': 'summon', 'on': 'jump', 'entity': 'minecraft:cow', 'strength': 1" },
				{ "direction", "'type': 'launch', 'on': 'jump', 'strength': 1, 'direction': 'left'" },
				{ "direction", "'type': 'launch', 'on': 'jump', 'strength': 1" },
				{ "direction", "'type': 'summon', 'on': 'jump', 'entity': 'minecraft:fireball'" },
				{ "into_blocks", "'type': 'teleport', 'distance': 5, 'into_blocks': true" },
				{ "distance", "'type': 'teleport', 'distance': 65" },
				{ "distance", "'type': 'teleport', 'distance': -65" },
				{ "radius", "'type': 'pull_items', 'radius': [65]" },
				{ "radius", "'type': 'change_blocks', 'on': 'jump', 'into': 'minecraft:stone', 'shape': 'disc', 'radius': 17" },
				{ "radius", "'type': 'break_blocks', 'shape': 'area', 'radius': 17" },
				{ "block_type", "'type': 'attribute', 'attribute': 'minecraft:max_health', 'amount': 1, 'block_type': 'minecraft:stone'" },
				{ "max", "'type': 'change_blocks', 'on': 'jump', 'into': 'minecraft:stone', 'max': 5000" },
				{ "target_radius", "'type': 'give', 'what': 'health', 'on': 'jump', 'amount': 1, 'target_radius': 5" },
				{ "within", "'type': 'bonus_damage', 'on': 'hit', 'share': 1, 'within': [2, 0]" },
				{ "charge", "'type': 'bonus_damage', 'on': 'hit', 'share': 1, 'within': 1, 'charge': 1" },
				{ "when.item_type", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': 1, 'when': { 'item_type': 'minecraft:coal' }" },
				{ "effects[0].type", "'type': 'run_all', 'on': 'hit', 'effects': [{ 'type': 'stat_boost', 'share': 1 }]" },
				{ "effects", "'type': 'pick_one', 'on': 'hit', 'effects': [{ 'type': 'give', 'what': 'health', 'amount': 1, 'weight': 0 }]" },
				{ "multiply", "'type': 'change_damage', 'on': 'hit'" },
				{ "on", "'type': 'change_damage', 'on': 'kill', 'multiply': 2" },
				{ "damage_type", "'type': 'change_damage', 'on': ['hit', 'hurt'], 'multiply': 2, 'damage_type': '#minecraft:is_fire'" },
				{ "times", "'type': 'change_drops', 'on': 'kill', 'times': -1" },
				{ "items", "'type': 'change_drops', 'on': 'kill', 'times': 2, 'items': 'minecraft:nonsense'" },
				{ "times", "'type': 'change_drops', 'on': 'kill'" },
				{ "multiply", "'type': 'change_durability'" },
				{ "interval", "'type': 'change_durability', 'reduce': 1, 'interval': 1" },
				{ "multiply", "'type': 'change_effects', 'on': 'use'" },
				{ "effect", "'type': 'change_effects', 'on': 'use', 'multiply': 0, 'effect': 'minecraft:poison', 'kind': 'harmful'" },
				{ "interval", "'type': 'change_effects', 'on': 'hold', 'add_levels': 1" },
				{ "with", "'type': 'change_drops', 'on': 'kill', 'with': 'minecraft:stick', 'smelted': true" },
				{ "item", "'type': 'drop', 'on': 'kill'" },
				{ "when.has_trait", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': 1, 'when': { 'has_trait': 'Not An Id' }" },
				{ "effects[0].type", "'type': 'run_all', 'on': 'kill', 'effects': [{ 'type': 'change_drops', 'times': 2 }]" },
				{ "when", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': 1, 'when': { 'not': 'day', 'chance': 1 }" },
				{ "when.any_of[1]", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': 1, 'when': { 'any_of': ['day', 'noon'] }" },
				{ "when.from", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': 1, 'when': { 'from': 'health' }" },
				{ "when.counter", "'type': 'give', 'what': 'health', 'on': 'hit', 'amount': 1, 'when': { 'from': 'counter', 'counter': 'x', 'above': 1 }" },
				{ "every", "'type': 'give', 'what': 'health', 'on': 'hold', 'amount': 1, 'every': 3" },
				{ "interval", "'type': 'bonus_damage', 'on': 'hold', 'target': 'nearby_monsters', 'radius': 5, 'share': 1, 'within': 1" },
				{ "interval", "'type': 'count', 'on': 'hold', 'counter': 'x'" },
				{ "cooldown", "'type': 'attribute', 'attribute': 'minecraft:armor', 'amount': 1, 'cooldown': 3" },
				{ "max", "'type': 'break_blocks', 'shape': 'vein', 'max': 5000" },
				{ "effects[0].type", "'type': 'run_all', 'on': 'hit', 'effects': [{ 'type': 'reduce_damage', 'share': 1 }]" },
				{ "effects[0].on", "'type': 'run_all', 'on': 'hit', 'effects': [{ 'type': 'give', 'what': 'health', 'amount': 1, 'on': 'hit' }]" },
				{ "effects", "'type': 'pick_one', 'on': 'hit', 'effects': []" } }) {
			JsonElement json = JsonParser.parseString(("{ 'name': 'X', 'description': 'x', 'fits': ['#any'],"
					+ " 'levels': { 'max': 3 }, 'effects': [{ " + wrong[1] + " }] }").replace('\'', '"'));
			String message = assertThrows(JsonParseException.class,
					() -> TraitDeclaration.read("fuzz:x", json, OPS, false), wrong[1]).getMessage();
			assertTrue(message.contains("effects[0]." + wrong[0]), message);
		}
	}

	@Test
	void brokenDefinitionsNameTheEffect() {
		RandomSource random = RandomSource.create(2);
		List<JsonElement> junk = List.of(JsonNull.INSTANCE, new JsonPrimitive("nonsense"), new JsonPrimitive(-1),
				new JsonPrimitive(1e30), new JsonPrimitive(true), new JsonArray(), new JsonObject());
		int refused = 0;
		for (int i = 0; i < DEFINITIONS; i++) {
			JsonObject json = TraitFuzz.definition(random);
			JsonArray effects = json.getAsJsonArray("effects");
			int index = random.nextInt(effects.size());
			JsonObject effect = effects.get(index).getAsJsonObject();
			List<String> fields = List.copyOf(effect.keySet());
			String field = fields.get(random.nextInt(fields.size()));
			// So that a missing placeholder is not what is wrong.
			json.addProperty("description", "Fuzz.");
			if (random.nextInt(4) == 0) {
				effect.remove(field);
			} else {
				effect.add(field, junk.get(random.nextInt(junk.size())));
			}

			try {
				TraitDeclaration.read("fuzz:" + i, json, OPS, false);
			} catch (JsonParseException e) {
				refused++;
				// Without the effect that counts, it is the one that reads the counter that is wrong.
				assertTrue(e.getMessage().contains("effects[" + index + "]") || e.getMessage().contains("no count effect"),
						e.getMessage() + "\n" + json);
			} catch (RuntimeException | StackOverflowError e) {
				throw new AssertionError(field + " of effect " + index + " got past the checks\n" + json, e);
			}
		}
		assertTrue(refused > DEFINITIONS / 2, "most should be refused, not " + refused);
	}

	/**
	 * The loader names the fields it knows and the options it takes when a definition has
	 * another one. So whatever is new in the loader fails here until the generator has it.
	 */
	@Test
	void everythingTheLoaderTakesCanComeUp() {
		RandomSource random = RandomSource.create(3);
		Map<String, Set<String>> known = new TreeMap<>();
		Map<String, Set<String>> made = new TreeMap<>();
		Map<String, Integer> times = new HashMap<>();
		for (int i = 0; i < DEFINITIONS; i++) {
			JsonObject json = TraitFuzz.definition(random);
			boolean asks = i < DEFINITIONS / 5;
			for (Spot spot : spots(json, json, "trait", new ArrayList<>())) {
				times.merge(spot.place, 1, Integer::sum);
				made.computeIfAbsent(spot.place, place -> new TreeSet<>()).addAll(spot.object.keySet());
				spot.object.entrySet().forEach(field -> {
					words(field.getValue()).forEach(word -> made.computeIfAbsent(optionsOf(spot.place, field.getKey()), place -> new TreeSet<>()).add(word));
				});
				if (asks) {
					ask(spot, "nonsense", new JsonPrimitive(1), "expected \\[(.*)]", known, spot.place);
					for (String key : List.copyOf(spot.object.keySet())) {
						if (!words(spot.object.get(key)).isEmpty()) {
							ask(spot, key, new JsonPrimitive("nonsense"), "should be one of \\[(.*)], not", known, optionsOf(spot.place, key));
						}
					}
				}
			}
		}
		assertTrue(known.size() > 60 && known.get("trait").contains("found_in") && known.get("count.on").contains("shield_block"), known.toString());

		// The game reads these itself, so the loader's messages do not list them.
		for (AttributeModifier.Operation operation : AttributeModifier.Operation.values()) {
			for (String place : List.of("attribute.operation", "change.operation")) {
				known.computeIfAbsent(place, key -> new TreeSet<>()).add(operation.getSerializedName());
			}
		}

		List<String> never = new ArrayList<>();
		known.forEach((place, options) -> options.stream().filter(option -> !made.getOrDefault(place, Set.of()).contains(option))
				.map(option -> place + ": " + option).filter(REFUSED.asMatchPredicate().negate()).forEach(never::add));
		assertEquals(List.of(), never);
		for (String type : TraitFuzz.types()) {
			assertTrue(times.getOrDefault(type, 0) > 100, type + " came up only " + times.get(type) + " times");
		}
	}

	/** Where a field's options are counted: together for one that takes the same ones wherever it is. */
	private static String optionsOf(String place, String key) {
		return Set.of("when", "not", "any_of", "all_of", "holder").contains(key) || place.equals("check") && key.equals("target") ? "state" : key.equals("from") ? key : place + "." + key;
	}

	/** An object somewhere in a definition, and what kind of object that is. */
	private record Spot(JsonObject definition, JsonObject object, String place) {
	}

	private static List<Spot> spots(JsonObject definition, JsonObject object, String place, List<Spot> into) {
		into.add(new Spot(definition, object, place));
		object.entrySet().forEach(field -> {
			// These belong to the game, which has its own idea of what is in them.
			if (Set.of("requirements", "particle", "text").contains(field.getKey())) {
				return;
			}
			List<JsonElement> inside = field.getValue() instanceof JsonArray list ? list.asList() : List.of(field.getValue());
			for (JsonElement json : inside) {
				if (json instanceof JsonObject child) {
					String kind = child.has("type") ? ModifierRegistry.tagOf(child.get("type").getAsString())
							: child.has("base") ? "growing number" : child.has("operation") || field.getKey().equals("per_level") ? "change"
							: Set.of("when", "not", "any_of", "all_of").contains(field.getKey()) && !place.equals("found_in") ? "check"
							: child.has("from") ? "live number" : field.getKey().equals("any_of") ? "habitat" : field.getKey();
					spots(definition, child, kind, into);
				}
			}
		});
		return into;
	}

	/** The text of a field that has a word, or a list of them. */
	private static List<String> words(JsonElement json) {
		return (json instanceof JsonArray list ? list.asList() : List.of(json)).stream()
				.filter(entry -> entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString()).map(JsonElement::getAsString).toList();
	}

	/** People copy these, so what an effect happens on, to whom and where is not left to a default. */
	@Test
	void ownTraitsAndExamplesSpellThingsOut() {
		Map<String, JsonObject> definitions = new TreeMap<>();
		ModifierRegistry.builtIn().forEach((tag, trait) -> definitions.put(tag, trait.source.deepCopy().getAsJsonObject()));
		TraitBlocks.examples().forEach((name, json) -> definitions.put(name, JsonParser.parseString(json).getAsJsonObject()));

		List<String> hidden = new ArrayList<>();
		definitions.forEach((name, definition) -> {
			for (Spot spot : spots(definition, definition, "trait", new ArrayList<>())) {
				for (String key : List.of("on", "target", "shape", "center")) {
					// Only where the loader would take it.
					if (spot.object.has("type") && !spot.object.has(key)
							&& String.valueOf(with(spot, key, new JsonPrimitive("nonsense"))).contains(key + " should be one of")) {
						hidden.add(name + " " + spot.place + ": " + key);
					}
				}
				if (!name.startsWith("example") && spot.object.has("per_level") && !spot.object.get("per_level").isJsonArray()
						&& !spot.object.has("operation")) {
					hidden.add(name + ": operation");
				}
			}
		});
		assertEquals(List.of(), hidden);
	}

	/** What the loader says to the definition with {@code value} at {@code key}, or null if it takes it. */
	@Nullable
	private static String with(Spot spot, String key, JsonElement value) {
		JsonElement before = spot.object.get(key);
		spot.object.add(key, value);
		try {
			TraitDeclaration.read("fuzz:x", spot.definition, OPS, false);
			return null;
		} catch (JsonParseException e) {
			return String.valueOf(e.getMessage());
		} finally {
			if (before == null) {
				spot.object.remove(key);
			} else {
				spot.object.add(key, before);
			}
		}
	}

	private static void ask(Spot spot, String key, JsonElement value, String answer, Map<String, Set<String>> known, String place) {
		String message = with(spot, key, value);
		Matcher matcher = Pattern.compile(answer).matcher(String.valueOf(message));
		if (matcher.find()) {
			known.computeIfAbsent(place, x -> new TreeSet<>()).addAll(List.of(matcher.group(1).split(", ")));
		}
	}

	/** As many of the largest weights as a file can hold add up to more than an int. */
	@Test
	void hugeWeightsStillPickOne() {
		int[] weights = new int[5000];
		Arrays.fill(weights, 1_000_000);
		RandomSource random = RandomSource.create(1);
		for (int i = 0; i < 1000; i++) {
			int picked = EffectGroup.pick(weights, random);
			assertTrue(picked >= 0 && picked < weights.length, "picked " + picked);
		}
	}
}
