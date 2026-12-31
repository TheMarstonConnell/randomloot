package dev.marston.randomloot.gametest;

import static dev.marston.randomloot.gametest.GameTestHelpers.assertStat;
import static dev.marston.randomloot.gametest.GameTestHelpers.freshHit;
import static dev.marston.randomloot.gametest.GameTestHelpers.maxed;
import static dev.marston.randomloot.gametest.GameTestHelpers.mockVulnerablePlayer;
import static dev.marston.randomloot.gametest.GameTestHelpers.newArmor;
import static dev.marston.randomloot.gametest.GameTestHelpers.newTool;
import static dev.marston.randomloot.gametest.GameTestHelpers.oldGear;
import static dev.marston.randomloot.gametest.GameTestHelpers.rightClick;
import static dev.marston.randomloot.gametest.GameTestHelpers.survivalPlayerHolding;
import static dev.marston.randomloot.gametest.GameTestHelpers.useOnBlock;

import dev.marston.randomloot.Config;
import dev.marston.randomloot.items.ModItems;
import dev.marston.randomloot.loot.GearStats;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.modifiers.ArmorDispatcher;
import dev.marston.randomloot.loot.modifiers.ModifierConstants;
import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import dev.marston.randomloot.platform.GameHooks;
import dev.marston.randomloot.stats.ModStat;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** The numbers on the Statistics screen. */
public final class StatGameTests {

	private StatGameTests() {
	}

	/**
	 * Opening cases counts them, the gear that came out and the goodness of the next one.
	 * A player from before the mod had stats gets both progress stats from the case's
	 * vanilla use count when they join, and joining again changes nothing.
	 */
	public static void statsFollowCases(GameTestHelper helper) {
		ServerPlayer player = survivalPlayerHolding(helper, ItemStack.EMPTY);
		int traits = 0;
		for (int i = 0; i < 3; i++) {
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CASE.get()));
			player.gameMode.useItem(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
			traits += LootUtils.rawTraitNames(player.getMainHandItem()).size();
		}

		double rate = Config.GOODNESS.get();
		assertStat(helper, player, ModStat.CASES_OPENED, 3);
		assertStat(helper, player, ModStat.NEXT_GOODNESS, Math.round(GearStats.goodnessForCases(3, rate) * 100));
		assertStat(helper, player, ModStat.BEST_GOODNESS, Math.round(GearStats.goodnessForCases(2, rate) * 100));
		assertStat(helper, player, ModStat.TRAITS_FOUND, traits);
		int found = Stream.of(ToolType.values()).filter(t -> t != ToolType.NULL)
				.mapToInt(t -> ModStat.found(t).get(player)).sum();
		helper.assertTrue(found == 3, "three cases should count three pieces of gear, got " + found);

		ServerPlayer veteran = helper.makeMockServerPlayerInLevel();
		veteran.awardStat(Stats.ITEM_USED.get(ModItems.CASE.get()), 24);
		for (int i = 0; i < 2; i++) {
			GameHooks.playerJoin(veteran);
			assertStat(helper, veteran, ModStat.CASES_OPENED, 24);
			assertStat(helper, veteran, ModStat.NEXT_GOODNESS, Math.round(GearStats.goodnessForCases(24, rate) * 100));
		}
		helper.assertTrue(ModStat.NEXT_GOODNESS.stat().format(316).equals("3.16"),
				"goodness should show as a decimal, got " + ModStat.NEXT_GOODNESS.stat().format(316));

