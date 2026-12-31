package dev.marston.randomloot.gametest;

import static dev.marston.randomloot.gametest.GameTestHelpers.advancementDone;
import static dev.marston.randomloot.gametest.GameTestHelpers.assertAdvancementDone;
import static dev.marston.randomloot.gametest.GameTestHelpers.clearFuzzArena;
import static dev.marston.randomloot.gametest.GameTestHelpers.counter;
import static dev.marston.randomloot.gametest.GameTestHelpers.enablePvp;
import static dev.marston.randomloot.gametest.GameTestHelpers.freshHit;
import static dev.marston.randomloot.gametest.GameTestHelpers.fuzzMob;
import static dev.marston.randomloot.gametest.GameTestHelpers.mockVulnerablePlayer;
import static dev.marston.randomloot.gametest.GameTestHelpers.newArmor;
import static dev.marston.randomloot.gametest.GameTestHelpers.newTool;
import static dev.marston.randomloot.gametest.GameTestHelpers.oldGear;
import static dev.marston.randomloot.gametest.GameTestHelpers.removeFuzzArena;
import static dev.marston.randomloot.gametest.GameTestHelpers.resetFuzzArena;
import static dev.marston.randomloot.gametest.GameTestHelpers.rightClick;
import static dev.marston.randomloot.gametest.GameTestHelpers.run;
import static dev.marston.randomloot.gametest.GameTestHelpers.survivalPlayerHolding;
import static dev.marston.randomloot.gametest.GameTestHelpers.useOnBlock;
import static dev.marston.randomloot.gametest.GameTestHelpers.withPack;
import static dev.marston.randomloot.gametest.GameTestHelpers.writePack;

import dev.marston.randomloot.loot.GearTags;
import dev.marston.randomloot.loot.LootItem;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.TraitGrant;
import dev.marston.randomloot.loot.modifiers.Later;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import dev.marston.randomloot.loot.modifiers.effects.AttributeBoost;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** What the effects of a datapack trait do. */
public final class TraitEffectGameTests {

	private TraitEffectGameTests() {
	}

