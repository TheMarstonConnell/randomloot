package dev.marston.randomloot.gametest;

import static dev.marston.randomloot.gametest.GameTestHelpers.anvilResult;
import static dev.marston.randomloot.gametest.GameTestHelpers.buildCreativeTab;
import static dev.marston.randomloot.gametest.GameTestHelpers.doDeeds;
import static dev.marston.randomloot.gametest.GameTestHelpers.eatBread;
import static dev.marston.randomloot.gametest.GameTestHelpers.enablePvp;
import static dev.marston.randomloot.gametest.GameTestHelpers.execute;
import static dev.marston.randomloot.gametest.GameTestHelpers.freshHit;
import static dev.marston.randomloot.gametest.GameTestHelpers.hasTrait;
import static dev.marston.randomloot.gametest.GameTestHelpers.lootTable;
import static dev.marston.randomloot.gametest.GameTestHelpers.mockVulnerablePlayer;
import static dev.marston.randomloot.gametest.GameTestHelpers.newArmor;
import static dev.marston.randomloot.gametest.GameTestHelpers.newTool;
import static dev.marston.randomloot.gametest.GameTestHelpers.openSmithing;
import static dev.marston.randomloot.gametest.GameTestHelpers.pickUp;
import static dev.marston.randomloot.gametest.GameTestHelpers.pickUpOrb;
import static dev.marston.randomloot.gametest.GameTestHelpers.raiseShield;
import static dev.marston.randomloot.gametest.GameTestHelpers.run;
import static dev.marston.randomloot.gametest.GameTestHelpers.tableOffers;
import static dev.marston.randomloot.gametest.GameTestHelpers.traitName;
import static dev.marston.randomloot.gametest.GameTestHelpers.withPack;
import static dev.marston.randomloot.gametest.GameTestHelpers.writePack;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import dev.marston.randomloot.GenWiki;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.items.ModItems;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import dev.marston.randomloot.loot.modifiers.TraitBlocks;
import dev.marston.randomloot.platform.GameHook;
import dev.marston.randomloot.platform.GameHooks;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.ServerPlayerSuggestionContext;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;

/** The mod as a whole: loader hooks, commands, advancements and the generated docs. */
public final class ModGameTests {

	private ModGameTests() {
	}

	/**
	 * Every shipped advancement parsed and loaded. A malformed advancement JSON (or an
	 * unregistered criterion trigger id) is silently dropped at datapack load with only a
	 * log line, so this is the regression net for the whole advancement tab.
	 */
	public static void advancementsLoad(GameTestHelper helper) {
		ServerAdvancementManager advancements = helper.getLevel().getServer().getAdvancements();

		String[] ids = { "root", "salvage_gear", "craft_case", "open_case", "open_cases_10",
				"open_cases_25", "all_tool_types",
				"tool_level_1", "tool_level_5", "tool_level_10", "get_template", "swap_template",
				"add_trait", "trait_count_4", "biome_trait", "void_teleport", "executioner_kill",
				"lightning_strike", "beekeeper" };

		for (String id : ids) {
			helper.assertTrue(advancements.get(Identifier.fromNamespaceAndPath(RandomLoot.MODID, id)) != null,
					"advancement " + id + " should be loaded");
		}

		helper.succeed();
	}

