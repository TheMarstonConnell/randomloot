package dev.marston.randomloot.gametest;

import java.util.List;
import java.util.function.Consumer;

import dev.marston.randomloot.RandomLoot;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;

/**
 * The gametest table: one row per shared gametest, enumerated by both loaders.
 *
 * <p>To add a shared gametest, write its body in the {@code *GameTests} class it fits and add one
 * row to {@link #ROWS}. Neither loader needs touching: each has an adapter that
 * registers whatever {@link #rows()} returns (NeoForge
 * {@code RandomLootGameTests.onRegisterGameTests}, Fabric
 * {@code RandomLootFabricGameTests.registerShared}), so a test cannot exist on one
 * loader and be missing on the other.
 *
 * <p>A test that only makes sense on one loader does not belong here; it stays in
 * that loader's adapter class.
 */
public final class GameTestTable {

	private GameTestTable() {
	}

	/** Ticks a test may run before it fails, unless its row says otherwise. */
	public static final int DEFAULT_MAX_TICKS = 200;

	/** The empty 3x3x3 structure every shared test runs in ({@code data/randomloot/structure/empty.nbt}). */
	public static final Identifier STRUCTURE = Identifier.fromNamespaceAndPath(RandomLoot.MODID, "empty");

	/** The test environment every shared test runs in. Each loader registers it, empty, under this id. */
	public static final Identifier ENVIRONMENT = Identifier.fromNamespaceAndPath(RandomLoot.MODID, "default_env");

	/**
	 * One shared gametest.
	 *
	 * @param name     snake_case path of the test id, which is {@code randomloot:<name>} on both loaders
	 * @param body     the test, a public static method of a {@code *GameTests} class
	 * @param maxTicks ticks the test may run before it fails
	 */
	public record Row(String name, Consumer<GameTestHelper> body, int maxTicks) {

		/** The test id, the same on both loaders. */
		public Identifier id() {
			return Identifier.fromNamespaceAndPath(RandomLoot.MODID, this.name);
		}

		/** How the test is set up and run, given the loader's holder for {@link GameTestTable#ENVIRONMENT}. */
		public TestData<Holder<TestEnvironmentDefinition<?>>> data(Holder<TestEnvironmentDefinition<?>> environment) {
			return new TestData<>(environment, STRUCTURE, this.maxTicks, 0, true);
		}
	}

	private static Row row(String name, Consumer<GameTestHelper> body) {
		return new Row(name, body, DEFAULT_MAX_TICKS);
	}