	/**
	 * A trait that only exists in a datapack works like any other: a real pack over the
	 * running server's own data adds it, a command puts it on a sword, and a real attack
	 * sets it off, for the targets its vanilla loot condition lets through and no others.
	 * The server's own traits are back in play before the test returns, so no other test
	 * sees the pack.
	 */
	public static void datapackTraitsLoad(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		Path root = writePack("ice/randomloot/trait/frostbite.json", """
				{
				  "name": "Frostbite",
				  "description": "Slows zombies for {seconds} seconds.",
				  "fits": ["#weapons"],
				  "effects": [
				    { "type": "apply_effect", "on": "hit", "effect": "minecraft:slowness", "seconds": 5,
				      "requirements": { "type": "minecraft:entity_properties", "entity": "target_entity",
				                        "predicate": { "minecraft:entity_type": "minecraft:zombie" } } }
				  ]
				}
				""");
		withPack(helper, root, () -> {
			ItemStack sword = newTool(ToolType.SWORD);
			ServerPlayer player = survivalPlayerHolding(helper, sword);
			helper.assertTrue(run(server.getCommands(), player.createCommandSourceStack()
					.withPermission(PermissionSet.ALL_PERMISSIONS), "randomloot trait add ice:frostbite") == 1,
					"the command should take a datapack trait by its id");
			helper.assertTrue(LootUtils.getModifiers(sword).stream().anyMatch(t -> t.name().equals("Frostbite")),
					"the sword should carry the datapack trait");

			LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
			LivingEntity cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 2, 1));
			player.attack(zombie);
			player.attack(cow);
			helper.assertTrue(zombie.hasEffect(MobEffects.SLOWNESS), "the zombie should be slowed");
			helper.assertFalse(cow.hasEffect(MobEffects.SLOWNESS), "the condition should spare the cow");
		});

		helper.assertTrue(ModifierRegistry.getModifier("ice:frostbite") == null, "the pack should be gone again");
		helper.succeed();
	}

	/**
	 * Effects of one trait do not get in each other's way: both bonuses for full health pay out, and
	 * the kill that Combo's bonus damage makes is still counted after Combo saves its timer.
	 */
	public static void effectsShareATrait(GameTestHelper helper) {
		withPack(helper, writePack("mix/randomloot/trait/mix.json", """
				{ "name": "Mix", "description": "x", "fits": ["#weapons"],
				  "effects": [{ "type": "bonus_damage", "on": "hit", "share": 100, "within": 5 },
				              { "type": "count", "on": "kill", "counter": "kills", "per_type": true }] }
				""", "mix/randomloot/trait/twice.json", """
				{ "name": "Twice", "description": "x", "fits": ["#weapons"],
				  "effects": [{ "type": "bonus_damage", "on": "hit", "when": { "target": "full_health" }, "share": 0.5 },
				              { "type": "bonus_damage", "on": "hit", "when": { "target": "full_health" }, "share": 0.5 }] }
				"""), () -> {
			ItemStack sword = newTool(ToolType.SWORD, "mix:twice");
			LootUtils.setStats(sword, 4.0f);
			ServerPlayer player = survivalPlayerHolding(helper, sword);
			float share = LootItem.getAttackDamage(sword, ToolType.SWORD) * 0.5f;

			LivingEntity golem = helper.spawn(EntityTypes.IRON_GOLEM, new BlockPos(1, 2, 1));
			helper.hurt(golem, golem.damageSources().playerAttack(player), 1.0f);
			float before = golem.getHealth();
			TraitDispatch.hit(sword, golem, player);
			helper.assertTrue(Math.abs(before - golem.getHealth() - 2 * share) < 0.1f,
					"both first strikes should land, took " + (before - golem.getHealth()) + " of " + 2 * share);

			// Twice, since the first hit may only start the timer.
			ItemStack combo = newTool(ToolType.SWORD, "mix:mix");
			player.setItemInHand(InteractionHand.MAIN_HAND, combo);
			TraitDispatch.hit(combo, golem, player);
			TraitDispatch.hit(combo, golem, player);
			helper.assertTrue(golem.isDeadOrDying(), "Combo should finish the golem");
			CompoundTag saved = GearTags.read(combo, Modifier.MODTAG).getCompoundOrEmpty("mix:mix");
			helper.assertTrue(saved.getCompoundOrEmpty("counters").getIntOr("kills/minecraft:iron_golem", 0) == 1,
					"the kill should still be counted: " + saved);
			helper.assertTrue(saved.getLongOr("charged", 0L) == helper.getLevel().getGameTime(),
					"and Combo's timer saved: " + saved);
		});
		helper.succeed();
	}

	/**
	 * Armor that hurts whoever hurts its wearer, worn by both sides: each strikes back once
	 * and not at being struck back.
	 */
	public static void retaliationEnds(GameTestHelper helper) {
		enablePvp(helper);
		withPack(helper, writePack("spite/randomloot/trait/spite.json", """
				{ "name": "Spite", "description": "x", "fits": ["#armor"],
				  "effects": [{ "type": "bonus_damage", "on": "hurt", "target": "target", "amount": 1 }] }
				"""), () -> {
			ServerPlayer one = mockVulnerablePlayer(helper);
			ServerPlayer two = mockVulnerablePlayer(helper);
			for (ServerPlayer player : List.of(one, two)) {
				ItemStack chestplate = newArmor(ToolType.CHESTPLATE);
				TraitGrant.force(chestplate, ModifierRegistry.getModifier("spite:spite"));
				player.setItemSlot(EquipmentSlot.CHEST, chestplate);
			}
			freshHit(helper, one, one.damageSources().playerAttack(two), 4.0f);
			helper.assertTrue(two.getHealth() < two.getMaxHealth(), "the attacker should be struck back");
			helper.assertTrue(two.isAlive() && one.isAlive(), "and only once");
		});
		helper.succeed();
	}

	/** An attribute lasts while the gear is in use and its condition holds, and no longer. */
	public static void attributesLastWhileHeld(GameTestHelper helper) {
		withPack(helper, writePack("attr/randomloot/trait/reach.json", """
				{ "name": "Reach", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "attribute", "attribute": "minecraft:block_interaction_range", "amount": 2,
				                "when": "standing" }] }
				"""), () -> {
			ServerPlayer player = mockVulnerablePlayer(helper);
			ItemStack tool = newTool(ToolType.PICKAXE, "attr:reach");
			ItemStack chest = newArmor(ToolType.CHESTPLATE, "attr:reach");
			double before = player.blockInteractionRange();
			AttributeBoost.onServerTick();
			TraitDispatch.tick(tool, player);
			TraitDispatch.tick(chest, player);
			helper.assertTrue(player.blockInteractionRange() == before + 4, "two pieces: " + player.blockInteractionRange());
			AttributeBoost.onServerTick();
			TraitDispatch.tick(tool, player);
			AttributeBoost.onServerTick();
			helper.assertTrue(player.blockInteractionRange() == before + 2, "one put away: " + player.blockInteractionRange());
			player.setPose(Pose.CROUCHING);
			TraitDispatch.tick(tool, player);
			AttributeBoost.onServerTick();
			helper.assertTrue(player.blockInteractionRange() == before, "crouching: " + player.blockInteractionRange());
		});
		helper.succeed();
	}

	/** Shapes of blocks, by breaking one and by clicking one. */
	public static void breakBlocksInShapes(GameTestHelper helper) {
		withPack(helper, writePack("dig/randomloot/trait/tunnel.json", """
				{ "name": "Tunnel", "description": "x", "fits": ["pickaxe"],
				  "effects": [{ "type": "break_blocks", "shape": "line", "length": 3 }] }
				""", "dig/randomloot/trait/click.json", """
				{ "name": "Click", "description": "x", "fits": ["pickaxe"],
				  "effects": [{ "type": "break_blocks", "shape": "vein", "on": "use_on_block", "reach": 9, "max": 3,
				                "blocks": ["minecraft:stone", "minecraft:bedrock"] }] }
				"""), () -> {
			ItemStack tunnel = newTool(ToolType.PICKAXE, "dig:tunnel");
			ServerPlayer player = survivalPlayerHolding(helper, tunnel);
			player.setXRot(90);
			BlockPos top = new BlockPos(1, 7, 1);
			Runnable column = () -> {
				for (int down = 0; down < 6; down++) {
					helper.setBlock(top.below(down), down == 2 ? Blocks.BEDROCK : Blocks.STONE);
				}
			};
			column.run();
			TraitDispatch.blockBroken(tunnel, Blocks.STONE.defaultBlockState(), helper.absolutePos(top), player);
			for (int down = 0; down < 6; down++) {
				boolean gone = down == 1 || down == 3;
				helper.assertTrue(helper.getBlockState(top.below(down)).isAir() == gone,
						"three below, but not bedrock: " + down);
			}
			helper.assertTrue(tunnel.getDamageValue() == 3, "one for each block: " + tunnel.getDamageValue());

			column.run();
			ItemStack click = newTool(ToolType.PICKAXE, "dig:click");
			player.setItemInHand(InteractionHand.MAIN_HAND, click);
			BlockPos low = top.below(5);
			useOnBlock(helper, player, low);
			for (int down = 0; down < 6; down++) {
				helper.assertTrue(helper.getBlockState(top.below(down)).isAir() == (down > 2),
						"the clicked one and what connects to it, up to the bedrock: " + down);
				helper.setBlock(top.below(down), Blocks.AIR);
			}
		});
		helper.succeed();
	}

	/** Effects that used to be tied to one event and one kind of block, on others. */
	public static void traitsChangeBlocks(GameTestHelper helper) {
		withPack(helper, writePack("do/randomloot/trait/midas.json", """
				{ "name": "Midas", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "change_blocks", "on": "use_on_block", "blocks": "minecraft:stone",
				                "into": "minecraft:gold_block", "radius": 1, "max": 5 }] }""",
				"do/randomloot/trait/refill.json", """
				{ "name": "Refill", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "change_blocks", "on": "block_break", "blocks": "minecraft:stone",
				                "into": "minecraft:cobblestone" }] }""",
				"do/randomloot/trait/once.json", """
				{ "name": "Once", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "run_all", "on": "block_break", "cost": 7, "cooldown": 600,
				                "effects": [{ "type": "change_blocks", "into": "minecraft:cobblestone" }] }] }""",
				"do/randomloot/trait/magma.json", """
				{ "name": "Magma", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "change_blocks", "on": "jump", "center": "below", "shape": "disc", "radius": 1, "blocks": "minecraft:lava",
				                "into": "minecraft:obsidian" }] }""",
				"do/randomloot/trait/tap.json", """
				{ "name": "Tap", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "break_blocks", "on": "use_on_block", "shape": "vein", "reach": 5 }] }""",
				"do/randomloot/trait/wisp.json", """
				{ "name": "Wisp", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "place_block", "on": "hit", "target": "target", "block": "minecraft:soul_fire" }] }"""), () -> {
			ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.PICKAXE, "do:midas"));
			ServerLevel level = helper.getLevel();
			BlockPos floor = resetFuzzArena(helper);
			player.setPos(Vec3.atBottomCenterOf(floor.above()));

			BlockPos clicked = floor.offset(2, 0, 2);
			level.setBlock(clicked.east(), Blocks.CHEST.defaultBlockState(), 2);
			useOn(player, clicked);
			int gold = 0;
			for (BlockPos pos : BlockPos.betweenClosed(clicked.offset(-1, 0, -1), clicked.offset(1, 0, 1))) {
				gold += level.getBlockState(pos).is(Blocks.GOLD_BLOCK) ? 1 : 0;
			}
			helper.assertTrue(gold == 5 && level.getBlockState(clicked).is(Blocks.GOLD_BLOCK), "should make 5 gold blocks, not " + gold);
			helper.assertTrue(level.getBlockState(clicked.east()).is(Blocks.CHEST), "and leave the chest");

			// The broken block is changed once it is gone, and still drops.
			player.setItemInHand(InteractionHand.MAIN_HAND, newTool(ToolType.PICKAXE, "do:refill"));
			BlockPos broken = floor.offset(-2, 0, 2);
			player.gameMode.destroyBlock(broken);
			helper.assertTrue(level.getBlockState(broken).isAir(), "not before the tick ends");
			Later.onServerTick();
			helper.assertTrue(level.getBlockState(broken).is(Blocks.COBBLESTONE), "should refill the hole, there is " + level.getBlockState(broken));

			// A group pays and waits for what its effects put off, too.
			ItemStack once = newTool(ToolType.PICKAXE, "do:once");
			player.setItemInHand(InteractionHand.MAIN_HAND, once);
			BlockPos first = floor.offset(-2, 0, -2);
			BlockPos second = floor.offset(-2, 0, -1);
			player.gameMode.destroyBlock(first);
			int worn = once.getDamageValue();
			Later.onServerTick();
			helper.assertTrue(level.getBlockState(first).is(Blocks.COBBLESTONE), "the group should refill the hole");
			helper.assertTrue(once.getDamageValue() == worn + 7, "and pay 7 once, not " + (once.getDamageValue() - worn));
			player.gameMode.destroyBlock(second);
			Later.onServerTick();
			helper.assertTrue(level.getBlockState(second).isAir(), "and then cool down");

			player.setItemInHand(InteractionHand.MAIN_HAND, newTool(ToolType.PICKAXE, "do:magma"));
			level.setBlock(floor, Blocks.LAVA.defaultBlockState(), 2);
			player.jumpFromGround();
			helper.assertTrue(level.getBlockState(floor).is(Blocks.OBSIDIAN), "should turn lava, there is " + level.getBlockState(floor));

			player.setItemInHand(InteractionHand.MAIN_HAND, newTool(ToolType.PICKAXE, "do:tap"));
			BlockPos ore = floor.offset(3, 1, -3);
			level.setBlock(ore, Blocks.COAL_ORE.defaultBlockState(), 2);
			level.setBlock(ore.above(), Blocks.COAL_ORE.defaultBlockState(), 2);
			useOn(player, ore);
			helper.assertTrue(level.getBlockState(ore).isAir() && level.getBlockState(ore.above()).isAir(), "should mine the clicked vein");

			player.setItemInHand(InteractionHand.MAIN_HAND, newTool(ToolType.SWORD, "do:wisp"));
			BlockPos soil = floor.offset(-3, 0, -3);
			level.setBlock(soil, Blocks.SOUL_SAND.defaultBlockState(), 2);
			LivingEntity cow = fuzzMob(helper, soil.above());
			cow.setOnGround(true);
			player.getMainHandItem().hurtEnemy(cow, player);
			helper.assertTrue(level.getBlockState(soil.above()).is(Blocks.SOUL_FIRE), "should light the target's feet, there is " + level.getBlockState(soil.above()));
			removeFuzzArena(helper);
			player.discard();
		});
		helper.succeed();
	}

	/** Nothing reaches out of where the player may build, here a world border along the middle of the arena. */
	public static void effectsRespectProtection(GameTestHelper helper) {
		withPack(helper, writePack("do/randomloot/trait/wide.json", """
				{ "name": "Wide", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "break_blocks", "on": "block_break", "shape": "area", "radius": 2 }] }""",
				"do/randomloot/trait/frost.json", """
				{ "name": "Frost", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "change_blocks", "on": "jump", "center": "below", "shape": "disc", "radius": 2,
				                "blocks": "minecraft:water", "into": "minecraft:frosted_ice" }] }""",
				"do/randomloot/trait/torch.json", """
				{ "name": "Torch", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "place_block", "on": "use_on_block", "block": "minecraft:dirt", "when": "always" }] }""",
				"do/randomloot/trait/moss.json", """
				{ "name": "Moss", "description": "x", "fits": ["#armor"],
				  "effects": [{ "type": "change_blocks", "on": "hurt", "into": "minecraft:moss_block" }] }"""), () -> {
			ServerLevel level = helper.getLevel();
			BlockPos floor = resetFuzzArena(helper);
			WorldBorder border = level.getWorldBorder();
			double x = border.getCenterX();
			double z = border.getCenterZ();
			double size = border.getSize();
			ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.PICKAXE, "do:wide"));
			player.setPos(Vec3.atBottomCenterOf(floor.above()));
			player.setXRot(90);
			try {
				// Its east edge runs between the middle column and the next.
				border.setCenter(floor.getX() + 1 - 500, floor.getZ());
				border.setSize(1000);
				level.setBlock(floor.west(), Blocks.STONE.defaultBlockState(), 2);
				player.gameMode.destroyBlock(floor);
				helper.assertTrue(level.getBlockState(floor.west()).isAir() && level.getBlockState(floor.south()).isAir(), "should mine inside");
				helper.assertTrue(level.getBlockState(floor.east()).is(Blocks.STONE), "but not outside");

				player.setItemInHand(InteractionHand.MAIN_HAND, newTool(ToolType.PICKAXE, "do:frost"));
				level.setBlock(floor.west(), Blocks.WATER.defaultBlockState(), 2);
				level.setBlock(floor.east(), Blocks.WATER.defaultBlockState(), 2);
				player.jumpFromGround();
				helper.assertTrue(level.getBlockState(floor.west()).is(Blocks.FROSTED_ICE), "should freeze inside");
				helper.assertTrue(level.getBlockState(floor.east()).is(Blocks.WATER), "but not outside");

				player.setItemInHand(InteractionHand.MAIN_HAND, newTool(ToolType.PICKAXE, "do:torch"));
				level.setBlock(floor, Blocks.STONE.defaultBlockState(), 2);
				level.setBlock(floor.east(), Blocks.AIR.defaultBlockState(), 2);
				player.setPos(Vec3.atBottomCenterOf(floor.offset(-2, 1, 0)));
				player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
						new BlockHitResult(Vec3.atCenterOf(floor), Direction.EAST, floor, false));
				helper.assertTrue(level.getBlockState(floor.east()).isAir(), "nothing goes outside from a block inside");
				useOn(player, floor);
				helper.assertTrue(level.getBlockState(floor.above()).is(Blocks.DIRT), "but it does on top");

				// Protection only knows players, so nobody else changes blocks.
				ItemStack moss = newArmor(ToolType.CHESTPLATE, "do:moss");
				BlockPos ground = floor.offset(-2, 0, 2);
				level.setBlock(ground, Blocks.STONE.defaultBlockState(), 2);
				LivingEntity mob = fuzzMob(helper, ground.above());
				mob.setOnGround(true);
				TraitDispatch.wearerHurt(moss, mob, level.damageSources().generic(), 1);
				helper.assertTrue(level.getBlockState(ground).is(Blocks.STONE), "a mob should change nothing");
				player.setPos(Vec3.atBottomCenterOf(ground.above()));
				player.setOnGround(true);
				TraitDispatch.wearerHurt(moss, player, level.damageSources().generic(), 1);
				helper.assertTrue(level.getBlockState(ground).is(Blocks.MOSS_BLOCK), "a player should");
			} finally {
				border.setCenter(x, z);
				border.setSize(size);
			}
			removeFuzzArena(helper);
			player.discard();
		});
		helper.succeed();
	}

	private static void useOn(ServerPlayer player, BlockPos pos) {
		player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
	}

	/** The damage of the hit itself, dealt and taken, and what must stay out of it. */
	public static void damageChanges(GameTestHelper helper) {
		withPack(helper, writePack("dmg/randomloot/trait/heavy.json", """
				{ "name": "Heavy", "description": "x", "fits": ["#weapons"],
				  "effects": [{ "type": "change_damage", "on": "hit", "multiply": 3, "add": 1 },
				              { "type": "bonus_damage", "on": "hit", "amount": 2 }] }
				""", "dmg/randomloot/trait/capped.json", """
				{ "name": "Capped", "description": "x", "fits": ["#armor"],
				  "effects": [{ "type": "change_damage", "on": "hurt", "max": 2, "cooldown": 100 }] }
				""", "dmg/randomloot/trait/immune.json", """
				{ "name": "Immune", "description": "x", "fits": ["#armor"],
				  "effects": [{ "type": "change_damage", "on": "hurt", "reduce": 1 }] }
				"""), () -> {
			enablePvp(helper);
			ItemStack heavy = newTool(ToolType.SWORD, "dmg:heavy");
			ServerPlayer player = survivalPlayerHolding(helper, heavy);
			ServerPlayer victim = mockVulnerablePlayer(helper);
			freshHit(helper, victim, player.damageSources().playerAttack(player), 4.0f);
			helper.assertTrue(victim.getHealth() == victim.getMaxHealth() - 13, "3 * 4 + 1, health is " + victim.getHealth());
			freshHit(helper, victim, player.damageSources().thorns(player), 4.0f);
			helper.assertTrue(victim.getHealth() == victim.getMaxHealth() - 4, "thorns are no hit with the sword");

			LivingEntity cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
			TraitDispatch.hit(heavy, cow, player);
			helper.assertTrue(cow.getHealth() == cow.getMaxHealth() - 2, "bonus damage stays as it is: " + cow.getHealth());

			victim.setItemSlot(EquipmentSlot.CHEST, newArmor(ToolType.CHESTPLATE, "dmg:capped"));
			freshHit(helper, victim, victim.damageSources().generic(), 0.5f);
			// Had the small hit, which it leaves alone, started the cooldown, this would be worse.
			freshHit(helper, victim, victim.damageSources().generic(), 15.0f);
			helper.assertTrue(victim.getHealth() == victim.getMaxHealth() - 2, "no more than 2: " + victim.getHealth());
			freshHit(helper, victim, victim.damageSources().genericKill(), Float.MAX_VALUE);
			helper.assertFalse(victim.isAlive(), "/kill gets through");

			ServerPlayer immune = mockVulnerablePlayer(helper);
			immune.setItemSlot(EquipmentSlot.CHEST, newArmor(ToolType.CHESTPLATE, "dmg:immune"));
			freshHit(helper, immune, immune.damageSources().generic(), 15.0f);
			helper.assertTrue(immune.getHealth() == immune.getMaxHealth(), "takes nothing: " + immune.getHealth());
			freshHit(helper, immune, immune.damageSources().fellOutOfWorld(), 4.0f);
			helper.assertTrue(immune.getHealth() == immune.getMaxHealth() - 4, "but the void gets through: " + immune.getHealth());
			freshHit(helper, immune, immune.damageSources().genericKill(), Float.MAX_VALUE);
			helper.assertFalse(immune.isAlive(), "and so does /kill");
			player.discard();
			victim.discard();
			immune.discard();
		});
		helper.succeed();
	}

	/** Drops of blocks and entities, through the game's own breaking and dying. */
	public static void dropsChange(GameTestHelper helper) {
		withPack(helper, writePack("drop/randomloot/trait/dig.json", """
				{ "name": "Dig", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "change_drops", "on": "block_break", "times": 3, "except": "minecraft:cobblestone" },
				              { "type": "change_drops", "on": "block_break", "smelted": true },
				              { "type": "drop", "on": "block_break", "item": "minecraft:stick", "every": 2 }] }
				""", "drop/randomloot/trait/hunt.json", """
				{ "name": "Hunt", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "change_drops", "on": "kill", "times": 0 },
				              { "type": "drop", "on": "kill", "item": "minecraft:diamond_sword", "count": 2 },
				              { "type": "change_drops", "on": "kill", "times": 2 }] }
				""", "drop/randomloot/trait/flood.json", """
				{ "name": "Flood", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "change_drops", "on": "kill", "times": 64, "cooldown": 100 },
				              { "type": "change_drops", "on": "kill", "times": 64, "cooldown": 100 }] }
				"""), () -> {
			ItemStack pick = newTool(ToolType.PICKAXE, "drop:dig");
			ServerPlayer player = survivalPlayerHolding(helper, pick);
			BlockPos spot = new BlockPos(1, 2, 1);
			player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 5, 1))));

			helper.setBlock(spot, Blocks.COAL_ORE);
			player.gameMode.destroyBlock(helper.absolutePos(spot));
			assertDrops(helper, spot, Map.of(Items.COAL, 3));
			helper.setBlock(spot, Blocks.STONE);
			player.gameMode.destroyBlock(helper.absolutePos(spot));
			assertDrops(helper, spot, Map.of(Items.STONE, 1, Items.STICK, 1));

			helper.setBlock(spot, Blocks.SHULKER_BOX);
			ShulkerBoxBlockEntity box = helper.getBlockEntity(spot, ShulkerBoxBlockEntity.class);
			box.setItem(0, new ItemStack(Items.DIAMOND, 5));
			player.gameMode.destroyBlock(helper.absolutePos(spot));
			assertDrops(helper, spot, Map.of(Items.SHULKER_BOX, 1));

			player.setItemInHand(InteractionHand.MAIN_HAND, newTool(ToolType.SWORD, "drop:hunt"));
			Mob zombie = helper.spawn(EntityTypes.ZOMBIE, spot);
			for (EquipmentSlot slot : EquipmentSlot.VALUES) {
				zombie.setItemSlot(slot, ItemStack.EMPTY);
			}
			zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			zombie.setGuaranteedDrop(EquipmentSlot.HEAD);
			helper.hurt(zombie, player.damageSources().playerAttack(player), 1000.0f);
			// Dropped swords are not the mob's own, and neither is the helmet it wore.
			assertDrops(helper, spot, Map.of(Items.DIAMOND_SWORD, 2, Items.IRON_HELMET, 1));

			player.setItemInHand(InteractionHand.MAIN_HAND, newTool(ToolType.SWORD, "drop:flood"));
			LivingEntity cow = helper.spawn(EntityTypes.COW, spot);
			// The second has no room after the first, so its cooldown starts with the next kill.
			for (int expected : new int[] { 64, 64, 1 }) {
				int flood = TraitDispatch.killDrops(cow, player.damageSources().playerAttack(player),
						List.of(new ItemStack(Items.DIAMOND_SWORD))).size();
				helper.assertTrue(flood == expected, "should drop " + expected + ", not " + flood);
			}
			player.discard();
		});
		helper.succeed();
	}

	/** Checks the items lying around {@code spot}, and takes them away. */
	private static void assertDrops(GameTestHelper helper, BlockPos spot, Map<Item, Integer> expected) {
		Map<Item, Integer> found = new HashMap<>();
		for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class,
				new AABB(helper.absolutePos(spot)).inflate(2))) {
			found.merge(item.getItem().getItem(), item.getItem().getCount(), Integer::sum);
			item.discard();
		}
		helper.assertTrue(found.equals(expected), "should drop " + expected + ", not " + found);
	}

	/** Drops come to the holder a moment later, which is when the effect knows whether it did anything. */
	public static void pullingDropsOnlyCostsIfThereAreAny(GameTestHelper helper) {
		ServerPlayer player = survivalPlayerHolding(helper, ItemStack.EMPTY);
		player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 1, 0))));
		BlockPos drop = helper.absolutePos(new BlockPos(5, 2, 5));
		ItemEntity coal = new ItemEntity(helper.getLevel(), drop.getX() + 0.5, drop.getY() + 0.5, drop.getZ() + 0.5, new ItemStack(Items.COAL));
		coal.setNoGravity(true);
		coal.setPickUpDelay(32767);
		coal.setDeltaMovement(Vec3.ZERO);
		helper.getLevel().addFreshEntity(coal);
		withPack(helper, writePack("pd/randomloot/trait/pull.json", """
				{ "name": "Pull", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "pull_items", "on": "block_break", "instant": true, "radius": 1, "items": "minecraft:coal", "cost": 7 }] }""",
				"pd/randomloot/trait/click.json", """
				{ "name": "Click", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "pull_items", "on": "use", "instant": true, "radius": 1, "cost": 7 }, { "type": "give", "what": "health", "on": "use", "amount": 1, "cost": 50 }] }""",
				"pd/randomloot/trait/near.json", """
				{ "name": "Near", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "pull_items", "on": "use", "radius": 3, "items": "minecraft:coal", "cost": 7 }] }""",
				"pd/randomloot/trait/still.json", """
				{ "name": "Still", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "pull_items", "on": "use", "radius": 3, "speed": 0, "cost": 7 }] }"""), () -> {
			ItemStack unlucky = newTool(ToolType.PICKAXE, "pd:pull");
			TraitDispatch.blockBroken(unlucky, Blocks.STONE.defaultBlockState(), helper.absolutePos(new BlockPos(1, 5, 1)), player);
			ItemStack lucky = newTool(ToolType.PICKAXE, "pd:pull");
			TraitDispatch.blockBroken(lucky, Blocks.STONE.defaultBlockState(), drop, player);
			int before = unlucky.getDamageValue();
			// Not left to the server, because by its next tick the fuzz arena may have cleared the coal away.
			Later.onServerTick();
			helper.assertTrue(lucky.getDamageValue() == before, "blocks that other effects break may still drop something");
			Later.onServerTick();
			helper.assertTrue(lucky.getDamageValue() == before + 7, "should pay for the coal, paid " + (lucky.getDamageValue() - before));
			helper.assertTrue(coal.distanceTo(player) < 2, "the coal should be at the player");
			helper.assertTrue(unlucky.getDamageValue() == before, "should not pay for nothing");

			// With a click it is known at once, so that nothing else answers the same one.
			coal.setPos(player.position().add(0.5, 0, 0));
			ItemStack clicked = newTool(ToolType.PICKAXE, "pd:click");
			player.setItemInHand(InteractionHand.MAIN_HAND, clicked);
			player.setHealth(10);
			rightClick(helper, player, null);
			helper.assertTrue(clicked.getDamageValue() == 7 && player.getHealth() == 10,
					"only the first effect should answer it, cost " + clicked.getDamageValue() + ", health " + player.getHealth());
			ItemStack near = newTool(ToolType.PICKAXE, "pd:near");
			player.setItemInHand(InteractionHand.MAIN_HAND, near);
			coal.setPos(player.position().add(0.2, player.getBbHeight() / 2, 0));
			rightClick(helper, player, null);
			helper.assertTrue(near.getDamageValue() == 0, "what is close enough to pick up is not pulled, so costs nothing");
			coal.setPos(player.position().add(2, 0, 0));
			rightClick(helper, player, null);
			helper.assertTrue(near.getDamageValue() == 7 && coal.getDeltaMovement().x < 0, "further away it is, cost " + near.getDamageValue());
			ItemStack still = newTool(ToolType.PICKAXE, "pd:still");
			player.setItemInHand(InteractionHand.MAIN_HAND, still);
			rightClick(helper, player, null);
			helper.assertTrue(still.getDamageValue() == 0, "without any speed nothing is pulled");
			player.setItemInHand(InteractionHand.MAIN_HAND, clicked);
			coal.discard();
			rightClick(helper, player, null);
			helper.assertTrue(clicked.getDamageValue() == 57 && player.getHealth() == 11,
					"with nothing to pull the second should, cost " + clicked.getDamageValue() + ", health " + player.getHealth());
		});
		helper.succeed();
	}

	/** Pummeling, Clunky and Flame Thrower move things as they did when each had an effect of its own. */
	public static void directionsMoveThings(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos floor = resetFuzzArena(helper);
		ServerPlayer player = survivalPlayerHolding(helper, ItemStack.EMPTY);
		player.snapTo(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 0, 0);
		Vec3 there = Vec3.atBottomCenterOf(floor.offset(2, 1, 0));
		LivingEntity cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
		for (boolean solid : new boolean[] { true, false }) {
			level.setBlock(floor.offset(2, -1, 0), (solid ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 2);
			cow.setPos(there);
			ItemStack sword = newTool(ToolType.SWORD, "pummeling");
			TraitDispatch.hit(sword, cow, player);
			double sunk = there.y - cow.getY();
			helper.assertTrue(Math.abs(sunk - (solid ? 0.9 : 1.5)) < 0.01, "should sink in, sank " + sunk);
			helper.assertTrue(sword.getDamageValue() == 1, "sinking them should only cost the hit, cost " + sword.getDamageValue());
		}
		withPack(helper, writePack("dm/randomloot/trait/deep.json", """
				{ "name": "Deep", "description": "x", "fits": ["#any"], "effects": [{ "type": "teleport", "on": "hit",
				  "target": "target", "direction": "down", "distance": 64, "into_blocks": true, "cost": 0 }] }"""), () -> {
			cow.setPos(there.x, level.getMinY() + 5, there.z);
			TraitDispatch.hit(newTool(ToolType.SWORD, "dm:deep"), cow, player);
			helper.assertTrue(cow.getY() > level.getMinY(), "should stay in the world, is at " + cow.getY());
		});
		cow.setPos(there);
		cow.setDeltaMovement(Vec3.ZERO);
		TraitDispatch.hit(newTool(ToolType.SWORD, "clunky"), cow, player);
		helper.assertTrue(cow.getDeltaMovement().distanceTo(new Vec3(0.4, 0.3, 0)) < 0.01, "should fly back, got " + cow.getDeltaMovement());

		ItemStack thrower = newTool(ToolType.SWORD, "flame_thrower");
		helper.assertTrue(TraitDispatch.use(thrower, player), "should throw");
		LargeFireball ball = level.getEntitiesOfClass(LargeFireball.class, new AABB(floor).inflate(5)).getFirst();
		Vec3 ahead = new Vec3(player.getX(), player.getY(0.5) + 0.5, player.getZ() + 2.5);
		helper.assertTrue(ball.position().distanceTo(ahead) < 0.01 && ball.getOwner() == player
				&& ball.getDeltaMovement().distanceTo(new Vec3(0, 0, 0.1)) < 0.01, "should fly ahead, " + ball.position() + ball.getDeltaMovement());
		helper.assertTrue(thrower.getDamageValue() == 20, "should cost 20, cost " + thrower.getDamageValue());
		clearFuzzArena(helper);
		helper.succeed();
	}

	/** Frozen turns a disc of still water below its holder to ice, and a change can follow a vein. */
	public static void changedBlocksTakeAShape(GameTestHelper helper) {
		withPack(helper, writePack("sh/randomloot/trait/midas.json", """
				{ "name": "Midas", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "change_blocks", "on": "jump", "shape": "vein", "into": "minecraft:gold_block" }] }""",
				"sh/randomloot/trait/paver.json", """
				{ "name": "Paver", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "change_blocks", "on": "block_break", "into": "minecraft:glass", "cooldown": 60 }] }""",
				"sh/randomloot/trait/sower.json", """
				{ "name": "Sower", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "bone_meal", "on": "block_break", "center": "block", "radius": 0,
				                "blocks": "minecraft:wheat", "cost": 7 }] }""",
				"sh/randomloot/trait/trapdoor.json", """
				{ "name": "Trapdoor", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "break_blocks", "on": "block_break", "center": "below", "shape": "box", "radius": 0 }] }"""), () -> {
			ServerLevel level = helper.getLevel();
			BlockPos floor = resetFuzzArena(helper);
			ItemStack frozen = newTool(ToolType.SWORD, "frozen");
			ServerPlayer player = survivalPlayerHolding(helper, frozen);
			player.setPos(Vec3.atBottomCenterOf(floor.above()));
			ItemStack paver = newTool(ToolType.PICKAXE, "sh:paver");
			for (int up = 3; up < 5; up++) {
				TraitDispatch.blockBroken(paver, Blocks.STONE.defaultBlockState(), floor.above(up), player);
			}
			Later.onServerTick();
			helper.assertTrue(level.getBlockState(floor.above(3)).is(Blocks.GLASS) && level.getBlockState(floor.above(4)).isAir(),
					"two breaks in one tick should share a cooldown");
			level.setBlock(floor.above(3), Blocks.AIR.defaultBlockState(), 2);
			var flowing = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 3);
			level.setBlock(floor.east(), Blocks.WATER.defaultBlockState(), 2);
			level.setBlock(floor.west(), flowing, 2);
			boolean due = level.getGameTime() % 2 == 0;
			TraitDispatch.tick(frozen, player);
			helper.assertTrue(level.getBlockState(floor.east()).is(due ? Blocks.FROSTED_ICE : Blocks.WATER), "should freeze every other tick");
			helper.assertTrue(level.getBlockState(floor.west()) == flowing, "should leave flowing water");

			// A crop that is gone already, as on Fabric, or that goes right after, as on NeoForge.
			ItemStack sower = newTool(ToolType.PICKAXE, "sh:sower");
			int unused = sower.getDamageValue();
			for (var there : List.of(Blocks.AIR, Blocks.WHEAT)) {
				level.setBlock(floor.above(3), there.defaultBlockState(), 2);
				TraitDispatch.blockBroken(sower, Blocks.WHEAT.defaultBlockState(), floor.above(3), player);
				level.setBlock(floor.above(3), Blocks.AIR.defaultBlockState(), 2);
				Later.onServerTick();
			}
			helper.assertTrue(sower.getDamageValue() == unused + 2, "should only pay for the two breaks, paid " + (sower.getDamageValue() - unused));
			// A floor that is not what was broken.
			ItemStack trapdoor = newTool(ToolType.PICKAXE, "sh:trapdoor");
			player.setItemInHand(InteractionHand.MAIN_HAND, trapdoor);
			TraitDispatch.blockBroken(trapdoor, Blocks.STONE.defaultBlockState(), floor.above(3), player);
			helper.assertTrue(level.getBlockState(floor).isAir(), "should break the block below when another one breaks");

			player.setItemInHand(InteractionHand.MAIN_HAND, newTool(ToolType.PICKAXE, "sh:midas"));
			for (BlockPos pos : List.of(floor, floor.south(), floor.south().south())) {
				level.setBlock(pos, Blocks.COAL_ORE.defaultBlockState(), 2);
			}
			player.jumpFromGround();
			helper.assertTrue(level.getBlockState(floor.south().south()).is(Blocks.GOLD_BLOCK)
					&& !level.getBlockState(floor.north()).is(Blocks.GOLD_BLOCK), "should change the vein, and only that");
			helper.succeed();
		});
	}

	/** Changing how fast gear wears, and the potion effects somebody has. */
	public static void durabilityAndPotionEffectsChange(GameTestHelper helper) {
		String each = """
				{ "name": "X", "description": "x", "fits": ["#any"], "effects": [%s] }""";
		withPack(helper, writePack(
				"cd/randomloot/trait/rusty.json", each.formatted("""
						{ "type": "change_durability", "multiply": 3, "when": "crouching" }"""),
				"cd/randomloot/trait/half.json", each.formatted("""
						{ "type": "change_durability", "reduce": 0.5 }"""),
				// In place of two traits that have an advancement for being used.
				"randomloot/randomloot/trait/executioner.json", each.formatted("""
						{ "type": "change_durability", "multiply": 2 }"""),
				"randomloot/randomloot/trait/haileys_wrath.json", each.formatted("""
						{ "type": "change_damage", "on": "hurt", "multiply": 0.5 }"""),
				"cd/randomloot/trait/tough.json", each.formatted("""
						{ "type": "change_durability", "max": 2 }"""),
				"cd/randomloot/trait/brew.json", each.formatted("""
						{ "type": "change_effects", "on": "use", "kind": "beneficial", "multiply": 2, "add_levels": 1, "max": 20 }"""),
				"cd/randomloot/trait/huge.json", each.formatted("""
						{ "type": "change_effects", "on": "use", "effect": "minecraft:speed", "add_levels": 2147483647 },
						{ "type": "count", "on": "use", "counter": "uses", "add": 2147483647, "max": 9 }"""),
				"cd/randomloot/trait/cure.json", each.formatted("""
						{ "type": "change_effects", "on": "use", "kind": "harmful", "add_seconds": -4, "add_levels": -1 }"""),
				"cd/randomloot/trait/burn.json", each.formatted("""
						{ "type": "change_effects", "on": "hold", "effect": "minecraft:speed", "multiply": 0.5 }""")), () -> {
			ServerPlayer player = survivalPlayerHolding(helper, ItemStack.EMPTY);
			ItemStack rusty = oldGear(player, ToolType.PICKAXE, "cd:rusty", tag -> { });
			TraitDispatch.spendDurability(rusty, 5, player, EquipmentSlot.MAINHAND);
			helper.assertTrue(rusty.getDamageValue() == 5, "standing, it should wear as usual");
			player.setPose(Pose.CROUCHING);
			TraitDispatch.spendDurability(rusty, 5, player, EquipmentSlot.MAINHAND);
			player.setPose(Pose.STANDING);
			helper.assertTrue(rusty.getDamageValue() == 20, "crouching, three times as fast: " + rusty.getDamageValue());
			helper.assertFalse(advancementDone(helper, player, "executioner_kill") || advancementDone(helper, player, "beekeeper"), "neither is used yet");
			TraitDispatch.spendDurability(oldGear(player, ToolType.PICKAXE, "executioner", tag -> { }), 5, player, EquipmentSlot.MAINHAND);
			assertAdvancementDone(helper, player, "executioner_kill");
			TraitDispatch.wearerHurt(oldGear(player, ToolType.PICKAXE, "haileys_wrath", tag -> { }), player, player.damageSources().generic(), 4);
			assertAdvancementDone(helper, player, "beekeeper");
			ItemStack tough = oldGear(player, ToolType.PICKAXE, "cd:tough", tag -> { });
			TraitDispatch.spendDurability(tough, 50, player, EquipmentSlot.MAINHAND);
			helper.assertTrue(tough.getDamageValue() == 2, "at most 2 at once: " + tough.getDamageValue());
			ItemStack half = oldGear(player, ToolType.PICKAXE, "cd:half", tag -> { });
			for (int i = 0; i < 200; i++) {
				TraitDispatch.spendDurability(half, 1, player, EquipmentSlot.MAINHAND);
			}
			// Outside this is less likely than one in a billion.
			helper.assertTrue(half.getDamageValue() > 50 && half.getDamageValue() < 150, "about half of 200: " + half.getDamageValue());

			player.addEffect(new MobEffectInstance(MobEffects.SPEED, 100, 0));
			player.addEffect(new MobEffectInstance(MobEffects.HASTE, 300, 0));
			player.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 1));
			player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 1000, 0));
			player.addEffect(new MobEffectInstance(MobEffects.HUNGER, 60, 3));
			player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, MobEffectInstance.INFINITE_DURATION, 0));
			TraitDispatch.use(oldGear(player, ToolType.PICKAXE, "cd:brew", tag -> { }), player);
			assertEffect(helper, player, MobEffects.SPEED, 200, 1);
			assertEffect(helper, player, MobEffects.HASTE, 400, 1);
			assertEffect(helper, player, MobEffects.STRENGTH, MobEffectInstance.INFINITE_DURATION, 1);
			assertEffect(helper, player, MobEffects.POISON, 100, 1);
			TraitDispatch.use(oldGear(player, ToolType.PICKAXE, "cd:cure", tag -> { }), player);
			assertEffect(helper, player, MobEffects.SPEED, 200, 1);
			assertEffect(helper, player, MobEffects.POISON, 20, 0);
			helper.assertTrue(!player.hasEffect(MobEffects.WEAKNESS) && !player.hasEffect(MobEffects.HUNGER),
					"below its first level, or out of time, an effect should end");
			ItemStack burn = oldGear(player, ToolType.PICKAXE, "cd:burn", tag -> { });
			for (int tick = 0; tick < 50; tick++) {
				TraitDispatch.tick(burn, player);
			}
			// The game's own countdown takes one more each tick.
			assertEffect(helper, player, MobEffects.SPEED, 150, 1);
			TraitDispatch.tick(oldGear(player, ToolType.SWORD, "overgrown", tag -> { }), player);
			helper.assertTrue(!player.hasEffect(MobEffects.POISON), "Overgrown should cure poison");
			ItemStack huge = oldGear(player, ToolType.PICKAXE, "cd:huge", tag -> { });
			TraitDispatch.use(huge, player);
			TraitDispatch.use(huge, player);
			assertEffect(helper, player, MobEffects.SPEED, 150, 255);
			helper.assertTrue(counter(huge, "cd:huge", "uses") == 9, "a huge number should stop at the most, not start over");
		});
		helper.succeed();
	}

	private static void assertEffect(GameTestHelper helper, LivingEntity entity, Holder<MobEffect> effect, int ticks, int amplifier) {
		MobEffectInstance active = entity.getEffect(effect);
		helper.assertTrue(active != null && active.getDuration() == ticks && active.getAmplifier() == amplifier,
				"should have " + effect.getRegisteredName() + " " + amplifier + " for " + ticks + " ticks, has " + active);
	}

	/** A function that is not there, experience nobody has or healing the dead is nothing done, so nothing is paid for it. */
	public static void doingNothingCostsNothing(GameTestHelper helper) {
		withPack(helper, writePack("fn/randomloot/trait/gone.json", """
				{ "name": "Gone", "description": "x", "fits": ["#any"],
				  "effects": [{ "type": "run_function", "on": "hit", "function": "fn:missing", "cost": 7 },
				              { "type": "give", "what": "experience", "on": "hit", "target": "holder", "amount": -1, "cost": 7 },
				              { "type": "give", "what": "health", "on": "kill", "amount": 4, "cost": 7 }] }"""), () -> {
			ItemStack sword = newTool(ToolType.SWORD, "fn:gone");
			ServerPlayer player = survivalPlayerHolding(helper, sword);
			LivingEntity cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
			TraitDispatch.hit(sword, cow, player);
			cow.setHealth(0);
			TraitDispatch.kill(sword, cow, player);
			helper.assertTrue(sword.getDamageValue() == 1,
					"only the hit's own point should be spent, not " + sword.getDamageValue());
			helper.succeed();
		});
	}
}