	/** The /randomloot admin commands: give, trait add/remove (with gating), and xp. */
	public static void adminCommands(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		CommandSourceStack source = player.createCommandSourceStack().withPermission(PermissionSet.ALL_PERMISSIONS);
		Commands commands = helper.getLevel().getServer().getCommands();

		helper.assertTrue(run(commands, source, "randomloot give sword") == 1, "give should succeed");
		ItemStack given = player.getInventory().getNonEquipmentItems().stream()
				.filter(s -> s.is(ModItems.TOOL.get())).findFirst().orElse(ItemStack.EMPTY);
		helper.assertTrue(!given.isEmpty(), "give should put a tool in the player's inventory");
		helper.assertTrue(LootUtils.getToolType(given) == ToolType.SWORD, "give should respect the requested type");
		helper.assertTrue(LootUtils.getStats(given) == 0f, "given tool should have 0 goodness");
		helper.assertTrue(LootUtils.getModifiers(given).isEmpty(), "given tool should start with no traits");

		player.setItemInHand(InteractionHand.MAIN_HAND, given);

		helper.assertTrue(run(commands, source, "randomloot trait add critical") == 1, "trait add should succeed");
		helper.assertTrue(hasTrait(player.getMainHandItem(), "critical"), "trait add should apply the trait");

		// Biome gating: Void-Touched is End-only and this tool was forged in the test level.
		helper.assertTrue(run(commands, source, "randomloot trait add void_touched") == 0,
				"biome-restricted trait should be rejected");
		helper.assertFalse(hasTrait(player.getMainHandItem(), "void_touched"),
				"rejected trait must not land on the tool");

		// Tool gating: Thorny is armor-only.
		helper.assertTrue(run(commands, source, "randomloot trait add thorny") == 0,
				"armor-only trait should be rejected on a sword");

		helper.assertTrue(run(commands, source, "randomloot trait remove critical") == 1,
				"trait remove should succeed");
		helper.assertFalse(hasTrait(player.getMainHandItem(), "critical"), "trait remove should strip the trait");

		// The reply names the trait as it went onto the gear. Grace is named after this
		// world's forger, while the registry's own copy carries one rolled at start-up
		// (the same forger one start in six, when this cannot tell the two apart).
		List<String> replies = new ArrayList<>();
		CommandSourceStack listening = source.withSource(new CommandSource() {
			@Override
			public void sendSystemMessage(Component message) {
				replies.add(message.getString());
			}

			@Override
			public boolean acceptsSuccess() {
				return true;
			}

			@Override
			public boolean acceptsFailure() {
				return true;
			}

			@Override
			public boolean shouldInformAdmins() {
				return false;
			}
		});
		helper.assertTrue(run(commands, listening, "randomloot trait add dirt_place") == 1,
				"trait add should accept dirt_place on a sword");
		String onGear = traitName(player.getMainHandItem(), "dirt_place");
		helper.assertTrue(replies.size() == 1 && replies.get(0).startsWith("Added " + onGear + " to "),
				"the reply should name the trait as it is on the gear, " + onGear + ", got " + replies);

		// Tab-completion for `trait add` only offers traits the command would accept.
		// 26.4 completes against the server's suggestion tree, from a player context (opped, like source).
		SuggestionContext asOp = new ServerPlayerSuggestionContext(player) {
			@Override
			public PermissionSet permissions() {
				return PermissionSet.ALL_PERMISSIONS;
			}
		};
		List<String> suggested = commands.suggestionBox().parse("randomloot trait add ", asOp).computeSuggestions()
				.join().getList().stream().map(Suggestion::getText).toList();
		helper.assertTrue(suggested.contains("critical"), "addable trait should be suggested");
		helper.assertFalse(suggested.contains("thorny"), "armor-only trait must not be suggested for a sword");
		helper.assertFalse(suggested.contains("void_touched"),
				"biome-restricted trait must not be suggested outside its biome");

		helper.assertTrue(run(commands, source, "randomloot xp 500") == 1, "xp should succeed");
		helper.assertTrue(LootUtils.getLevel(player.getMainHandItem()) == 1, "500 XP should level the tool to 1");

		// The whole tree is gamemaster-gated, so an unprivileged source can't even see it.
		CommandSourceStack noPerms = player.createCommandSourceStack()
				.withMaximumPermission(PermissionSet.NO_PERMISSIONS);
		boolean denied;
		try {
			execute(commands, noPerms, "randomloot xp 1");
			denied = false;
		} catch (CommandSyntaxException e) {
			denied = true;
		}
		helper.assertTrue(denied, "command should require gamemaster permissions");

		helper.succeed();
	}

	/**
	 * Wiki generation from this server's loaded data: every trait MODIFIERS.md lists has
	 * a recipe that loaded, and the docs render without throwing. In a run started with
	 * {@code RL_PROD=false} this row is also what writes the docs (see {@link GenWiki}),
	 * so a failure here fails that run instead of committing a wrong page.
	 */
	public static void wikiGenerates(GameTestHelper helper) {
		GenWiki.generate(helper.getLevel().recipeAccess().getRecipes());
		helper.succeed();
	}

	/**
	 * A trait whose recipe did not load stops wiki generation and is named in the
	 * failure. It used to be written out as "crafting: n/a" with a warning in the log,
	 * and a release shipped with all 68 entries reading that way.
	 */
	public static void wikiNeedsEveryTraitRecipe(GameTestHelper helper) {
		List<RecipeHolder<?>> withoutThorny = helper.getLevel().recipeAccess().getRecipes().stream()
				.filter(h -> !h.id().identifier().getPath().equals("trait_thorny"))
				.toList();

		try {
			GenWiki.render(withoutThorny);
		} catch (IllegalStateException expected) {
			helper.assertTrue(expected.getMessage().contains("thorny"),
					"the failure should name the trait with no recipe, got: " + expected.getMessage());
			helper.succeed();
			return;
		}
		throw helper.assertionException(Component.literal("rendering the wiki without Thorny's recipe should fail"));
	}

