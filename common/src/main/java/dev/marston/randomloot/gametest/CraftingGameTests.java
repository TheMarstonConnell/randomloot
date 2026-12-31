package dev.marston.randomloot.gametest;

import dev.marston.randomloot.stats.ModStat;
import static dev.marston.randomloot.gametest.GameTestHelpers.advancementDone;
import static dev.marston.randomloot.gametest.GameTestHelpers.anvilResult;
import static dev.marston.randomloot.gametest.GameTestHelpers.assertAdvancementDone;
import static dev.marston.randomloot.gametest.GameTestHelpers.assertStat;
import static dev.marston.randomloot.gametest.GameTestHelpers.graceOf;
import static dev.marston.randomloot.gametest.GameTestHelpers.hasTrait;
import static dev.marston.randomloot.gametest.GameTestHelpers.heldAttributes;
import static dev.marston.randomloot.gametest.GameTestHelpers.mockVulnerablePlayer;
import static dev.marston.randomloot.gametest.GameTestHelpers.newArmor;
import static dev.marston.randomloot.gametest.GameTestHelpers.newTool;
import static dev.marston.randomloot.gametest.GameTestHelpers.openSmithing;
import static dev.marston.randomloot.gametest.GameTestHelpers.tableOffers;
import static dev.marston.randomloot.gametest.GameTestHelpers.traitName;
import static dev.marston.randomloot.gametest.GameTestHelpers.traitRecipe;
import static dev.marston.randomloot.gametest.GameTestHelpers.worldGrace;

import dev.marston.randomloot.Config;
import dev.marston.randomloot.items.ModItems;
import dev.marston.randomloot.loot.GearTags;
import dev.marston.randomloot.loot.LootItem;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.TraitGrant;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import dev.marston.randomloot.recipes.TraitAdditionRecipe;
import dev.marston.randomloot.recipes.TraitRecipeExample;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;

/** Smithing, repairing, enchanting and the anvil. */
public final class CraftingGameTests {

	private CraftingGameTests() {
	}

	/**
	 * The enchanting-table candidate list is filtered per tool type. This exercises the
	 * loader wiring end to end: NeoForge's supportsEnchantment item extension vs
	 * Fabric's EnchantmentEvents.ALLOW_ENCHANTING hook into EnchantmentHelper.
	 */
	public static void enchantingTableFiltersByType(GameTestHelper helper) {
		var enchants = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		Holder<Enchantment> efficiency = enchants.getOrThrow(Enchantments.EFFICIENCY);
		Holder<Enchantment> sharpness = enchants.getOrThrow(Enchantments.SHARPNESS);

		ItemStack sword = newTool(ToolType.SWORD);
		ItemStack pickaxe = newTool(ToolType.PICKAXE);

		// Regression net: the table path needs the item in the enchant's primary_items
		// tag (sharpness: #minecraft:enchantable/melee_weapon since 26.x), on top of the
		// per-type filtering.
		helper.assertTrue(tableOffers(sword, sharpness, efficiency), "sword should roll sharpness at the table");
		helper.assertFalse(tableOffers(sword, efficiency, sharpness), "sword must not roll efficiency at the table");
		helper.assertTrue(tableOffers(pickaxe, efficiency, sharpness), "pickaxe should roll efficiency at the table");
		helper.assertFalse(tableOffers(pickaxe, sharpness, efficiency), "pickaxe must not roll sharpness at the table");

		helper.succeed();
	}

	/**
	 * The anvil must refuse to combine two Random Loot items (each is unique;
	 * combining destroys the right item's identity and is a cheap repair loop) -
	 * NeoForge via isCombineRepairable=false, Fabric via AnvilMenuMixin - while
	 * the material-repair path (diamond) keeps working.
	 */
	public static void anvilCannotCombineLootGear(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		// Damaged left + enchanted right: without the block, vanilla's combine path
		// definitely produces a repaired, enchant-merged result (two pristine tools
		// would yield nothing anyway, making the assert vacuous).
		var sharpness = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
				.getOrThrow(Enchantments.SHARPNESS);
		ItemStack left = newTool(ToolType.SWORD);
		left.set(DataComponents.DAMAGE, 50);
		ItemStack right = newTool(ToolType.SWORD);
		right.enchant(sharpness, 1);

		ItemStack combined = anvilResult(helper, player, left, right);
		helper.assertTrue(combined.isEmpty(), "combining two Random Tools in an anvil must yield nothing, got " + combined);

		// Control: the tag-driven material repair path must still work.
		ItemStack damaged = newTool(ToolType.SWORD);
		damaged.set(DataComponents.DAMAGE, 50);
		helper.assertFalse(anvilResult(helper, player, damaged, new ItemStack(Items.DIAMOND)).isEmpty(),
				"diamond material repair should still produce an anvil result");

		helper.succeed();
	}

