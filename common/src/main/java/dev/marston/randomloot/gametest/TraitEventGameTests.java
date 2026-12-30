package dev.marston.randomloot.gametest;

import static dev.marston.randomloot.gametest.GameTestHelpers.counter;
import static dev.marston.randomloot.gametest.GameTestHelpers.doDeeds;
import static dev.marston.randomloot.gametest.GameTestHelpers.eatBread;
import static dev.marston.randomloot.gametest.GameTestHelpers.enablePvp;
import static dev.marston.randomloot.gametest.GameTestHelpers.fall;
import static dev.marston.randomloot.gametest.GameTestHelpers.freshHit;
import static dev.marston.randomloot.gametest.GameTestHelpers.mockVulnerablePlayer;
import static dev.marston.randomloot.gametest.GameTestHelpers.newArmor;
import static dev.marston.randomloot.gametest.GameTestHelpers.newTool;
import static dev.marston.randomloot.gametest.GameTestHelpers.oldGear;
import static dev.marston.randomloot.gametest.GameTestHelpers.pickUp;
import static dev.marston.randomloot.gametest.GameTestHelpers.pickUpOrb;
import static dev.marston.randomloot.gametest.GameTestHelpers.raiseShield;
import static dev.marston.randomloot.gametest.GameTestHelpers.storedTrait;
import static dev.marston.randomloot.gametest.GameTestHelpers.survivalPlayerHolding;
import static dev.marston.randomloot.gametest.GameTestHelpers.useOnBlock;
import static dev.marston.randomloot.gametest.GameTestHelpers.withPack;
import static dev.marston.randomloot.gametest.GameTestHelpers.writePack;

import dev.marston.randomloot.loot.GearStats;
import dev.marston.randomloot.loot.GearTags;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.modifiers.HolderWatch;
import dev.marston.randomloot.loot.modifiers.TraitEffectTypes;
import dev.marston.randomloot.loot.modifiers.Later;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierConstants;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** When a datapack trait acts: its events, conditions, groups, counters and live numbers. */
public final class TraitEventGameTests {

	private TraitEventGameTests() {
	}