	/**
	 * Every GameHook reaches common on the loader under test. Each step makes the game do
	 * the thing behind a hook, through the loader's real wiring - an event listener, a
	 * mixin, an item override or a loot modifier file - and GameHooks records what
	 * arrived. A hook wired on one loader and forgotten on the other, a mixin dropped from
	 * the mixins json, a handler deleted from a shim: each leaves its hook undelivered.
	 *
	 * <p>COMMANDS, CONFIG and TRAIT_RELOAD arrive while the server starts, TRAIT_SYNC when a
	 * mock player joins and SERVER_TICK at the end of every tick, so there is no step for
	 * them. Two hooks are left out for good: nothing can deliver SERVER_STOPPING while the
	 * server running this test is still up, and TRAITS_RECEIVED needs a client.
	 */
	public static void loaderHooksAllBound(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		enablePvp(helper);
		ServerPlayer player = mockVulnerablePlayer(helper);
		ServerPlayer attacker = mockVulnerablePlayer(helper);

		// DAMAGE_PRE, DAMAGE_POST, ARMOR_HURT: a player in a chestplate takes a hit.
		// (Only a player's armor wears: LivingEntity.hurtArmor does nothing for a mob.)
		player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
		freshHit(helper, player, player.damageSources().playerAttack(attacker), 8.0f);

		// KILL
		LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		helper.hurt(zombie, zombie.damageSources().generic(), 1000.0f);

		// BLOCK_DROPS. The zombie's death was ENTITY_DROPS.
		BlockPos dirt = new BlockPos(0, 1, 2);
		helper.setBlock(dirt, Blocks.DIRT);
		player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
		player.gameMode.destroyBlock(helper.absolutePos(dirt));

		// BREAK_SPEED
		player.getDestroySpeed(Blocks.STONE.defaultBlockState());

		// AFTER_USE_ITEM
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
		player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND);

		// JUMP, EAT, SHIELD_BLOCK
		player.jumpFromGround();
		eatBread(player);
		raiseShield(helper, player, 1.0f);
		// Where it is not behind the shield.
		attacker.setPos(player.position());
		freshHit(helper, player, player.damageSources().playerAttack(attacker), 4.0f);

		// CRITICAL_HIT, DEATH, ITEM_BREAK
		player.crit(attacker);
		helper.hurt(helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1)), level.damageSources().generic(), 1000.0f);
		new ItemStack(Items.IRON_SWORD).hurtAndBreak(1, player, EquipmentSlot.MAINHAND);

		// PICKUP, PICKUP_EXPERIENCE, FISH, BREED, TRADE
		pickUp(player, new ItemStack(Items.STICK));
		pickUpOrb(player, 1);
		doDeeds(helper, player);

		// CREATIVE_TAB
		buildCreativeTab(helper, ModItems.CREATIVE_TAB);

		// ANVIL_COMBINE
		anvilResult(helper, player, newTool(ToolType.SWORD), newTool(ToolType.SWORD));

		// ENCHANT_GATE
		var enchants = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		tableOffers(newTool(ToolType.SWORD), enchants.getOrThrow(Enchantments.SHARPNESS),
				enchants.getOrThrow(Enchantments.EFFICIENCY));

		// LOOT_INJECTION
		lootTable(helper, "chests/simple_dungeon")
				.getRandomItems(new LootParams.Builder(level).create(LootContextParamSets.EMPTY));

		// SMITHING_TAKE
		SmithingMenu smithing = openSmithing(helper, player, new ItemStack(ModItems.MOD_ADD.get()),
				newArmor(ToolType.CHESTPLATE), new ItemStack(Items.CACTUS, 4));
		smithing.clicked(SmithingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);

		Set<GameHook> undelivered = GameHooks.undelivered();
		undelivered.remove(GameHook.SERVER_STOPPING);
		undelivered.remove(GameHook.TRAITS_RECEIVED);
		// A gametest server has no client.
		undelivered.remove(GameHook.SERVER_TOGGLES);
		undelivered.remove(GameHook.CLIENT_CONNECTION);
		helper.assertTrue(undelivered.isEmpty(), "this loader never delivered these hooks: " + undelivered);

		helper.succeed();
	}

	public static void traitBlocksLoad(GameTestHelper helper) {
		Map<String, String> examples = TraitBlocks.examples();
		String[] files = examples.entrySet().stream()
				.flatMap(e -> Stream.of("blocks/randomloot/trait/" + e.getKey() + ".json", e.getValue())).toArray(String[]::new);
		withPack(helper, writePack(files), () -> examples.forEach((name, example) -> helper.assertTrue(
				ModifierRegistry.getModifier("blocks:" + name) != null, "does not load, see the log: " + example)));
		helper.succeed();
	}
}
