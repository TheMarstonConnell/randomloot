package dev.marston.randomloot.gametest;

import static dev.marston.randomloot.gametest.GameTestHelpers.assertAdvancementDone;
import static dev.marston.randomloot.gametest.GameTestHelpers.buildCreativeTab;
import static dev.marston.randomloot.gametest.GameTestHelpers.lootTable;

import dev.marston.randomloot.Config;
import dev.marston.randomloot.items.ModItems;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Cases, and where they are found. */
public final class LootGameTests {

	private LootGameTests() {
	}

	/**
	 * A case opened by a machine (the dispenser path) records the dispense position's
	 * biome, has no owner, and still rolls positive goodness off the machine curve.
	 */
	public static void genToolDispenser(GameTestHelper helper) {
		ItemStack gear = LootUtils.dispenseCase(helper.getLevel(), helper.absolutePos(BlockPos.ZERO));

		helper.assertTrue(LootUtils.getToolType(gear) != ToolType.NULL, "dispensed item should have a real type");
		helper.assertTrue(LootUtils.getStats(gear) > 0f, "dispensed item should have positive goodness");

		String biomeKey = LootUtils.getBiomeKey(gear);
		helper.assertTrue(!biomeKey.isEmpty() && !biomeKey.equals("unknown"),
				"dispensed item should record the dispenser's biome, got: " + biomeKey);
		helper.assertTrue(LootUtils.getOwnerUUID(gear).isEmpty()
				&& LootUtils.getItemLore(gear).startsWith("Discovered by a machine in "),
				"dispensed item should have no owner, got lore: " + LootUtils.getItemLore(gear));

		helper.succeed();
	}

	/**
	 * A redstone-fired dispenser consumes a Loot Case and ejects generated gear instead
	 * of the case itself. The regression was the case's dispenser behavior never being
	 * hooked up, which left the vanilla item-eject behavior in place.
	 */
	public static void dispenserOpensCase(GameTestHelper helper) {
		BlockPos dispenserPos = new BlockPos(1, 1, 1);
		helper.setBlock(dispenserPos,
				Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.UP));

		DispenserBlockEntity dispenser = (DispenserBlockEntity) helper.getLevel()
				.getBlockEntity(helper.absolutePos(dispenserPos));
		dispenser.setItem(0, new ItemStack(ModItems.CASE.get()));

		helper.setBlock(new BlockPos(0, 1, 1), Blocks.REDSTONE_BLOCK);