	/** The mod's special effects on events they do not have by themselves, with nearby targets, a cost and a cooldown. */
	public static void effectsTakeAnyEvent(GameTestHelper helper) {
		withPack(helper, writePack("any/randomloot/trait/mend.json", """
				{ "name": "Mend", "description": "x", "fits": ["#weapons"],
				  "effects": [{ "type": "give", "what": "durability", "target": "holder", "on": "hit", "amount": 10, "cooldown": 60 }] }
				""", "any/randomloot/trait/cull.json", """
				{ "name": "Cull", "description": "x", "fits": ["#weapons"],
				  "effects": [{ "type": "bonus_damage", "amount": 1000000, "on": "hit", "target": "nearby_entities", "radius": 4,
				                "nearby_type": "minecraft:zombie", "cost": 7 }] }
				""", "any/randomloot/trait/storm.json", """
				{ "name": "Storm", "description": "x", "fits": ["#weapons"],
				  "effects": [{ "type": "summon", "on": "hit", "entity": "minecraft:lightning_bolt",
				                "target": "nearby_entities", "radius": 4, "charge": 1,
				                "nearby_type": "minecraft:pig" }] }
				"""), () -> {
			ItemStack mend = newTool(ToolType.SWORD, "any:mend");
			ServerPlayer player = survivalPlayerHolding(helper, mend);
			LivingEntity cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
			mend.setDamageValue(50);
			TraitDispatch.hit(mend, cow, player);
			TraitDispatch.hit(mend, cow, player);
			// Each hit costs a point of its own.
			helper.assertTrue(mend.getDamageValue() == 42,
					"only the first hit should repair, but the damage went from 50 to " + mend.getDamageValue());

			ItemStack cull = newTool(ToolType.SWORD, "any:cull");
			player.setItemInHand(InteractionHand.MAIN_HAND, cull);
			player.setPos(cow.position());
			LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(2, 2, 1));
			TraitDispatch.hit(cull, cow, player);
			helper.assertTrue(zombie.isDeadOrDying() && cow.isAlive() && player.isAlive(),
					"only the nearby zombie should be killed");
			helper.assertTrue(cull.getDamageValue() == 8, "the run should cost 7, and the hit 1: " + cull.getDamageValue());
			TraitDispatch.hit(cull, cow, player);
			helper.assertTrue(cull.getDamageValue() == 9, "with nobody to kill it should cost nothing: "
					+ cull.getDamageValue());

			// Lightning turns a pig into something else, so every pig that was struck is gone.
			ItemStack storm = newTool(ToolType.SWORD, "any:storm");
			player.setItemInHand(InteractionHand.MAIN_HAND, storm);
			List<LivingEntity> pigs = List.of(helper.spawn(EntityTypes.PIG, new BlockPos(0, 2, 1)),
					helper.spawn(EntityTypes.PIG, new BlockPos(2, 2, 1)));
			GearTags.mutate(storm, Modifier.MODTAG, traits -> {
				CompoundTag saved = traits.getCompoundOrEmpty("any:storm").copy();
				saved.putLong(ModifierConstants.CHARGED, helper.getLevel().getGameTime() - 40);
				traits.put("any:storm", saved);
			});
			TraitDispatch.hit(storm, cow, player);
			helper.assertTrue(pigs.stream().allMatch(pig -> pig.isRemoved() || pig.getHealth() < pig.getMaxHealth()),
					"one charge should strike every pig nearby");
			LivingEntity late = helper.spawn(EntityTypes.PIG, new BlockPos(0, 2, 1));
			TraitDispatch.hit(storm, cow, player);
			helper.assertTrue(late.isAlive() && late.getHealth() == late.getMaxHealth(),
					"a second hit in the same tick has no charge left");
		});
		helper.succeed();
	}

	/** An event an effect has no use for does not start its cooldown. */
	public static void cooldownStartsWhenSomethingHappens(GameTestHelper helper) {
		withPack(helper, writePack("cool/randomloot/trait/ward.json", """
				{ "name": "Ward", "description": "x", "fits": ["#armor"],
				  "effects": [{ "type": "change_damage", "on": "hurt", "reduce": 0.5, "damage_type": "#minecraft:is_fire",
				                "cooldown": 60 }] }
				""", "cool/randomloot/trait/fell.json", """
				{ "name": "Fell", "description": "x", "fits": ["axe"],
				  "effects": [{ "type": "break_blocks", "on": "block_break", "shape": "tree", "max": 8, "cooldown": 60 }] }
				""", "cool/randomloot/trait/strike.json", """
				{ "name": "Strike", "description": "x", "fits": ["sword"],
				  "effects": [{ "type": "bonus_damage", "on": "hit", "when": { "target": "full_health" }, "share": 0.5,
				                "cooldown": 60 }] }
				""", "cool/randomloot/trait/dud.json", """
				{ "name": "Dud", "description": "x", "fits": ["sword"],
				  "effects": [{ "type": "bonus_damage", "on": "hit", "amount": 0, "cost": 5 }] }
				""", "cool/randomloot/trait/late.json", """
				{ "name": "Late", "description": "x", "fits": ["sword"],
				  "effects": [{ "type": "bonus_damage", "on": "kill", "amount": 4, "cost": 5 }] }
				"""), () -> {
			ServerPlayer player = mockVulnerablePlayer(helper);
			ItemStack ward = newArmor(ToolType.CHESTPLATE, "cool:ward");
			var fire = player.damageSources().inFire();
			helper.assertTrue(TraitDispatch.wearerHurt(ward, player, player.damageSources().fall(), 4.0f) == 4.0f,
					"a fall is not fire");
			helper.assertTrue(TraitDispatch.wearerHurt(ward, player, fire, 4.0f) == 2.0f,
					"the fall should not have started the cooldown");
			helper.assertTrue(TraitDispatch.wearerHurt(ward, player, fire, 4.0f) == 4.0f, "the fire should have");

			ItemStack fell = newTool(ToolType.AXE, "cool:fell");
			player.setItemInHand(InteractionHand.MAIN_HAND, fell);
			BlockPos log = new BlockPos(1, 1, 1);
			for (int run = 0; run < 2; run++) {
				helper.setBlock(log.above(), Blocks.OAK_LOG);
				TraitDispatch.blockBroken(fell, Blocks.STONE.defaultBlockState(), helper.absolutePos(log), player);
				TraitDispatch.blockBroken(fell, Blocks.OAK_LOG.defaultBlockState(), helper.absolutePos(log), player);
				helper.assertTrue(helper.getBlockState(log.above()).isAir() == (run == 0),
						"only the first tree should fall, not the stone before it start the cooldown: " + run);
			}
			helper.setBlock(log.above(), Blocks.AIR);

			ItemStack strike = newTool(ToolType.SWORD, "cool:strike");
			LivingEntity cow = helper.spawn(EntityTypes.COW, log);
			cow.setHealth(cow.getMaxHealth() - 1);
			TraitDispatch.beforeDamage(cow);
			TraitDispatch.hit(strike, cow, player);
			helper.assertTrue(cow.getHealth() == cow.getMaxHealth() - 1, "a hurt cow gets no first strike");
			for (int hit = 0; hit < 2; hit++) {
				cow.setHealth(cow.getMaxHealth());
				TraitDispatch.beforeDamage(cow);
				TraitDispatch.hit(strike, cow, player);
				helper.assertTrue(cow.getHealth() < cow.getMaxHealth() == (hit == 0), "only the first should land: " + hit);
			}

			ItemStack dud = newTool(ToolType.SWORD, "cool:dud");
			TraitDispatch.hit(dud, cow, player);
			helper.assertTrue(dud.getDamageValue() == 1, "no damage should cost nothing: " + dud.getDamageValue());

			ItemStack late = newTool(ToolType.SWORD, "cool:late");
			cow.kill(helper.getLevel());
			TraitDispatch.kill(late, cow, player);
			helper.assertTrue(late.getDamageValue() == 0, "nor should hurting the dead: " + late.getDamageValue());
		});
		helper.succeed();
	}

	/** Numbers and conditions that follow health and the damage of the hit. */
	public static void numbersFollowTheGame(GameTestHelper helper) {
		withPack(helper, writePack("live/randomloot/trait/rage.json", """
				{ "name": "Rage", "description": "Up to {amount_max}", "fits": ["#weapons"],
				  "effects": [{ "type": "bonus_damage", "on": "hit",
				                "amount": { "from": "missing_health", "times": 0.5, "max": 4 } }] }
				""", "live/randomloot/trait/dice.json", """
				{ "name": "Dice", "description": "x", "fits": ["#weapons"],
				  "effects": [{ "type": "count", "on": "hit", "counter": "wins",
				                "when": { "from": "random", "above": 0.5, "below": 0.5 } }] }
				""", "live/randomloot/trait/leech.json", """
				{ "name": "Leech", "description": "x", "fits": ["#weapons"],
				  "effects": [{ "type": "give", "what": "health", "on": "hit", "target": "holder",
				                "amount": { "from": "damage", "times": 0.5 },
				                "when": { "any_of": [{ "from": "health_share", "below": 0.5 },
				                                     { "not": { "from": "hunger", "at_least": 1 } }] } }] }
				"""), () -> {
			ItemStack rage = newTool(ToolType.SWORD, "live:rage");
			// One roll cannot be in both halves at once.
			ItemStack dice = newTool(ToolType.SWORD, "live:dice");
			ServerPlayer roller = survivalPlayerHolding(helper, dice);
			LivingEntity pig = helper.spawn(EntityTypes.PIG, new BlockPos(1, 2, 1));
			for (int i = 0; i < 200; i++) {
				TraitDispatch.hit(dice, pig, roller);
			}
			helper.assertTrue(counter(dice, "live:dice", "wins") == 0, "won with one roll above 0.5 and below 0.5");
			pig.discard();

			helper.assertTrue(LootUtils.getModifiers(rage).getFirst().description().equals("Up to 4"), "description");
			ServerPlayer player = survivalPlayerHolding(helper, rage);
			LivingEntity cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
			for (float[] step : new float[][] { { 0, 0 }, { 6, 3 }, { 15, 4 } }) {
				player.setHealth(player.getMaxHealth() - step[0]);
				cow.setHealth(cow.getMaxHealth());
				TraitDispatch.hit(rage, cow, player);
				float dealt = cow.getMaxHealth() - cow.getHealth();
				helper.assertTrue(dealt == step[1], "missing " + step[0] + " health should add " + step[1] + ", not " + dealt);
			}

			ItemStack leech = newTool(ToolType.SWORD, "live:leech");
			player.setItemInHand(InteractionHand.MAIN_HAND, leech);
			for (int health : new int[] { 15, 5 }) {
				player.setHealth(health);
				cow.setHealth(cow.getMaxHealth());
				cow.damageCooldownTime = 0;
				cow.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 4);
				TraitDispatch.hit(leech, cow, player);
				helper.assertTrue(player.getHealth() == (health == 5 ? 7 : 15), "from " + health + " to " + player.getHealth());
			}
		});
		helper.succeed();
	}

	/** Counting, running out, every so many times, and what survives a level. */
	public static void countersStayOnGear(GameTestHelper helper) {
		withPack(helper, writePack("count/randomloot/trait/tally.json", """
				{ "name": "Tally", "description": "x", "fits": ["#weapons"], "levels": { "max": 3 },
				  "effects": [{ "type": "count", "on": "hit", "counter": "hits", "max": 5, "tooltip": "{count} hits" },
				              { "type": "count", "on": "hit", "counter": "streak", "expires_after": 2 },
				              { "type": "count", "on": "hit", "counter": "thirds", "every": 3 },
				              { "type": "bonus_damage", "on": "hit", "amount": 2,
				                "when": { "from": "counter", "counter": "hits", "at_least": 3 } }] }
				"""), () -> {
			String tag = "count:tally";
			ItemStack sword = newTool(ToolType.SWORD, tag);
			ServerPlayer player = survivalPlayerHolding(helper, sword);
			LivingEntity cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
			for (int hit = 1; hit <= 7; hit++) {
				cow.setHealth(cow.getMaxHealth());
				TraitDispatch.hit(sword, cow, player);
				helper.assertTrue(counter(sword, tag, "hits") == Math.min(hit, 5), "hits: " + storedTrait(sword, tag));
				helper.assertTrue(counter(sword, tag, "thirds") == hit / 3, "thirds: " + storedTrait(sword, tag));
				helper.assertTrue(cow.getHealth() == cow.getMaxHealth() - (hit >= 3 ? 2 : 0),
						"the third hit should already count: " + hit + " left " + cow.getHealth());
			}

			Modifier trait = LootUtils.getModifiers(sword).getFirst();
			trait.levelUp();
			LootUtils.updateModifier(sword, trait);
			helper.assertTrue(counter(sword, tag, "hits") == 5, "a level should not reset it: " + storedTrait(sword, tag));
			helper.assertTrue(trait.effects().getFirst().writeDetailsToLore(helper.getLevel()).getString().equals("5 hits"),
					"tooltip");

			GearTags.mutate(sword, Modifier.MODTAG, traits -> {
				CompoundTag saved = traits.getCompoundOrEmpty(tag).copy();
				CompoundTag counters = saved.getCompoundOrEmpty("counters").copy();
				counters.putLong("streak.until", helper.getLevel().getGameTime());
				saved.put("counters", counters);
				traits.put(tag, saved);
			});
			helper.assertTrue(counter(sword, tag, "streak") == 7, "streak: " + storedTrait(sword, tag));
			TraitDispatch.hit(sword, cow, player);
			helper.assertTrue(counter(sword, tag, "streak") == 1, "it ran out: " + storedTrait(sword, tag));
		});
		helper.succeed();
	}

	/** A group rolls its chance once for all its effects, or does just one of them. */
	public static void groupsShareAChance(GameTestHelper helper) {
		withPack(helper, writePack("group/randomloot/trait/both.json", """
				{ "name": "Both", "description": "{0.1.add}", "fits": ["#weapons"],
				  "effects": [{ "type": "run_all", "on": "hit", "chance": 0.5, "cost": 2, "effects": [
				    { "type": "count", "counter": "a" }, { "type": "count", "counter": "b", "add": 1 }] }] }
				""", "group/randomloot/trait/either.json", """
				{ "name": "Either", "description": "x", "fits": ["#weapons"],
				  "effects": [{ "type": "pick_one", "on": "hit", "effects": [
				    { "type": "count", "counter": "a" }, { "type": "count", "counter": "b", "weight": 3 },
				    { "type": "count", "counter": "never", "weight": 0 }] }] }
				"""), () -> {
			ItemStack both = newTool(ToolType.SWORD, "group:both");
			ServerPlayer player = survivalPlayerHolding(helper, both);
			LivingEntity cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
			for (int i = 0; i < 40; i++) {
				TraitDispatch.hit(both, cow, player);
			}
			int a = counter(both, "group:both", "a");
			helper.assertTrue(a > 0 && a < 40 && a == counter(both, "group:both", "b"),
					"the two should happen together, half the time: " + storedTrait(both, "group:both"));
			helper.assertTrue(both.getDamageValue() == 40 + 2 * a, "each run costs 2: " + both.getDamageValue());

			ItemStack either = newTool(ToolType.SWORD, "group:either");
			player.setItemInHand(InteractionHand.MAIN_HAND, either);
			for (int i = 0; i < 200; i++) {
				TraitDispatch.hit(either, cow, player);
			}
			a = counter(either, "group:either", "a");
			int b = counter(either, "group:either", "b");
			helper.assertTrue(a + b == 200 && a > 20 && b > a && counter(either, "group:either", "never") == 0,
					"one each time, by weight: " + storedTrait(either, "group:either"));
		});
		helper.succeed();
	}

	/** Each thing a holder does reaches the gear they use, through the game's own doing where a loader has to tell. */
	public static void holderEventsReachGear(GameTestHelper helper) {
		String effects = Stream.of("jump", "land", "sneak", "unsneak", "eat", "equip", "shield_block")
				.map(on -> "{ \"type\": \"count\", \"on\": \"" + on + "\", \"counter\": \"" + on + "\""
						+ (on.equals("land") ? ", \"add\": { \"from\": \"fall_distance\" }" : "")
						+ (on.equals("shield_block") ? ", \"add\": { \"from\": \"damage\" }" : "") + " }")
				.collect(Collectors.joining(", "));
		withPack(helper, writePack("do/randomloot/trait/diary.json",
				"{ \"name\": \"Diary\", \"description\": \"x\", \"fits\": [\"#any\"], \"effects\": [" + effects + "] }"), () -> {
			enablePvp(helper);
			ServerPlayer player = mockVulnerablePlayer(helper);
			ServerPlayer attacker = mockVulnerablePlayer(helper);
			HolderWatch.tick(player);
			ItemStack chest = newArmor(ToolType.CHESTPLATE, "do:diary");
			ItemStack spare = newArmor(ToolType.CHESTPLATE, "do:diary");
			player.setItemInHand(InteractionHand.MAIN_HAND, spare);
			player.setItemSlot(EquipmentSlot.CHEST, chest);
			HolderWatch.tick(player);
			HolderWatch.tick(player);
			fall(player, 5);
			player.setPose(Pose.CROUCHING);
			HolderWatch.tick(player);
			player.setPose(Pose.STANDING);
			HolderWatch.tick(player);
			player.jumpFromGround();
			eatBread(player);
			raiseShield(helper, player, 1.0f);
			attacker.setPos(player.position());
			freshHit(helper, player, player.damageSources().playerAttack(attacker), 4.0f);
			CompoundTag seen = storedTrait(chest, "do:diary").getCompoundOrEmpty("counters");
			for (String on : List.of("jump", "sneak", "unsneak", "eat", "equip")) {
				helper.assertTrue(seen.getIntOr(on, 0) == 1, on + " should have come once: " + seen);
			}
			helper.assertTrue(seen.getIntOr("land", 0) == 5 && seen.getIntOr("shield_block", 0) == 4,
					"with how far and how much: " + seen);
			helper.assertTrue(storedTrait(spare, "do:diary").getCompoundOrEmpty("counters").isEmpty(),
					"a chestplate in the hand is not in use");
		});
		helper.succeed();
	}

	/** Every example of TRAIT_BLOCKS.md is one a player can copy. */
	public static void deedsReachGear(GameTestHelper helper) {
		String effects = Stream.of("critical_hit", "level_up", "pickup", "pickup_experience", "sleep", "fish", "breed", "trade",
				"low_health", "custom", "enter_biome", "enter_dimension")
				.map(on -> "{ \"type\": \"count\", \"on\": \"" + on + "\", \"counter\": \"" + on + "\""
						+ (List.of("pickup", "pickup_experience", "trade", "custom").contains(on) ? ", \"add\": { \"from\": \"amount\" }" : "")
						+ (on.equals("pickup") ? ", \"when\": { \"item_type\": \"minecraft:coal\" }" : "")
						+ (on.equals("low_health") ? ", \"health_below\": 0.5" : "")
						+ (on.equals("custom") ? ", \"custom_event\": \"do:thing\"" : "") + " }")
				.collect(Collectors.joining(", "));
		withPack(helper, writePack("do/randomloot/trait/diary.json",
				"{ \"name\": \"Diary\", \"description\": \"x\", \"fits\": [\"#any\"], \"effects\": [" + effects + "] }"), () -> {
			ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.SWORD, "do:diary"));
			ItemStack sword = player.getMainHandItem();
			HolderWatch.tick(player);

			LivingEntity cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
			player.crit(cow);
			helper.assertTrue(counter(sword, "do:diary", "critical_hit") == 0, "the hit itself comes first");
			sword.hurtEnemy(cow, player);
			sword.hurtEnemy(cow, player);

			pickUp(player, new ItemStack(Items.COAL, 3));
			pickUp(player, new ItemStack(Items.STICK, 5));
			pickUpOrb(player, 7);
			doDeeds(helper, player);
			LootUtils.addXp(sword, player, GearStats.maxXp(LootUtils.getLevel(sword)));

			// Below half once, however often it is hurt down there.
			for (float health : new float[] { 15, 9, 5, 20, 8 }) {
				player.setHealth(health);
				HolderWatch.tick(player);
			}
			CommandSourceStack console = helper.getLevel().getServer().createCommandSourceStack().withSuppressedOutput()
					.withEntity(player);
			helper.getLevel().getServer().getCommands().performPrefixedCommand(console, "randomloot trigger @s do:thing 4");
			helper.getLevel().getServer().getCommands().performPrefixedCommand(console, "randomloot trigger @s do:other 9");

			Map<String, Integer> expected = Map.of("critical_hit", 1, "level_up", 1, "pickup", 3, "pickup_experience", 7, "fish", 1,
					"breed", 1, "trade", 2, "low_health", 2, "custom", 4, "enter_biome", 0);
			expected.forEach((on, times) -> helper.assertTrue(counter(sword, "do:diary", on) == times,
					on + " should be at " + times + ", not " + counter(sword, "do:diary", on)));
			player.discard();
		});
		helper.succeed();
	}

	/** A trait can heal its holder out of dying, but not out of /kill. */
	public static void traitsCheatDeath(GameTestHelper helper) {
		withPack(helper, writePack("do/randomloot/trait/phoenix.json", """
				{ "name": "Phoenix", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "give", "what": "health", "on": "death", "amount": 6 }] }"""), () -> {
			ServerPlayer player = mockVulnerablePlayer(helper);
			player.setItemInHand(InteractionHand.MAIN_HAND, newTool(ToolType.SWORD, "do:phoenix"));
			freshHit(helper, player, player.damageSources().generic(), 1000);
			helper.assertTrue(player.isAlive() && player.getHealth() == 6, "should live on with 6, not " + player.getHealth());
			freshHit(helper, player, player.damageSources().genericKill(), 1000);
			helper.assertTrue(player.isDeadOrDying(), "nobody cheats /kill");
			player.discard();
		});
		helper.succeed();
	}

	/** A trait can repair its gear out of breaking, and only its own. */
	public static void traitsSaveBreakingGear(GameTestHelper helper) {
		withPack(helper, writePack("do/randomloot/trait/last.json", """
				{ "name": "Last Stand", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "give", "what": "durability", "target": "holder", "on": "item_break", "amount": 20, "every": 1 },
				              { "type": "give", "what": "durability", "target": "holder", "on": "item_break", "amount": -50 }] }"""), () -> {
			for (String trait : List.of("do:last", "critical")) {
				ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.SWORD, trait));
				ItemStack sword = player.getMainHandItem();
				int max = sword.getMaxDamage();
				sword.setDamageValue(max - 1);
				sword.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
				if (trait.equals("critical")) {
					helper.assertTrue(sword.isEmpty(), "should break without the trait");
				} else {
					helper.assertTrue(sword.getDamageValue() == max - 20, "should have 20 left, has " + (max - sword.getDamageValue()));
				}
				player.discard();
			}
		});
		helper.succeed();
	}

	/** Conditions on other traits, and a bonus for a set that comes once however many pieces there are. */
	public static void traitsKnowEachOther(GameTestHelper helper) {
		withPack(helper, writePack("set/randomloot/trait/wolf.json", """
				{ "name": "Wolf", "description": "x", "fits": ["#any"], "levels": { "max": 3 },
				  "effects": [
				    { "type": "count", "on": "jump", "counter": "each" },
				    { "type": "count", "on": ["jump", "hurt"], "counter": "set",
				      "when": ["first_of_set", { "from": "trait_pieces", "at_least": 3 }] },
				    { "type": "count", "on": "jump", "counter": "levels", "add": { "from": "trait_levels" } }] }
				""", "set/randomloot/trait/friend.json", """
				{ "name": "Friend", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "count", "on": "hit", "counter": "with", "when": { "has_trait": "set:wolf" },
				                "add": { "from": "trait_level", "trait": "set:wolf" } }] }
				"""), () -> {
			enablePvp(helper);
			ServerPlayer player = mockVulnerablePlayer(helper);
			ItemStack sword = newTool(ToolType.SWORD, "set:wolf");
			ItemStack chest = newArmor(ToolType.CHESTPLATE, "set:wolf", "set:wolf");
			ItemStack boots = newArmor(ToolType.BOOTS, "set:wolf");
			player.setItemInHand(InteractionHand.MAIN_HAND, sword);
			player.setItemSlot(EquipmentSlot.CHEST, chest);
			player.jumpFromGround();
			helper.assertTrue(counter(chest, "set:wolf", "set") + counter(sword, "set:wolf", "set") == 0, "two are no set");
			helper.assertTrue(counter(chest, "set:wolf", "levels") == 3, "levels 1 and 2");
			player.setItemSlot(EquipmentSlot.FEET, boots);
			player.jumpFromGround();
			Supplier<Integer> sets = () -> Stream.of(sword, chest, boots).mapToInt(gear -> counter(gear, "set:wolf", "set")).sum();
			helper.assertTrue(sets.get() == 1, "once for the three: " + sets.get());
			helper.assertTrue(counter(boots, "set:wolf", "each") == 1 && counter(chest, "set:wolf", "each") == 2,
					"without the condition each piece answers");
			// The sword is first, but only armor hears of this.
			freshHit(helper, player, player.damageSources().generic(), 4.0f);
			helper.assertTrue(sets.get() == 2, "once for the hit: " + sets.get());

			LivingEntity cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
			ItemStack alone = newTool(ToolType.SWORD, "set:friend");
			ItemStack both = newTool(ToolType.SWORD, "set:friend", "set:wolf", "set:wolf");
			TraitDispatch.hit(alone, cow, player);
			TraitDispatch.hit(both, cow, player);
			helper.assertTrue(counter(alone, "set:friend", "with") == 0 && counter(both, "set:friend", "with") == 2,
					"only next to the other trait, by its level");
			player.discard();
		});
		helper.succeed();
	}

	/** Conditions on a right-click, and one that replaces the crouch a vein needs by default. */
	public static void conditionsDecide(GameTestHelper helper) {
		withPack(helper, writePack("if/randomloot/trait/swift.json", """
				{ "name": "Swift", "description": "x", "fits": ["pickaxe"],
				  "effects": [{ "type": "apply_effect", "on": "use_on_block", "effect": "minecraft:speed", "seconds": 5,
				                "block_type": "minecraft:stone", "when": ["crouching", "always"], "cost": 3 }] }
				""", "if/randomloot/trait/vein.json", """
				{ "name": "Vein", "description": "x", "fits": ["pickaxe"],
				  "effects": [{ "type": "break_blocks", "on": "block_break", "shape": "vein", "when": "standing" }] }
				"""), () -> {
			ItemStack swift = newTool(ToolType.PICKAXE, "if:swift");
			ServerPlayer player = survivalPlayerHolding(helper, swift);
			BlockPos gold = new BlockPos(0, 1, 0);
			BlockPos stone = new BlockPos(2, 1, 0);
			helper.setBlock(gold, Blocks.GOLD_BLOCK);
			helper.setBlock(stone, Blocks.STONE);

			useOnBlock(helper, player, stone);
			helper.assertFalse(player.hasEffect(MobEffects.SPEED), "it should wait for a crouch");
			player.setShiftKeyDown(true);
			player.setPose(Pose.CROUCHING);
			useOnBlock(helper, player, gold);
			helper.assertFalse(player.hasEffect(MobEffects.SPEED), "and for stone");
			helper.assertTrue(swift.getDamageValue() == 0, "neither should cost anything");
			useOnBlock(helper, player, stone);
			helper.assertTrue(player.hasEffect(MobEffects.SPEED), "crouching at stone should work");
			helper.assertTrue(swift.getDamageValue() == 3, "and cost 3, not " + swift.getDamageValue());

			ItemStack vein = newTool(ToolType.PICKAXE, "if:vein");
			LootUtils.setStats(vein, 8.0f);
			player.setItemInHand(InteractionHand.MAIN_HAND, vein);
			for (int z = 1; z <= 2; z++) {
				helper.setBlock(new BlockPos(0, 1, z), Blocks.GOLD_BLOCK);
			}
			player.gameMode.destroyBlock(helper.absolutePos(gold));
			helper.assertBlockPresent(Blocks.GOLD_BLOCK, new BlockPos(0, 1, 1));
			player.setShiftKeyDown(false);
			player.setPose(Pose.STANDING);
			player.gameMode.destroyBlock(helper.absolutePos(new BlockPos(0, 1, 1)));
			helper.assertBlockNotPresent(Blocks.GOLD_BLOCK, new BlockPos(0, 1, 2));
		});
		helper.succeed();
	}

	/** A charge fits groups and effects that keep state themselves, shows next to other details, and is spent by a change that waits a tick. */
	public static void chargeWorksOnAnyAction(GameTestHelper helper) {
		withPack(helper, writePack("ch/randomloot/trait/trail.json", """
				{ "name": "Trail", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "run_all", "on": "block_break", "charge": 1,
				                "effects": [{ "type": "change_blocks", "into": "minecraft:glass" }] }] }""",
				"ch/randomloot/trait/streak.json", """
				{ "name": "Streak", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "count", "on": "hit", "counter": "hits", "tooltip": "{count} hits", "charge": 5 }] }""",
				"ch/randomloot/trait/study.json", """
				{ "name": "Study", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "give", "what": "experience", "on": "block_break", "amount": 3, "keep_amount": true, "every": 10, "every_tooltip": "{percent}%", "charge": 5 }] }""",
				"ch/randomloot/trait/end.json", """
				{ "name": "End", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "bonus_damage", "amount": 1000000, "on": "hit", "cost": 7 }] }"""), () -> {
			ServerLevel level = helper.getLevel();
			ItemStack pick = newTool(ToolType.PICKAXE, "ch:trail");
			ServerPlayer player = survivalPlayerHolding(helper, pick);
			GearTags.mutate(pick, Modifier.MODTAG, traits -> {
				CompoundTag saved = traits.getCompoundOrEmpty("ch:trail").copy();
				saved.putLong(ModifierConstants.CHARGED, level.getGameTime() - 40);
				traits.put("ch:trail", saved);
			});
			for (int x = 0; x < 2; x++) {
				BlockPos pos = new BlockPos(x, 1, 1);
				helper.setBlock(pos, Blocks.AIR);
				TraitDispatch.blockBroken(pick, Blocks.STONE.defaultBlockState(), helper.absolutePos(pos), player);
			}
			// Both were broken in one tick, with one charge.
			Later.onServerTick();
			helper.assertBlockPresent(Blocks.GLASS, new BlockPos(0, 1, 1));
			helper.assertBlockPresent(Blocks.AIR, new BlockPos(1, 1, 1));

			for (String trait : List.of("ch:streak", "ch:study")) {
				Component details = ModifierRegistry.getModifier(trait).writeDetailsToLore(level);
				helper.assertTrue(details != null && details.getString().contains("Charged") && details.getString().contains(", "),
						trait + " should show its charge and its own details, got " + details);
			}
			helper.assertTrue(TraitEffectTypes.charge(level, level.getGameTime() - 1000, 200_000_000) > 0, "a long charge should still fill up");

			ItemStack end = newTool(ToolType.SWORD, "ch:end");
			player.setItemInHand(InteractionHand.MAIN_HAND, end);
			LivingEntity cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
			cow.setHealth(0);
			TraitDispatch.hit(end, cow, player);
			helper.assertTrue(end.getDamageValue() == 1,
					"failing to hurt should only cost the hit's own point, cost " + end.getDamageValue());
			helper.succeed();
		});
	}

	/**
	 * A combo whose effect waits for the broken block to go is asked twice whether it is in
	 * time, and has noted the event by the second. Both have to give the same answer.
	 */
	public static void combosHoldForChangesThatWait(GameTestHelper helper) {
		withPack(helper, writePack("co/randomloot/trait/rush.json", """
				{ "name": "Rush", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "change_blocks", "on": "block_break", "into": "minecraft:glass", "within": 2, "cost": 7 }] }""",
				"co/randomloot/trait/group.json", """
				{ "name": "Group", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "run_all", "on": "block_break", "within": 2, "cost": 7,
				                "effects": [{ "type": "change_blocks", "into": "minecraft:glass" }] }] }""",
				"co/randomloot/trait/long.json", """
				{ "name": "Long", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "give", "what": "durability", "target": "holder", "on": "use", "amount": -5, "within": 100000000 }] }"""), () -> {
			record Case(boolean soon, boolean blocked) {
			}
			long now = helper.getLevel().getGameTime();
			BlockPos spot = new BlockPos(1, 1, 1);
			ServerPlayer player = survivalPlayerHolding(helper, ItemStack.EMPTY);
			// The world is younger than this one's window, which is no reason for the first to count.
			ItemStack fresh = oldGear(player, ToolType.PICKAXE, "co:long", tag -> { });
			TraitDispatch.use(fresh, player);
			helper.assertTrue(fresh.getDamageValue() == 0, "the first is not a combo");
			TraitDispatch.use(fresh, player);
			helper.assertTrue(fresh.getDamageValue() == 5, "the second is");
			for (String trait : List.of("co:rush", "co:group")) {
				// How long ago the last block was, what is there now, and whether that should change.
				for (Case each : List.of(new Case(false, false), new Case(true, false), new Case(true, true))) {
					boolean soon = each.soon;
					boolean blocked = each.blocked;
					ItemStack pick = oldGear(player, ToolType.PICKAXE, trait, tag -> tag.putLong(ModifierConstants.CHARGED, now - (soon ? 20 : 60)));
					helper.setBlock(spot, blocked ? Blocks.CHEST : Blocks.AIR);
					TraitDispatch.blockBroken(pick, Blocks.STONE.defaultBlockState(), helper.absolutePos(spot), player);
					helper.assertTrue(storedTrait(pick, trait).getLongOr(ModifierConstants.CHARGED, 0) == now, "every block counts");
					Later.onServerTick();
					boolean changes = soon && !blocked;
					String when = trait + (soon ? " in time" : " too late") + (blocked ? ", with a chest there" : "");
					helper.assertBlockPresent(changes ? Blocks.GLASS : blocked ? Blocks.CHEST : Blocks.AIR, spot);
					// Mining the block costs 1 as well.
					int cost = changes ? 8 : 1;
					helper.assertTrue(pick.getDamageValue() == cost, when + " should cost " + cost + ", cost " + pick.getDamageValue());
					helper.assertTrue(storedTrait(pick, trait).getLongOr(ModifierConstants.CHARGED, 0) == now, when + " should stay noted");
				}
			}
		});
		helper.succeed();
	}

	/** {@code when} can ask about the target, and a critical hit knows what the target's health was before it too. */
	public static void whenAsksAboutTheTarget(GameTestHelper helper) {
		withPack(helper, writePack("who/randomloot/trait/opener.json", """
				{ "name": "Opener", "description": "x", "fits": ["sword"],
				  "effects": [{ "type": "count", "on": "critical_hit", "counter": "fresh", "when": { "target": "full_health" } },
				              { "type": "count", "on": "hit", "counter": "burning", "when": { "target": "on_fire" } },
				              { "type": "count", "on": "hit", "counter": "healthy", "when": { "holder": "full_health" } }] }
				"""), () -> {
			ItemStack sword = newTool(ToolType.SWORD, "who:opener");
			ServerPlayer player = survivalPlayerHolding(helper, sword);
			LivingEntity golem = helper.spawn(EntityTypes.IRON_GOLEM, new BlockPos(1, 2, 1));
			for (int i = 0; i < 2; i++) {
				golem.damageCooldownTime = 0;
				TraitDispatch.criticalHit(player, golem);
				helper.hurt(golem, golem.damageSources().playerAttack(player), 1.0f);
				TraitDispatch.hit(sword, golem, player);
				golem.setRemainingFireTicks(100);
				player.setHealth(5);
			}
			String saved = GearTags.read(sword, Modifier.MODTAG).getCompoundOrEmpty("who:opener").toString();
			helper.assertTrue(Stream.of("fresh", "burning", "healthy").allMatch(counter -> saved.matches(".*" + counter + "[^a-z]*1\\D.*")),
					"each should count one of the two hits: " + saved);
		});
		helper.succeed();
	}
}