		helper.succeed();
	}

	/** Mining, fighting and leveling with gear counts, and the same things without gear do not. */
	public static void statsFollowGearUse(GameTestHelper helper) {
		ItemStack shovel = maxed(newTool(ToolType.SHOVEL), "unbreaking");
		ServerPlayer player = survivalPlayerHolding(helper, shovel);
		BlockPos dirt = new BlockPos(1, 1, 1);
		helper.setBlock(dirt, Blocks.DIRT);
		player.gameMode.destroyBlock(helper.absolutePos(dirt));
		assertStat(helper, player, ModStat.BLOCKS_MINED, 1);
		assertStat(helper, player, ModStat.GEAR_XP, 1);
		assertStat(helper, player, ModStat.DURABILITY_SAVED, 1);

		// A block that breaks at a touch is mined too, though it earns no XP.
		helper.setBlock(dirt, Blocks.SLIME_BLOCK);
		player.gameMode.destroyBlock(helper.absolutePos(dirt));
		assertStat(helper, player, ModStat.BLOCKS_MINED, 2);
		assertStat(helper, player, ModStat.GEAR_XP, 1);

		// The swing is worth 0.2, but the zombie only has 0.1 health to lose.
		player.setItemInHand(InteractionHand.MAIN_HAND, newTool(ToolType.SWORD, "haileys_wrath"));
		LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		zombie.setHealth(0.1f);
		player.attack(zombie);
		assertStat(helper, player, ModStat.HITS_LANDED, 1);
		assertStat(helper, player, ModStat.KILLS, 1);
		assertStat(helper, player, ModStat.DAMAGE_DEALT, 1);
		assertStat(helper, player, ModStat.BEES_RELEASED, 1);

		// 1500 XP is levels 1 and 2 exactly.
		LootUtils.addXp(player.getMainHandItem(), player, GearStats.maxXp(0) + GearStats.maxXp(1));
		assertStat(helper, player, ModStat.GEAR_LEVELS, 2);
		assertStat(helper, player, ModStat.HIGHEST_LEVEL, 2);
		LootUtils.addXp(shovel, player, GearStats.maxXp(0));
		assertStat(helper, player, ModStat.GEAR_LEVELS, 3);
		assertStat(helper, player, ModStat.HIGHEST_LEVEL, 2);

		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		helper.setBlock(dirt, Blocks.DIRT);
		player.gameMode.destroyBlock(helper.absolutePos(dirt));
		LivingEntity second = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		second.setHealth(0.1f);
		player.attack(second);
		assertStat(helper, player, ModStat.BLOCKS_MINED, 2);
		assertStat(helper, player, ModStat.KILLS, 1);
		assertStat(helper, player, ModStat.DAMAGE_DEALT, 1);

		helper.succeed();
	}

	/** Armor counts the damage its wearer took and what its traits took off, and a /kill cannot fill either. */
	public static void statsFollowArmor(GameTestHelper helper) {
		ServerPlayer player = mockVulnerablePlayer(helper);
		DamageSource fall = helper.getLevel().damageSources().fall();
		freshHit(helper, player, fall, 6.0f);
		assertStat(helper, player, ModStat.DAMAGE_TAKEN, 0);

		player.setItemSlot(EquipmentSlot.FEET, newArmor(ToolType.BOOTS, "featherweight"));
		freshHit(helper, player, fall, 8.0f);
		assertStat(helper, player, ModStat.DAMAGE_TAKEN, 60);
		assertStat(helper, player, ModStat.DAMAGE_PREVENTED, 20);

		ArmorDispatcher.onLivingDamagePre(player, fall, Float.MAX_VALUE);
		assertStat(helper, player, ModStat.DAMAGE_PREVENTED, 20);

		// A killing hit counts, for the health that was left, though the armor drops with it.
		ServerPlayer dying = mockVulnerablePlayer(helper);
		dying.setItemSlot(EquipmentSlot.FEET, newArmor(ToolType.BOOTS));
		dying.setHealth(2.0f);
		helper.hurt(dying, fall, 15.0f);
		helper.assertTrue(dying.isDeadOrDying(), "15 damage should kill a player with 2 health");
		assertStat(helper, dying, ModStat.DAMAGE_TAKEN, 20);

		helper.succeed();
	}

	/** Executioner is credited for a target it finished, not for one the swing had already killed. */
	public static void statsCountRealExecutions(GameTestHelper helper) {
		ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.SWORD, "executioner"));
		LivingEntity killedBySwing = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		killedBySwing.setHealth(0.1f);
		player.attack(killedBySwing);
		assertStat(helper, player, ModStat.KILLS, 1);
		assertStat(helper, player, ModStat.EXECUTIONS, 0);

		LivingEntity executed = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		executed.setHealth(1.0f);
		player.attack(executed);
		assertStat(helper, player, ModStat.KILLS, 2);
		assertStat(helper, player, ModStat.EXECUTIONS, 1);

		helper.succeed();
	}

	/** What the numbers on the screen count of the traits, whichever effect does it. */
	public static void statsFollowTraits(GameTestHelper helper) {
		ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.SWORD, "flame_thrower"));
		rightClick(helper, player, null);
		assertStat(helper, player, ModStat.FIREBALLS_THROWN, 1);

		ItemStack living = maxed(newTool(ToolType.PICKAXE), "living");
		living.setDamageValue(50);
		player.setItemInHand(InteractionHand.MAIN_HAND, living);
		for (int i = 0; i < 20_000 && living.getDamageValue() == 50; i++) {
			TraitDispatch.tick(living, player);
		}
		assertStat(helper, player, ModStat.DURABILITY_MENDED, 1);

		ItemStack charged = oldGear(player, ToolType.SWORD, "charged",
				saved -> saved.putLong(ModifierConstants.CHARGED, helper.getLevel().getGameTime() - 1000));
		LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		TraitDispatch.hit(charged, zombie, player);
		assertStat(helper, player, ModStat.LIGHTNING_STRIKES, 1);

		ItemStack torches = newTool(ToolType.PICKAXE, "torch_place");
		player.setItemInHand(InteractionHand.MAIN_HAND, torches);
		player.setShiftKeyDown(true);
		player.setPose(Pose.CROUCHING);
		helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
		helper.setBlock(new BlockPos(1, 2, 1), Blocks.AIR);
		useOnBlock(helper, player, new BlockPos(1, 1, 1));
		assertStat(helper, player, ModStat.BLOCKS_PLACED, 1);
		helper.succeed();
	}
}
