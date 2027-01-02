package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.marston.randomloot.Config;
import dev.marston.randomloot.Repo;
import dev.marston.randomloot.loot.GearRoll;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.TraitEligibility;
import dev.marston.randomloot.loot.TraitEligibility.GearContext;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.RegistryOps;
import net.minecraft.util.RandomSource;
import dev.marston.randomloot.platform.GameHooks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static dev.marston.randomloot.loot.modifiers.OwnTraits.REGISTRIES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Trait definitions: the mod's own files, and what a datapack can and cannot do with them. */
class TraitDefinitionTest {

	@TempDir
	Path packs;

	@AfterEach
	void restore() {
		ModifierRegistry.clear();
	}

	/** Writes one file of a pack. */
	private void file(String pack, String path, String json) throws IOException {
		Path file = this.packs.resolve(pack).resolve("data").resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, json);
	}

	/** Loads the mod's own data with the named packs on top, the last one highest. */
	private void load(String... names) {
		OwnTraits.load(Stream.of(names).map(this.packs::resolve).toArray(Path[]::new));
	}

	private static final String FROSTBITE = """
			{
			  "name": "Frostbite",
			  "color": "aqua",
			  "description": "{chance:percent}% chance to freeze for {seconds} seconds ({tier:roman}).",
			  "fits": ["#weapons"],
			  "levels": { "max": 3 },
			  "excludes": ["randomloot:flaming"],
			  "effects": [
			    {
			      "type": "randomloot:apply_effect",
			      "on": "hit",
			      "chance": [0.25, 0.5],
			      "effect": "minecraft:slowness",
			      "seconds": { "base": 2, "per_level": 0.5 },
			      "amplifier": 1,
			      "requirements": {
			        "type": "minecraft:entity_properties",
			        "entity": "target_entity",
			        "predicate": { "minecraft:entity_type": "minecraft:zombie" }
			      }
			    }
			  ]
			}
			""";

	/** What a client goes by until its server has sent its traits, if it ever does. */
	@Test
	void withNoTraitsInPlayTheModsOwnAreFoundByName() {
		load();
		Map<String, String> loaded = shown();
		assertFalse(loaded.isEmpty());

		ModifierRegistry.clear();
		assertEquals(Map.of(), ModifierRegistry.getModifiers());
		loaded.forEach((tag, shown) -> assertEquals(shown, shown(ModifierRegistry.getModifier(tag)), tag));
		for (String tag : List.of("no_such_trait", "ice:frostbite", "../trait/critical", "", "Critical")) {
			assertNull(ModifierRegistry.getModifier(tag), tag);
		}
	}

	@Test
	void theConfigSwitchesOffAPacksTrait() throws IOException {
		file("ice", "ice/randomloot/trait/frostbite.json", FROSTBITE);
		load("ice");
		Modifier trait = ModifierRegistry.getModifier("ice:frostbite");
		GearContext sword = GearContext.of(ToolType.SWORD, List.of());
		assertTrue(TraitEligibility.check(sword, trait).allowed());
		try (Config.Substitution off = Config.DISABLED_TRAITS.substitute(List.of("ice:frostbite"))) {
			assertEquals(TraitEligibility.Verdict.DISABLED, TraitEligibility.check(sword, trait).verdict());
		}
	}

	/** What every trait in play looks like, by tag. */
	private static Map<String, String> shown() {
		return ModifierRegistry.getModifiers().values().stream().collect(Collectors.toMap(Modifier::tagName, TraitDefinitionTest::shown));
	}

	private static String shown(Modifier trait) {
		return trait.displayName() + "|" + trait.displayDescription() + "|" + trait.color() + "|" + trait.toNBT();
	}

	/** These two keep their level where a charge is usually kept. */
	@Test
	void aChargeLeavesTheLevelsOfOldTraitsAlone() throws IOException {
		for (String tag : List.of("flaming", "necrotic")) {
			file("hot", "randomloot/randomloot/trait/" + tag + ".json", """
					{ "name": "Hot", "description": "x", "fits": ["#any"], "levels": { "max": 3 },
					  "effects": [{ "type": "give", "what": "fire", "on": "hit", "amount": 1, "charge": 5 }] }""");
		}
		load("hot");
		for (String tag : List.of("flaming", "necrotic")) {
			CompoundTag stored = new CompoundTag();
			stored.putInt("points", 2);
			CompoundTag saved = ModifierRegistry.loadModifier(tag, stored).toNBT();
			assertEquals(2, saved.getIntOr("points", 0), tag);
			assertEquals(5, saved.getIntOr("charge", 0), tag);
		}
	}

	@Test
	void aPackAddsATrait() throws IOException {
		file("ice", "ice/randomloot/trait/frostbite.json", FROSTBITE);
		load();
		int own = ModifierRegistry.getModifiers().size();
		load("ice");

		assertEquals(own + 1, ModifierRegistry.getModifiers().size());
		Modifier trait = ModifierRegistry.getModifier("ice:frostbite");
		assertNotNull(trait);
		assertEquals("25% chance to freeze for 2 seconds (II).", trait.description());
		assertTrue(trait.displayName().toString().contains("modifier.ice.frostbite.name"));
		assertTrue(trait.forTool(ToolType.AXE));
		assertFalse(trait.forTool(ToolType.HELMET));
		assertFalse(ModifierRegistry.getModifier("flaming").compatible(trait), "excludes should hold both ways");

		// Stored under its whole id, and back off gear at the level it was left at.
		trait = trait.granted(RandomSource.create(1));
		trait.levelUp();
		CompoundTag stored = trait.toNBT();
		Modifier onGear = ModifierRegistry.loadModifier("ice:frostbite", stored);
		assertEquals("Frostbite II", onGear.name());
		assertEquals("50% chance to freeze for 2.5 seconds (II).", onGear.description());
	}

	@Test
	void aPackReplacesABuiltInTraitAndOldGearKeepsItsLevel() throws IOException {
		file("tweaks", "randomloot/randomloot/trait/poison.json", """
				{
				  "name": "Venomous",
				  "color": "green",
				  "description": "{seconds}s of {effect} {tier:roman}",
				  "fits": ["sword"],
				  "levels": { "min": 0, "max": 6 },
				  "effects": [{ "type": "apply_effect", "on": "hit", "effect": "minecraft:poison", "seconds": 9,
				                "amplifier": { "base": 0, "per_level": 1 } }]
				}
				""");
		load("tweaks");

		Modifier poison = ModifierRegistry.getModifier("poison");
		assertFalse(poison.forTool(ToolType.AXE));
		assertFalse(poison.displayName().toString().contains("modifier.randomloot"),
				"the mod's translation must not hide the pack's name");

		// Shipped gear stores this trait's level as "power".
		CompoundTag old = new CompoundTag();
		old.putString("name", "Poisonous");
		old.putInt("power", 2);
		Modifier onGear = ModifierRegistry.loadModifier("poison", old);
		assertTrue(onGear.description().endsWith("III"), onGear.description());
		assertTrue(onGear.canLevel());
	}

	@Test
	void aBrokenFileCostsOnlyItself() throws IOException {
		file("broken", "randomloot/randomloot/trait/critical.json", "{ \"name\": \"Oops\" }");
		file("broken", "broken/randomloot/trait/not_json.json", "{ nope");
		file("broken", "broken/randomloot/trait/frostbite.json", FROSTBITE);
		load("broken");

		assertEquals("Critical", ModifierRegistry.getModifier("critical").name(), "the mod's own should stay in play");
		assertNull(ModifierRegistry.getModifier("broken:not_json"));
		assertNotNull(ModifierRegistry.getModifier("broken:frostbite"));
	}

	@Test
	void levelsAddOrMultiply() {
		assertGrows("'per_level': 0.5", 4, 4.5f, 5, 5.5f);
		assertGrows("'per_level': 0.5, 'operation': 'add_multiplied_base'", 4, 6, 8, 10);
		assertGrows("'per_level': 0.5, 'operation': 'add_multiplied_total'", 4, 6, 9, 13.5f);
		assertGrows("'per_level': -0.5, 'operation': 'add_multiplied_total', 'min': 1", 4, 2, 1, 1);
		assertGrows("'per_level': [{ 'amount': 0.5, 'operation': 'add_multiplied_base' }, { 'amount': 1 }], 'max': 10", 4, 7.5f, 10);
		assertGrows("'per_level': [{ 'amount': 1 }, { 'amount': 1, 'operation': 'add_multiplied_base' },"
				+ " { 'amount': 1, 'operation': 'add_multiplied_total' }]", 4, 20, 72);

		// Doubling and halving cancel out at every level, whichever comes first.
		String twice = "{ 'amount': 1, 'operation': 'add_multiplied_total' }";
		String half = "{ 'amount': -0.5, 'operation': 'add_multiplied_total' }";
		assertEquals(4, growing("'per_level': [" + twice + ", " + half + "]").at(999));
		assertEquals(4, growing("'per_level': [" + half + ", " + twice + "]").at(999));

		// Far past any float, and still a number.
		LevelValue huge = growing("'per_level': 1e6, 'operation': 'add_multiplied_total'");
		assertEquals(Float.MAX_VALUE, huge.at(999));

		assertProblem("effects[0].seconds.operation", FROSTBITE.replace("\"per_level\": 0.5", "\"per_level\": 0.5, \"operation\": \"times\""));
		assertProblem("effects[0].seconds.per_level[0].amount is missing", FROSTBITE.replace("\"per_level\": 0.5", "\"per_level\": [{}]"));
		assertProblem("effects[0].seconds.min should not be above max", FROSTBITE.replace("\"per_level\": 0.5", "\"per_level\": 0.5, \"min\": 3, \"max\": 2"));
		assertProblem("effects[0].seconds.per_level should be from", FROSTBITE.replace("\"per_level\": 0.5", "\"per_level\": 1e30"));
		assertProblem("effects[0].seconds.per_level should have 1 to 16", FROSTBITE.replace("\"per_level\": 0.5", "\"per_level\": []"));
		assertProblem("effects[0].seconds.per_level[0] should be an object", FROSTBITE.replace("\"per_level\": 0.5", "\"per_level\": [1, 2]"));
		// One operation for a whole list would be ignored, so it is refused.
		assertProblem("effects[0].seconds.operation", FROSTBITE.replace("\"per_level\": 0.5",
				"\"per_level\": [{ \"amount\": 1 }], \"operation\": \"add_value\""));
	}

	private static void assertGrows(String fields, float... expected) {
		LevelValue value = growing(fields);
		for (int step = 0; step < expected.length; step++) {
			assertEquals(expected[step], value.at(step), 1e-4f, fields + " at step " + step);
		}
	}

	private static LevelValue growing(String fields) {
		JsonElement json = JsonParser.parseString(("{ 'n': { 'base': 4, " + fields + " } }").replace('\'', '"'));
		return new JsonFields(json, JsonOps.INSTANCE, "", false).level("n");
	}

	@Test
	void aBadDefinitionSaysWhichFieldIsWrong() {
		assertProblem("chanse", FROSTBITE.replace("\"chance\":", "\"chanse\":"));
		assertProblem("effects[0].effect", FROSTBITE.replace("minecraft:slowness", "minecraft:sloth"));
		assertProblem("effects[0].type", FROSTBITE.replace("randomloot:apply_effect", "apply_affect"));
		assertProblem("effects[0].on", FROSTBITE.replace("\"on\": \"hit\"", "\"on\": \"hitt\""));
		assertProblem("effects[0].seconds", FROSTBITE.replace("\"per_level\"", "\"perlevel\""));
		assertProblem("{sekonds}", FROSTBITE.replace("{seconds}", "{sekonds}"));
		assertProblem("fits", FROSTBITE.replace("#weapons", "#wands"));
		assertProblem("color", FROSTBITE.replace("aqua", "bold"));
		assertProblem("requirements", FROSTBITE.replace("target_entity", "the_target"));
		assertProblem("have a target", FROSTBITE.replace("\"on\": \"hit\"", "\"on\": \"hold\", \"target\": \"target\""));
		assertProblem("effects[0].chance should be from 0 to 1", FROSTBITE.replace("[0.25, 0.5]", "25"));
		assertProblem("effects[0].chance should be from 0 to 1", FROSTBITE.replace("[0.25, 0.5]", "-0.00005"));
		assertProblem("effects[0].when.target", FROSTBITE.replace("\"on\": \"hit\"",
				"\"on\": \"jump\", \"target\": \"holder\", \"when\": { \"target\": \"on_fire\" }"));
		assertProblem("first_of_set", FROSTBITE.replace("\"on\": \"hit\"", "\"on\": \"hit\", \"when\": { \"target\": \"first_of_set\" }"));
		// The client works out its own mining speed.
		assertProblem("effects[0].when", """
				{ "name": "Quick", "description": "x", "fits": ["pickaxe"],
				  "effects": [{ "type": "stat_boost", "share": 1, "when": { "from": "hunger", "below": 5 } }] }""");
		assertProblem("effects[0].when", """
				{ "name": "Hard", "description": "x", "fits": ["helmet"],
				  "effects": [{ "type": "stat_boost", "share": 1, "when": "crouching" }] }""");
		assertProblem("at level 3 of 3", FROSTBITE.replace("[0.25, 0.5]", "{ \"base\": 0.5, \"per_level\": 0.3 }"));
		assertProblem("effects[0].on", FROSTBITE.replace("\"on\": \"hit\"", "\"on\": \"hold\", \"target\": \"target\""));
		assertProblem("effects[1].blocks: there is no block", """
				{ "name": "Dig", "description": "x", "fits": ["pickaxe"],
				  "effects": [{ "type": "pull_items", "radius": 1 }, { "type": "break_blocks", "shape": "tree", "blocks": "minecraft:stoen" }] }""");
		assertProblem("effects[0].target", """
				{ "name": "Ouch", "description": "x", "fits": ["sword"],
				  "effects": [{ "type": "bonus_damage", "on": "hit", "target": "holder", "amount": 1 }] }""");
		assertProblem("effects[0].target should be holder", """
				{ "name": "Rust", "description": "x", "fits": ["sword"],
				  "effects": [{ "type": "give", "what": "durability", "on": "hit", "target": "target", "amount": -1 }] }""");
		assertProblem("levels.max should be at most", FROSTBITE.replace("\"max\": 3", "\"max\": 2147483647"));
		assertProblem("effects[0].interval only works for hold", FROSTBITE.replace("\"on\":", "\"interval\": 1, \"on\":"));
		assertProblem("effects[0].when[1] should be one of", FROSTBITE.replace("\"on\":", "\"when\": [\"day\", \"noon\"], \"on\":"));
		assertProblem("effects[0].nearby_type", FROSTBITE.replace("\"on\":", "\"nearby_type\": \"cow\", \"on\":"));
		// Nothing sets these off, so there is nothing to put a condition on.
		assertProblem("effects[0].cooldown is not a known field", """
				{ "name": "Fast", "description": "x", "fits": ["pickaxe"],
				  "effects": [{ "type": "stat_boost", "share": 1, "cooldown": 5 }] }""");
		for (String wrong : List.of("tooltip", "tooltip_zero")) {
			JsonObject count = JsonParser.parseString("""
					{ "type": "count", "on": "hit", "counter": "x", "tooltip": "a", "tooltip_zero": "a" }""").getAsJsonObject();
			count.addProperty(wrong, "{nothing}");
			assertProblem("effects[0]." + wrong + ": {nothing}", """
					{ "name": "Tally", "description": "x", "fits": ["sword"], "effects": [%s] }""".formatted(count));
		}
		// Both keep "points" on the gear.
		assertProblem("cannot share", """
				{ "name": "Both", "description": "x", "fits": ["sword"],
				  "effects": [{ "type": "give", "what": "experience", "amount": 1, "on": "hit", "keep_amount": true }, { "type": "give", "what": "experience", "amount": 1, "on": "hit", "keep_amount": true }] }""");
	}

	private static void assertProblem(String mention, String json) {
		RuntimeException problem = assertThrows(RuntimeException.class,
				() -> TraitDeclaration.read("ice:frostbite", JsonParser.parseString(json),
						RegistryOps.create(JsonOps.INSTANCE, REGISTRIES), false));
		assertTrue(problem.getMessage().contains(mention), "should mention " + mention + ": " + problem.getMessage());
	}

	@Test
	void weightsMergeAcrossPacksAndZeroIsNeverRolled() throws IOException {
		file("low", "randomloot/randomloot/trait_weights.json", "{ \"critical\": 0, \"combo\": 0, \"randomloot:flaming\": 500 }");
		file("high", "randomloot/randomloot/trait_weights.json", "{ \"combo\": 30 }");
		load("low", "high");

		assertEquals(0, ModifierRegistry.getModifier("critical").weight());
		assertEquals(30, ModifierRegistry.getModifier("combo").weight());
		assertEquals(500, ModifierRegistry.getModifier("flaming").weight());
		assertEquals(TraitDeclaration.DEFAULT_WEIGHT, ModifierRegistry.getModifier("necrotic").weight());

		GearContext sword = GearContext.of(ToolType.SWORD, List.of());
		RandomSource random = RandomSource.create(3);
		int flaming = 0;
		int combo = 0;
		int necrotic = 0;
		for (int i = 0; i < 20000; i++) {
			String picked = GearRoll.pickTrait(sword, random).tagName();
			assertFalse(picked.equals("critical"), "weight 0 should never roll");
			flaming += picked.equals("flaming") ? 1 : 0;
			combo += picked.equals("combo") ? 1 : 0;
			necrotic += picked.equals("necrotic") ? 1 : 0;
		}
		assertEquals(50.0, (double) flaming / necrotic, 15.0);
		assertEquals(3.0, (double) combo / necrotic, 1.0);
	}

	@Test
	void aWeightsFileWithAMistakeCountsForNothing() throws IOException {
		file("low", "randomloot/randomloot/trait_weights.json", "{ \"critical\": 7 }");
		file("high", "randomloot/randomloot/trait_weights.json", "{ \"critical\": 0, \"combo\": -1 }");
		load("low", "high");

		assertEquals(7, ModifierRegistry.getModifier("critical").weight());
		assertEquals(TraitDeclaration.DEFAULT_WEIGHT, ModifierRegistry.getModifier("combo").weight());
	}

	@Test
	void aDefinitionTooLargeToSendIsSkipped() throws IOException {
		file("big", "big/randomloot/trait/big.json", FROSTBITE.replace("Frostbite", "x".repeat(1 << 18)));
		file("big", "big/randomloot/trait/small.json", FROSTBITE);
		load("big");

		assertNull(ModifierRegistry.getModifier("big:big"));
		assertNotNull(ModifierRegistry.getModifier("big:small"));
	}

	@Test
	void aClientEndsUpWithTheServersTraits() throws IOException {
		file("ice", "ice/randomloot/trait/frostbite.json", FROSTBITE);
		file("ice", "randomloot/randomloot/trait_weights.json", "{ \"critical\": 0 }");
		load("ice");
		Map<String, String> server = shown();

		RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), REGISTRIES);
		TraitSync.STREAM_CODEC.encode(wire, TraitLoader.sync());
		assertTrue(wire.readableBytes() < TraitSync.MAX_BYTES);
		restore();
		assertNull(ModifierRegistry.getModifier("ice:frostbite"));

		TraitLoader.receive(TraitSync.STREAM_CODEC.decode(wire), REGISTRIES);
		assertEquals(server, shown());
		assertEquals(0, ModifierRegistry.getModifier("critical").weight());
	}

	@Test
	void aServersTraitsAreForgottenOnJoiningAnother() throws IOException {
		file("ice", "ice/randomloot/trait/frostbite.json", FROSTBITE);
		load("ice");

		GameHooks.clientConnection(false);
		assertNotNull(ModifierRegistry.getModifier("ice:frostbite"), "leaving, or a world of one's own, changes nothing");
		GameHooks.clientConnection(true);
		assertNull(ModifierRegistry.getModifier("ice:frostbite"));
		assertNotNull(ModifierRegistry.getModifier("critical"), "a server that sends no traits still has the mod's own on its gear");
	}

	@Test
	void aPlaceholderSkipsWhatAnEffectLeavesOut() {
		assertEquals("25% for 4", read("""
				{ "name": "Mix", "description": "{chance:percent}% for {cost}", "fits": ["sword"],
				  "effects": [{ "type": "bonus_damage", "on": "hit", "amount": 1 }, { "type": "bonus_damage", "on": "hit", "amount": 1, "chance": 0.25, "cost": 4 }] }""").create().description());
	}

	@Test
	void aPlaceholderShowsABoundFromAListOfChecks() {
		Modifier trait = read("""
				{ "name": "Last Stand", "fits": ["sword"], "levels": { "max": 3 },
				  "description": "{when_1_at_most:percent}% or {1.when_0_below}, {1.when_0_below:.1}, {1.amount}, {when_1_at_most:percent.1}",
				  "effects": [
				    { "type": "bonus_damage", "on": "hit", "amount": 1,
				      "when": ["crouching", { "from": "health_share", "at_most": { "base": 0.25, "per_level": 0.25 } }] },
				    { "type": "bonus_damage", "on": "hit", "amount": 2,
				      "when": [{ "from": "hunger", "below": { "base": 5, "per_level": 2 } }] }] }""").create();
		assertEquals("25% or 5, 5.0, 2, 25.0", trait.description());
		trait.levelUp();
		assertEquals("50% or 7, 7.0, 2, 50.0", trait.description());
	}

	@Test
	void traitsThatUseRightClicksExcludeEachOther() {
		String heal = """
				{ "name": "Heal", "description": "x", "fits": ["sword"], "effects": [{ "type": "give", "what": "health", "amount": 1, "on": "%s" }] }""";
		TraitDeclaration fireball = ModifierRegistry.getModifier("flame_thrower").declaration;
		assertTrue(read(heal.formatted("use_on_block")).excludes(fireball));
		assertFalse(read(heal.formatted("hit")).excludes(fireball));
	}

	private static TraitDeclaration read(String json) {
		return TraitDeclaration.read("test:test", JsonParser.parseString(json),
				RegistryOps.create(JsonOps.INSTANCE, REGISTRIES), false);
	}

	@Test
	void everyEffectTypeIsDocumented() throws IOException {
		String guide = Files.readString(Repo.file("TRAITS.md"));
		for (String type : TraitEffectTypes.names()) {
			assertTrue(guide.contains("| `" + type + "` |"), "TRAITS.md has no row for " + type);
		}
	}

	/** Every example of an effect, a list of them or a {@code when} in the guide has to load. */
	@Test
	void theGuidesExamplesLoad() throws IOException {
		String guide = Files.readString(Repo.file("TRAITS.md"));
		int loaded = 0;
		for (String part : guide.substring(guide.indexOf("## Effects")).split("```json\n")) {
			String example = part.contains("```") ? part.substring(0, part.indexOf("```")).strip() : "";
			String effects;
			if (example.startsWith("\"effects\"")) {
				effects = example;
			} else if (example.startsWith("\"when\"") || example.startsWith("\"requirements\"")) {
				effects = "\"effects\": [{ \"type\": \"bonus_damage\", \"on\": \"hit\", \"amount\": 1, " + example + " }]";
			} else if (example.startsWith("{")) {
				effects = "\"effects\": [" + example + "]";
			} else {
				continue;
			}
			JsonElement json = JsonParser.parseString("{ \"name\": \"X\", \"description\": \"x\", \"fits\": [\"#any\"], " + effects + " }");
			// As a client, which skips requirements: they can name tags, and a unit test has none.
			TraitDeclaration.read("guide:x", json, RegistryOps.create(JsonOps.INSTANCE, REGISTRIES), true);
			loaded++;
		}
		assertTrue(loaded >= 5, "only found " + loaded);
	}
}