	private static final List<Row> ROWS = List.of(
			row("trait_grant_adds_then_levels", TraitGrantGameTests::traitGrantAddsThenLevels),
			row("trait_grant_refuses_what_the_gate_refuses", TraitGrantGameTests::traitGrantRefusesWhatTheGateRefuses),
			row("trait_grant_removes", TraitGrantGameTests::traitGrantRemoves),
			row("trait_grant_stamps_world_forger", TraitGrantGameTests::traitGrantStampsWorldForger),
			row("trait_dispatch_runs_pre_hit_traits_first", TraitGrantGameTests::traitDispatchRunsPreHitTraitsFirst),
			row("trait_dispatch_leaves_rolling_gear_inert", TraitGrantGameTests::traitDispatchLeavesRollingGearInert),
			row("trait_dispatch_saves_only_changed_traits", TraitGrantGameTests::traitDispatchSavesOnlyChangedTraits),
			row("unbreaking_rolls_per_durability_point", BuiltInTraitGameTests::unbreakingRollsPerDurabilityPoint),
			row("stamp_writes_what_the_gear_roll_decided", GearGameTests::stampWritesWhatTheGearRollDecided),
			row("gen_tool_dispenser", LootGameTests::genToolDispenser),
			row("dispenser_opens_case", LootGameTests::dispenserOpensCase),
			row("case_opens_into_hand", LootGameTests::caseOpensIntoHand),
			row("case_roll_reveal", GearGameTests::caseRollReveal),
			row("deterministic_roll_lifecycles", GearGameTests::deterministicRollLifecycles),
			row("break_block", GearGameTests::breakBlock),
			row("advancements_load", ModGameTests::advancementsLoad),
			row("stats_follow_cases", StatGameTests::statsFollowCases),
			row("stats_follow_gear_use", StatGameTests::statsFollowGearUse),
			row("stats_follow_armor", StatGameTests::statsFollowArmor),
			row("stats_count_real_executions", StatGameTests::statsCountRealExecutions),
			row("stats_follow_traits", StatGameTests::statsFollowTraits),
			row("xp_level_curve", GearGameTests::xpLevelCurve),
			row("level_up_rolls_trait", GearGameTests::levelUpRollsTrait),
			row("disabled_trait_is_filtered", TraitGrantGameTests::disabledTraitIsFiltered),
			row("client_follows_server_toggles", TraitGrantGameTests::clientFollowsServerToggles),
			row("kill_trait_hooks", BuiltInTraitGameTests::killTraitHooks),
			row("catalyst_extends_effects", BuiltInTraitGameTests::catalystExtendsEffects),
			row("stench_debuffs_mobs", BuiltInTraitGameTests::stenchDebuffsMobs),
			row("new_trait_recipes_load", CraftingGameTests::newTraitRecipesLoad),
			row("tool_repairable", CraftingGameTests::toolRepairable),
			row("armor_components", GearGameTests::armorComponents),
			row("armor_xp_on_damage", GearGameTests::armorXpOnDamage),
			row("thorny_reflects_for_player", BuiltInTraitGameTests::thornyReflectsForPlayer),
			row("migration_restores_derived_components", GearGameTests::migrationRestoresDerivedComponents),
			row("featherweight_softens_fall_damage", BuiltInTraitGameTests::featherweightSoftensFallDamage),
			row("adrenaline_grants_speed", BuiltInTraitGameTests::adrenalineGrantsSpeed),
			row("bulwark_blocks_some_hits", BuiltInTraitGameTests::bulwarkBlocksSomeHits),
			row("unbreaking_skips_armor_durability", BuiltInTraitGameTests::unbreakingSkipsArmorDurability),
			row("soulbound_owner_mines_faster", BuiltInTraitGameTests::soulboundOwnerMinesFaster),
			row("enchanting_table_filters_by_type", CraftingGameTests::enchantingTableFiltersByType),
			row("axe_tool_actions", GearGameTests::axeToolActions),
			row("shovel_flattens", GearGameTests::shovelFlattens),
			row("loot_injection_adds_cases", LootGameTests::lootInjectionAddsCases),
			row("loot_injection_skips_block_drops", LootGameTests::lootInjectionSkipsBlockDrops),
			row("anvil_cannot_combine_loot_gear", CraftingGameTests::anvilCannotCombineLootGear),
			row("armor_repairable", CraftingGameTests::armorRepairable),
			row("admin_commands", ModGameTests::adminCommands),
			row("smithing_trait_gating", CraftingGameTests::smithingTraitGating),
			row("smithing_craft_sequence", CraftingGameTests::smithingCraftSequence),
			row("trait_recipe_counts_load", CraftingGameTests::traitRecipeCountsLoad),
			row("trait_recipe_examples", CraftingGameTests::traitRecipeExamples),
			row("smithing_take_consumes_count", CraftingGameTests::smithingTakeConsumesCount),
			row("smithing_shift_click_consumes_count", CraftingGameTests::smithingShiftClickConsumesCount),
			row("smithing_removal_costs_one", CraftingGameTests::smithingRemovalCostsOne),
			row("when_asks_about_the_target", TraitEventGameTests::whenAsksAboutTheTarget),
			row("chaotic_fluctuates_attack_damage", BuiltInTraitGameTests::chaoticFluctuatesAttackDamage),
			row("chaotic_grants_roll_own_seeds", TraitGrantGameTests::chaoticGrantsRollOwnSeeds),
			row("single_level_effects_stop_at_level_one", TraitGrantGameTests::singleLevelEffectsStopAtLevelOne),
			row("clone_preserves_enchantments", CraftingGameTests::clonePreservesEnchantments),
			row("loader_hooks_all_bound", ModGameTests::loaderHooksAllBound),
			row("datapack_traits_load", TraitEffectGameTests::datapackTraitsLoad),
			row("effects_share_a_trait", TraitEffectGameTests::effectsShareATrait),
			row("retaliation_ends", TraitEffectGameTests::retaliationEnds),
			row("effects_take_any_event", TraitEventGameTests::effectsTakeAnyEvent),
			row("conditions_decide", TraitEventGameTests::conditionsDecide),
			row("cooldown_starts_when_something_happens", TraitEventGameTests::cooldownStartsWhenSomethingHappens),
			row("prospector_finds", BuiltInTraitGameTests::prospectorFinds),
			row("numbers_follow_the_game", TraitEventGameTests::numbersFollowTheGame),
			row("counters_stay_on_gear", TraitEventGameTests::countersStayOnGear),
			row("stonewall_braces_while_crouching", BuiltInTraitGameTests::stonewallBracesWhileCrouching),
			row("midas_touch_turns_stone_to_gold_ore", BuiltInTraitGameTests::midasTouchTurnsStoneToGoldOre),
			row("attributes_last_while_held", TraitEffectGameTests::attributesLastWhileHeld),
			row("groups_share_a_chance", TraitEventGameTests::groupsShareAChance),
			row("break_blocks_in_shapes", TraitEffectGameTests::breakBlocksInShapes),
			row("holder_events_reach_gear", TraitEventGameTests::holderEventsReachGear),
			row("deeds_reach_gear", TraitEventGameTests::deedsReachGear),
			row("traits_cheat_death", TraitEventGameTests::traitsCheatDeath),
			row("traits_save_breaking_gear", TraitEventGameTests::traitsSaveBreakingGear),
			row("effects_respect_protection", TraitEffectGameTests::effectsRespectProtection),
			row("traits_change_blocks", TraitEffectGameTests::traitsChangeBlocks),
			row("traits_know_each_other", TraitEventGameTests::traitsKnowEachOther),
			row("damage_changes", TraitEffectGameTests::damageChanges),
			row("drops_change", TraitEffectGameTests::dropsChange),
			row("trait_fuzz", TraitFuzzGameTests::traitFuzz),
			row("trait_fuzz_conditions_hold_back", TraitFuzzGameTests::traitFuzzConditionsHoldBack),
			row("reload_refreshes_stats", GearGameTests::reloadRefreshesStats),
			row("lumbering_fells_tree", BuiltInTraitGameTests::lumberingFellsTree),
			row("veiny_breaks_vein", BuiltInTraitGameTests::veinyBreaksVein),
			row("melting_keeps_stack_count", BuiltInTraitGameTests::meltingKeepsStackCount),
			row("area_break_keeps_shulker_contents", BuiltInTraitGameTests::areaBreakKeepsShulkerContents),
			row("detecting_markers_are_discarded", BuiltInTraitGameTests::detectingMarkersAreDiscarded),
			row("armor_xp_is_capped", GearGameTests::armorXpIsCapped),
			row("unbreakable_tool_keeps_durability", GearGameTests::unbreakableToolKeepsDurability),
			row("loot_injection_rolls_once_per_chest", LootGameTests::lootInjectionRollsOncePerChest),
			row("early_bird_reads_pre_hit_health", BuiltInTraitGameTests::earlyBirdReadsPreHitHealth),
			row("bonus_damage_follows_the_game", BuiltInTraitGameTests::bonusDamageFollowsTheGame),
			row("combos_hold_for_changes_that_wait", TraitEventGameTests::combosHoldForChangesThatWait),
			row("durability_and_potion_effects_change", TraitEffectGameTests::durabilityAndPotionEffectsChange),
			row("executioner_finishes_the_weak", BuiltInTraitGameTests::executionerFinishesTheWeak),
			row("counting_traits_keep_old_gear", BuiltInTraitGameTests::countingTraitsKeepOldGear),
			row("traits_give_and_take", BuiltInTraitGameTests::traitsGiveAndTake),
			row("pulling_drops_only_costs_if_there_are_any", TraitEffectGameTests::pullingDropsOnlyCostsIfThereAreAny),
			row("doing_nothing_costs_nothing", TraitEffectGameTests::doingNothingCostsNothing),
			row("directions_move_things", TraitEffectGameTests::directionsMoveThings),
			row("changed_blocks_take_a_shape", TraitEffectGameTests::changedBlocksTakeAShape),
			row("charge_works_on_any_action", TraitEventGameTests::chargeWorksOnAnyAction),
			row("stat_boost_traits_boost_melee", BuiltInTraitGameTests::statBoostTraitsBoostMelee),
			row("right_click_traits_yield_to_usable_offhand", GearGameTests::rightClickTraitsYieldToUsableOffhand),
			row("armor_xp_per_hit", GearGameTests::armorXpPerHit),
			row("anvil_books_filter_by_type", CraftingGameTests::anvilBooksFilterByType),
			row("creative_tab_lists_mod_items", LootGameTests::creativeTabListsModItems),
			// Also what writes the docs, in a run started with RL_PROD=false (see GenWiki).
			row("wiki_generates", ModGameTests::wikiGenerates),
			row("trait_blocks_load", ModGameTests::traitBlocksLoad),
			row("wiki_needs_every_trait_recipe", ModGameTests::wikiNeedsEveryTraitRecipe));

	/** Every shared gametest, in the order the loaders register them. */
	public static List<Row> rows() {
		return ROWS;
	}
}