		helper.succeedWhen(() -> {
			Vec3 center = Vec3.atCenterOf(helper.absolutePos(dispenserPos));
			List<ItemEntity> items = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
					new AABB(center, center).inflate(8.0));
			helper.assertFalse(items.stream().anyMatch(e -> e.getItem().is(ModItems.CASE.get())),
					"dispenser should consume the case, not eject it");
			helper.assertTrue(
					items.stream().anyMatch(
							e -> e.getItem().is(ModItems.TOOL.get()) || e.getItem().is(ModItems.ARMOR.get())),
					"dispenser should eject generated loot gear");
		});
	}

	/**
	 * Opening a Loot Case puts the generated gear in the hand that held the case,
	 * even when every other inventory slot is full. The regression was the tool
	 * being added to the first free inventory slot instead of the freed hand slot.
	 */
	public static void caseOpensIntoHand(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);

		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			inv.setItem(i, new ItemStack(Items.STONE, 64));
		}
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CASE.get()));

		player.gameMode.useItem(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);

		ItemStack held = player.getMainHandItem();
		helper.assertTrue(held.is(ModItems.TOOL.get()) || held.is(ModItems.ARMOR.get()),
				"opening a case should put the generated gear in the hand that held it, got: " + held);
		helper.assertTrue(player.getStats().getValue(Stats.ITEM_USED.get(ModItems.CASE.get())) == 1,
				"opening one case through the server interaction path should award exactly one use stat");
		assertAdvancementDone(helper, player, "open_case");

		helper.succeed();
	}

	/**
	 * Chest-type loot tables actually produce cases/templates at the configured
	 * chance: NeoForge via the case_item global loot modifier, Fabric via the
	 * LootTableEvents.MODIFY_DROPS. 200 rolls at the default 25% miss with
	 * probability ~1e-25.
	 */
	public static void lootInjectionAddsCases(GameTestHelper helper) {
		LootTable table = lootTable(helper, "chests/simple_dungeon");

		var params = new LootParams.Builder(helper.getLevel())
				.create(LootContextParamSets.EMPTY);

		boolean found = false;
		for (int i = 0; i < 200 && !found; i++) {
			found = table.getRandomItems(params).stream()
					.anyMatch(s -> s.is(ModItems.CASE.get()) || s.is(ModItems.MOD_ADD.get()));
		}
		helper.assertTrue(found, "chest loot should contain injected cases/templates");

		helper.succeed();
	}

	/**
	 * Breaking a chest drops only the chest. Its block-drop table is named
	 * "blocks/chest", which contains the default "chest" injection match, so the
	 * injection used to fire on every chest broken - empty or player-placed alike -
	 * handing out a case and a template for a block the player had just placed.
	 * 200 rolls: a regression survives with probability ~1e-38.
	 */
	public static void lootInjectionSkipsBlockDrops(GameTestHelper helper) {
		LootTable table = lootTable(helper, "blocks/chest");

		var params = new LootParams.Builder(helper.getLevel())
				.withParameter(LootContextParams.ORIGIN, helper.absoluteVec(Vec3.ZERO))
				.withParameter(LootContextParams.BLOCK_STATE, Blocks.CHEST.defaultBlockState())
				.withParameter(LootContextParams.TOOL, ItemStack.EMPTY)
				.create(LootContextParamSets.BLOCK);

		for (int i = 0; i < 200; i++) {
			for (ItemStack drop : table.getRandomItems(params)) {
				helper.assertFalse(drop.is(ModItems.CASE.get()) || drop.is(ModItems.MOD_ADD.get()),
						"breaking a chest should not drop " + drop.getItem());
			}
		}

		helper.succeed();
	}

	/**
	 * The mod's items are listed in the Tools & Utilities creative tab, in their display
	 * order, after everything vanilla puts there, and in no other tab. Tabs are only ever
	 * built on a client in play; building them here goes through the same loader hook.
	 */
	public static void creativeTabListsModItems(GameTestHelper helper) {
		List<Item> listed = buildCreativeTab(helper, ModItems.CREATIVE_TAB).getDisplayItems().stream()
				.map(ItemStack::getItem).toList();
		List<Item> expected = ModItems.creativeTabItems();

		helper.assertTrue(listed.size() > expected.size(), "vanilla's own tools should be in the tab too");
		helper.assertTrue(listed.subList(listed.size() - expected.size(), listed.size()).equals(expected),
				"the tab should end with " + expected + ", ends with "
						+ listed.subList(listed.size() - expected.size(), listed.size()));
		helper.assertTrue(listed.stream().filter(expected::contains).count() == expected.size(),
				"each of the mod's items should be listed once");

		// Built from its id for the reason ModItems.CREATIVE_TAB is: vanilla keeps these keys private.
		ResourceKey<CreativeModeTab> combat = ResourceKey.create(Registries.CREATIVE_MODE_TAB,
				Identifier.withDefaultNamespace("combat"));
		for (ItemStack stack : buildCreativeTab(helper, combat).getDisplayItems()) {
			helper.assertFalse(expected.contains(stack.getItem()),
					"the combat tab should not list " + stack.getItem());
		}

		helper.succeed();
	}

	/**
	 * One roll of a chest's loot is one injection roll: with both chances forced to 1 it
	 * adds exactly one case and one template, and with both at 0 it adds neither. That
	 * holds for a table that rolls other chest-type tables too - the trial vault's reward
	 * table rolls reward_common/_rare/_unique, and on Fabric every one of those used to
	 * carry its own injected pool.
	 */
	public static void lootInjectionRollsOncePerChest(GameTestHelper helper) {
		for (String path : List.of("chests/simple_dungeon", "chests/trial_chambers/reward")) {
			LootTable table = lootTable(helper, path);

			try (Config.Substitution cases = Config.CASE_CHANCE.substitute(1.0);
					Config.Substitution templates = Config.MOD_CHANCE.substitute(1.0)) {
				assertInjectedPerRoll(helper, table, path, 1);
			}

			try (Config.Substitution cases = Config.CASE_CHANCE.substitute(0.0);
					Config.Substitution templates = Config.MOD_CHANCE.substitute(0.0)) {
				assertInjectedPerRoll(helper, table, path, 0);
			}
		}

		helper.succeed();
	}

	/** Rolls the table a few times and checks each roll holds exactly this many cases and this many templates. */
	private static void assertInjectedPerRoll(GameTestHelper helper, LootTable table, String path, int expected) {
		var params = new LootParams.Builder(helper.getLevel()).create(LootContextParamSets.EMPTY);

		for (int i = 0; i < 20; i++) {
			int cases = 0;
			int templates = 0;
			for (ItemStack drop : table.getRandomItems(params)) {
				if (drop.is(ModItems.CASE.get())) {
					cases += drop.getCount();
				} else if (drop.is(ModItems.MOD_ADD.get())) {
					templates += drop.getCount();
				}
			}
			helper.assertTrue(cases == expected && templates == expected,
					"one roll of " + path + " should inject " + expected + " case and " + expected
							+ " template, got " + cases + " and " + templates);
		}
	}
}