	/**
	 * An enchanted book on the anvil is filtered per gear type, like the enchanting table.
	 * The single tool item and the single armor item sit in every vanilla enchantable tag,
	 * so without the ENCHANT_GATE hook on this path an efficiency book lands on a sword.
	 * NeoForge reaches the hook through supportsEnchantment, Fabric through its
	 * ALLOW_ENCHANTING event.
	 */
	public static void anvilBooksFilterByType(GameTestHelper helper) {
		// Not a creative player: the anvil lets those apply any book to anything.
		ServerPlayer player = mockVulnerablePlayer(helper);
		var enchants = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		Holder<Enchantment> efficiency = enchants.getOrThrow(Enchantments.EFFICIENCY);
		Holder<Enchantment> sharpness = enchants.getOrThrow(Enchantments.SHARPNESS);
		Holder<Enchantment> featherFalling = enchants.getOrThrow(Enchantments.FEATHER_FALLING);

		helper.assertTrue(anvilAppliesBook(helper, player, newTool(ToolType.PICKAXE), efficiency),
				"an efficiency book should go on a pickaxe");
		helper.assertFalse(anvilAppliesBook(helper, player, newTool(ToolType.SWORD), efficiency),
				"an efficiency book must not go on a sword");
		helper.assertTrue(anvilAppliesBook(helper, player, newTool(ToolType.SWORD), sharpness),
				"a sharpness book should go on a sword");
		helper.assertFalse(anvilAppliesBook(helper, player, newTool(ToolType.PICKAXE), sharpness),
				"a sharpness book must not go on a pickaxe");
		helper.assertTrue(anvilAppliesBook(helper, player, newArmor(ToolType.BOOTS), featherFalling),
				"a feather falling book should go on boots");
		helper.assertFalse(anvilAppliesBook(helper, player, newArmor(ToolType.HELMET), featherFalling),
				"a feather falling book must not go on a helmet");

		helper.succeed();
	}

	/** Whether an anvil offers the gear with the enchantment on it when given the gear and a book of it. */
	private static boolean anvilAppliesBook(GameTestHelper helper, ServerPlayer player, ItemStack gear,
			Holder<Enchantment> enchantment) {
		ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
		book.enchant(enchantment, 1);
		return anvilResult(helper, player, gear, book).getEnchantments().getLevel(enchantment) == 1;
	}

	/** The anvil's material-repair path accepts items from the armor_repair_materials tag. */
	public static void armorRepairable(GameTestHelper helper) {
		assertDiamondRepairsOnly(helper, ModItems.ARMOR.get(), "armor_repair_materials");
	}

	/**
	 * The cinnabar/sulfur trait recipes load with valid ingredient ids. A bad item id makes
	 * the whole recipe fail to parse at datapack load and drop out of the recipe set (which
	 * is exactly what left them as "n/a" in the wiki), so presence here proves both the JSON
	 * and the {@code minecraft:cinnabar}/{@code minecraft:sulfur} ids resolve.
	 */
	public static void newTraitRecipesLoad(GameTestHelper helper) {
		for (String[] pair : new String[][] { { "catalyst", "cinnabar" }, { "stench", "sulfur" } }) {
			Identifier ingredient = Identifier.withDefaultNamespace(pair[1]);
			helper.assertTrue(BuiltInRegistries.ITEM.containsKey(ingredient), "ingredient item should exist: " + ingredient);
			traitRecipe(helper, pair[0]);
		}

		helper.succeed();
	}

	/** The anvil's material-repair path accepts items from the tool_repair_materials tag. */
	public static void toolRepairable(GameTestHelper helper) {
		assertDiamondRepairsOnly(helper, ModItems.TOOL.get(), "tool_repair_materials");
	}

	/** Diamond repairs the item (through the given repair-materials tag) and a stick does not. */
	private static void assertDiamondRepairsOnly(GameTestHelper helper, Item item, String tag) {
		ItemStack gear = new ItemStack(item);
		helper.assertTrue(gear.isValidRepairItem(new ItemStack(Items.DIAMOND)),
				"diamond should repair " + item + " (" + tag + " tag)");
		helper.assertFalse(gear.isValidRepairItem(new ItemStack(Items.STICK)), "stick should not repair " + item);
		helper.succeed();
	}

