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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Made-up trait definitions: valid ones have to load and survive being saved, broken ones have to say what is wrong. */
class TraitFuzzTest {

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