	/**
	 * The smithing add-template only matches traits that work on the base gear's type
	 * (mirrors the case-roll and command gates); the subtraction template stays ungated.
	 */
	public static void smithingTraitGating(GameTestHelper helper) {
		// Counts of one: this test is about the type gate. smithingTakeConsumesCount covers the price.
		TraitAdditionRecipe thorny = new TraitAdditionRecipe(
				BuiltInRegistries.ITEM.wrapAsHolder(Items.CACTUS), 1, "thorny");
		TraitAdditionRecipe critical = new TraitAdditionRecipe(
				BuiltInRegistries.ITEM.wrapAsHolder(Items.GHAST_TEAR), 1, "critical");

		ItemStack sword = newTool(ToolType.SWORD);
		ItemStack chestplate = newArmor(ToolType.CHESTPLATE);

		ItemStack addTemplate = new ItemStack(ModItems.MOD_ADD.get());
		ItemStack subTemplate = new ItemStack(ModItems.MOD_SUB.get());
		ItemStack cactus = new ItemStack(Items.CACTUS);
		ItemStack ghastTear = new ItemStack(Items.GHAST_TEAR);
		Level level = helper.getLevel();

		helper.assertFalse(thorny.matches(new SmithingRecipeInput(addTemplate, sword, cactus), level),
				"armor-only trait must not smith onto a sword");
		helper.assertTrue(thorny.matches(new SmithingRecipeInput(addTemplate, chestplate, cactus), level),
				"thorny should smith onto a chestplate");
		helper.assertFalse(critical.matches(new SmithingRecipeInput(addTemplate, chestplate, ghastTear), level),
				"weapon-only trait must not smith onto a chestplate");
		helper.assertTrue(critical.matches(new SmithingRecipeInput(addTemplate, sword, ghastTear), level),
				"critical should smith onto a sword");
		// The subtraction template is ungated by type so a mismatched trait can always be
		// stripped - but only when the trait is actually on the gear. Matching without it
		// consumed the template and the addition and handed back an identical item.
		helper.assertFalse(thorny.matches(new SmithingRecipeInput(subTemplate, sword, cactus), level),
				"the subtraction template must not match gear that lacks the trait");
		ItemStack mismatched = newTool(ToolType.SWORD, "thorny");
		helper.assertTrue(thorny.matches(new SmithingRecipeInput(subTemplate, mismatched, cactus), level),
				"the subtraction template should still strip a mismatched trait");

		// A refused change changes nothing. The table only assembles what matched, but
		// handed gear the gate refuses, assemble has to give it back as it was: the
		// re-forging of forger names belongs to a change, and the recipe knows this
		// world's seed by now from the matches above.
		ItemStack refused = newTool(ToolType.SWORD);
		TraitGrant.force(refused, graceOf("Nobody"));
		ItemStack handedBack = thorny.assemble(new SmithingRecipeInput(addTemplate, refused, cactus));
		helper.assertTrue(
				GearTags.read(handedBack, Modifier.MODTAG).equals(GearTags.read(refused, Modifier.MODTAG)),
				"assembling gear the gate refuses should leave its traits as they were, got "
						+ GearTags.read(handedBack, Modifier.MODTAG) + " from " + GearTags.read(refused, Modifier.MODTAG));

		// The recipe acts for its two templates and no other. Handed anything else in
		// the template slot, assemble takes nothing off the gear.
		ItemStack kept = thorny.assemble(new SmithingRecipeInput(new ItemStack(Items.PAPER), mismatched, cactus));
		helper.assertTrue(hasTrait(kept, "thorny"),
				"a template that is neither of the two must not remove the trait, got "
						+ GearTags.read(kept, Modifier.MODTAG));

		helper.succeed();
	}

	/** A real SmithingMenu resolves the datapack recipe, crafts it, and runs the take-result hooks. */
	public static void smithingCraftSequence(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		var enchants = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		Holder<Enchantment> sharpness = enchants.getOrThrow(Enchantments.SHARPNESS);
		ItemStack sword = LootUtils.buildTool(player, helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1)),
				ToolType.SWORD, 0.0f);
		sword.enchant(sharpness, 3);
		sword.set(DataComponents.REPAIR_COST, 5);
		sword.set(DataComponents.DAMAGE, 7);
		TraitGrant.force(sword, graceOf("Nobody"));

		SmithingMenu menu = openSmithing(helper, player, new ItemStack(ModItems.MOD_ADD.get()), sword,
				new ItemStack(Items.GHAST_TEAR));

		ItemStack preview = menu.getSlot(SmithingMenu.RESULT_SLOT).getItem();
		helper.assertFalse(preview.isEmpty(), "the loaded critical recipe should produce a smithing result");
		helper.assertTrue(hasTrait(preview, "critical"), "the smithing preview should contain critical");

		menu.clicked(SmithingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
		ItemStack crafted = menu.getCarried();
		helper.assertFalse(crafted.isEmpty(), "taking the smithing result should put it on the cursor");
		helper.assertTrue(hasTrait(crafted, "critical"), "the taken result should contain critical");
		helper.assertTrue(crafted.getEnchantments().getLevel(sharpness) == 3,
				"smithing should preserve Sharpness III");
		helper.assertTrue(crafted.getOrDefault(DataComponents.REPAIR_COST, 0) == 5,
				"smithing should preserve the anvil repair cost");
		helper.assertTrue(crafted.getOrDefault(DataComponents.DAMAGE, 0) == 7,
				"smithing should preserve durability damage");
		helper.assertTrue(menu.getSlot(SmithingMenu.TEMPLATE_SLOT).getItem().isEmpty()
					&& menu.getSlot(SmithingMenu.BASE_SLOT).getItem().isEmpty()
					&& menu.getSlot(SmithingMenu.ADDITIONAL_SLOT).getItem().isEmpty(),
				"taking the result should consume all three smithing inputs");
		assertWorldForger(helper, crafted);
		assertAdvancementDone(helper, player, "add_trait");

		helper.succeed();
	}

	/**
	 * The gear's DirtPlace is named after this world's forger. Callers smith gear that
	 * starts with a made-up forger, as gear brought in from another world would, so it is
	 * the smithing table's stamp that is checked.
	 */
	private static void assertWorldForger(GameTestHelper helper, ItemStack gear) {
		String expected = worldGrace(helper.getLevel().getSeed());
		String forged = traitName(gear, "dirt_place");
		helper.assertTrue(expected.equals(forged),
				"smithed gear should credit this world's forger, got " + forged + " expected " + expected);
	}

	/**
	 * The {@code count} in a trait recipe's JSON survives parsing. It was read and thrown
	 * away, so every recipe cost one item whatever the file said. Also the net for a count
	 * nobody could pay: the codec cannot check it against the item's max stack size
	 * (components are not bound at datapack load), and a count above it would leave the
	 * trait unobtainable with nothing in the log.
	 */
	public static void traitRecipeCountsLoad(GameTestHelper helper) {
		helper.assertTrue(traitRecipe(helper, "torch_place").additionCount() == 64,
				"Spelunking should cost the 64 torches its recipe lists");
		helper.assertTrue(traitRecipe(helper, "thorny").additionCount() == 4,
				"Thorny should cost the 4 cactus its recipe lists");
		helper.assertTrue(traitRecipe(helper, "critical").additionCount() == 1,
				"a recipe with no count should cost one item");

		for (var holder : helper.getLevel().recipeAccess().getRecipes()) {
			if (holder.value() instanceof TraitAdditionRecipe recipe) {
				int stackSize = new ItemStack(recipe.additionItem()).getMaxStackSize();
				helper.assertTrue(recipe.additionCount() <= stackSize, holder.id().identifier() + " asks for "
						+ recipe.additionCount() + " but only " + stackSize + " fit in the smithing slot");
			}
		}

		helper.succeed();
	}

	/**
	 * What recipe viewers show for every loaded trait recipe is something the smithing
	 * table does: each example matches its recipe, at the count shown, and turns the gear
	 * shown into the result shown.
	 */
	public static void traitRecipeExamples(GameTestHelper helper) {
		int recipes = 0;
		for (var holder : helper.getLevel().recipeAccess().getRecipes()) {
			if (!(holder.value() instanceof TraitAdditionRecipe recipe)) {
				continue;
			}
			recipes++;
			String id = holder.id().identifier().toString();
			String tag = id.substring(id.indexOf("trait_") + "trait_".length());
			List<TraitRecipeExample> examples = TraitRecipeExample.of(recipe);

			helper.assertTrue(examples.stream().anyMatch(TraitRecipeExample::adds), id + " should show adding");
			helper.assertTrue(examples.stream().anyMatch(e -> !e.adds()), id + " should show removing");

			for (TraitRecipeExample example : examples) {
				helper.assertTrue(example.addition().getCount() == (example.adds() ? recipe.additionCount() : 1),
						id + " shows the wrong cost");
				helper.assertTrue(LootUtils.hasRawTrait(example.result(), tag) == example.adds()
						&& LootUtils.hasRawTrait(example.base(), tag) != example.adds(),
						id + " should show gear without the trait on one side and with it on the other");
				// Example gear comes from no biome, so only a biome trait may refuse it.
				boolean biomeTrait = ModifierRegistry.getModifier(tag).foundIn() != null;
				helper.assertTrue(example.adds() && biomeTrait
						|| recipe.matches(new SmithingRecipeInput(example.template(), example.base(), example.addition()),
								helper.getLevel()),
						id + " shows inputs the recipe does not accept");
			}
		}
		helper.assertTrue(recipes > 0, "trait recipes should be loaded");

		try (Config.Substitution off = Config.DISABLED_TRAITS.substitute(List.of("critical"))) {
			helper.assertFalse(TraitRecipeExample.of(traitRecipe(helper, "critical")).stream()
					.anyMatch(TraitRecipeExample::adds), "a disabled trait should not show as addable");
		}

		helper.succeed();
	}

	/**
	 * Taking the result uses up the recipe's whole count. Vanilla's onTake shrinks each
	 * input by one, so the other three cactus here only go if the loader's SMITHING_TAKE
	 * hook really runs. Also checks the preview, which has to vanish the moment the slot
	 * can no longer pay.
	 */
	public static void smithingTakeConsumesCount(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		SmithingMenu menu = openSmithing(helper, player, new ItemStack(ModItems.MOD_ADD.get()),
				newArmor(ToolType.CHESTPLATE), new ItemStack(Items.CACTUS, 3));

		helper.assertTrue(menu.getSlot(SmithingMenu.RESULT_SLOT).getItem().isEmpty(),
				"3 cactus should not preview a trait that costs 4");

		menu.getSlot(SmithingMenu.ADDITIONAL_SLOT).set(new ItemStack(Items.CACTUS, 4));
		helper.assertTrue(hasTrait(menu.getSlot(SmithingMenu.RESULT_SLOT).getItem(), "thorny"),
				"4 cactus should preview thorny");

		menu.getSlot(SmithingMenu.ADDITIONAL_SLOT).remove(1);
		helper.assertTrue(menu.getSlot(SmithingMenu.RESULT_SLOT).getItem().isEmpty(),
				"the preview should clear when the stack drops below the count");

		menu.getSlot(SmithingMenu.ADDITIONAL_SLOT).set(new ItemStack(Items.CACTUS, 10));
		menu.clicked(SmithingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);

		helper.assertTrue(hasTrait(menu.getCarried(), "thorny"), "the taken result should contain thorny");
		ItemStack left = menu.getSlot(SmithingMenu.ADDITIONAL_SLOT).getItem();
		helper.assertTrue(left.is(Items.CACTUS) && left.getCount() == 6,
				"taking the result should consume exactly 4 of 10 cactus, left " + left.getCount());
		helper.assertTrue(menu.getSlot(SmithingMenu.TEMPLATE_SLOT).getItem().isEmpty()
						&& menu.getSlot(SmithingMenu.BASE_SLOT).getItem().isEmpty(),
				"the template and the gear should still be consumed once each");

		assertStat(helper, player, ModStat.TRAITS_ADDED, 1);
		helper.succeed();
	}

	/**
	 * Shift-clicking the result pays the same price and has the same effects as a click:
	 * the gear credits this world's forger and counts as a crafted trait. It is its own
	 * path through the menu: the result is moved into the inventory first and onTake is
	 * then handed an empty stack, so anything hung off the crafted item never runs for it.
	 */
	public static void smithingShiftClickConsumesCount(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		// DirtPlace never rolls on armor; it is here as the one trait named after a forger.
		ItemStack chestplate = newArmor(ToolType.CHESTPLATE);
		TraitGrant.force(chestplate, graceOf("Nobody"));
		SmithingMenu menu = openSmithing(helper, player, new ItemStack(ModItems.MOD_ADD.get()), chestplate,
				new ItemStack(Items.CACTUS, 10));

		menu.clicked(SmithingMenu.RESULT_SLOT, 0, ContainerInput.QUICK_MOVE, player);

		ItemStack taken = player.getInventory().getNonEquipmentItems().stream()
				.filter(s -> hasTrait(s, "thorny")).findFirst().orElse(ItemStack.EMPTY);
		helper.assertTrue(hasTrait(taken, "thorny"),
				"shift-clicking should move the thorny chestplate into the inventory");
		ItemStack left = menu.getSlot(SmithingMenu.ADDITIONAL_SLOT).getItem();
		helper.assertTrue(left.is(Items.CACTUS) && left.getCount() == 6,
				"a shift-click take should consume exactly 4 of 10 cactus, left " + left.getCount());
		helper.assertTrue(menu.getSlot(SmithingMenu.RESULT_SLOT).getItem().isEmpty(),
				"nothing should be left to take once the gear is gone");
		assertWorldForger(helper, taken);
		assertAdvancementDone(helper, player, "add_trait");

		helper.succeed();
	}

	/**
	 * Through a real menu, the removal template previews with one item and takes one.
	 * Stripping a trait for the full price again would make undoing Spelunking cost a
	 * second stack of torches. Nor is it adding a trait: the take hook serves both
	 * templates and used to fire the crafted-trait criterion behind add_trait for either.
	 * (smithingShiftClickConsumesCount is the control: an add does complete it.)
	 */
	public static void smithingRemovalCostsOne(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		ItemStack thornyChestplate = newArmor(ToolType.CHESTPLATE, "thorny");

		SmithingMenu menu = openSmithing(helper, player, new ItemStack(ModItems.MOD_SUB.get()), thornyChestplate,
				new ItemStack(Items.CACTUS));

		ItemStack preview = menu.getSlot(SmithingMenu.RESULT_SLOT).getItem();
		helper.assertTrue(!preview.isEmpty() && !hasTrait(preview, "thorny"),
				"one cactus should be enough to preview the removal");

		menu.getSlot(SmithingMenu.ADDITIONAL_SLOT).set(new ItemStack(Items.CACTUS, 10));
		menu.clicked(SmithingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);

		helper.assertTrue(!menu.getCarried().isEmpty() && !hasTrait(menu.getCarried(), "thorny"),
				"the taken result should have lost thorny");
		ItemStack left = menu.getSlot(SmithingMenu.ADDITIONAL_SLOT).getItem();
		helper.assertTrue(left.is(Items.CACTUS) && left.getCount() == 9,
				"removing a trait should consume exactly 1 of 10 cactus, left " + left.getCount());
		helper.assertFalse(advancementDone(helper, player, "add_trait"),
				"removing a trait must not complete add_trait");
		assertStat(helper, player, ModStat.TRAITS_ADDED, 0);
		assertStat(helper, player, ModStat.TRAITS_REMOVED, 1);

		helper.succeed();
	}

	/**
	 * CloneItem (smithing/retexture output) must carry over enchantments and repair cost,
	 * and must arrive with its derived components already stamped: it builds a fresh
	 * stack rather than going through GearTags.mutate, so it has to refresh explicitly.
	 * Without that the smithing output carried default attributes and durability until
	 * its first inventoryTick.
	 */
	public static void clonePreservesEnchantments(GameTestHelper helper) {
		var enchants = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		Holder<Enchantment> sharpness = enchants.getOrThrow(Enchantments.SHARPNESS);

		ItemStack sword = newTool(ToolType.SWORD);
		LootUtils.setStats(sword, 5.0f);
		sword.enchant(sharpness, 3);
		sword.set(DataComponents.REPAIR_COST, 5);
		sword.set(DataComponents.DAMAGE, 7);

		ItemStack clone = LootUtils.CloneItem(sword);

		helper.assertTrue(clone.getEnchantments().getLevel(sharpness) == 3,
				"clone should keep Sharpness III");
		helper.assertTrue(clone.getOrDefault(DataComponents.REPAIR_COST, 0) == 5,
				"clone should keep the anvil repair cost");
		helper.assertTrue(clone.getOrDefault(DataComponents.DAMAGE, 0) == 7,
				"clone should keep its durability damage");

		helper.assertFalse(heldAttributes(clone).modifiers().isEmpty(),
				"clone should arrive with its attributes already stamped");
		helper.assertTrue(clone.getMaxDamage() == LootItem.computeMaxDamage(sword),
				"clone should arrive with the right durability, not the item default");

		helper.succeed();
	}
}
