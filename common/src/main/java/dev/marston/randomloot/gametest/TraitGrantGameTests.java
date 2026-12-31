package dev.marston.randomloot.gametest;

import static dev.marston.randomloot.gametest.GameTestHelpers.advancementDone;
import static dev.marston.randomloot.gametest.GameTestHelpers.assertAdvancementDone;
import static dev.marston.randomloot.gametest.GameTestHelpers.gear;
import static dev.marston.randomloot.gametest.GameTestHelpers.graceOf;
import static dev.marston.randomloot.gametest.GameTestHelpers.hasTrait;
import static dev.marston.randomloot.gametest.GameTestHelpers.newArmor;
import static dev.marston.randomloot.gametest.GameTestHelpers.newTool;
import static dev.marston.randomloot.gametest.GameTestHelpers.openSmithing;
import static dev.marston.randomloot.gametest.GameTestHelpers.storedTrait;
import static dev.marston.randomloot.gametest.GameTestHelpers.survivalPlayerHolding;
import static dev.marston.randomloot.gametest.GameTestHelpers.traitName;
import static dev.marston.randomloot.gametest.GameTestHelpers.traitRecipe;
import static dev.marston.randomloot.gametest.GameTestHelpers.worldGrace;

import dev.marston.randomloot.Config;
import dev.marston.randomloot.advancements.TraitObtainedTrigger;
import dev.marston.randomloot.component.ModDataComponents;
import dev.marston.randomloot.items.ModItems;
import dev.marston.randomloot.loot.GearTags;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.TraitEligibility;
import dev.marston.randomloot.loot.TraitGrant;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierConstants;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import dev.marston.randomloot.network.ServerTraitToggles;
import dev.marston.randomloot.network.TraitToggleSync;
import dev.marston.randomloot.recipes.TraitAdditionRecipe;
import dev.marston.randomloot.recipes.TraitRecipeExample;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Giving gear traits, taking them away, and which of them then get to act. */
public final class TraitGrantGameTests {

	private TraitGrantGameTests() {
	}

	/**
	 * Trait grant, the way in: a trait the gear lacks is ADDED, a repeat of one that levels
	 * is LEVELED up to its cap, and from there it is refused with the gear left exactly as
	 * it was. Only an outcome that granted something counts as obtaining a trait.
	 */
	public static void traitGrantAddsThenLevels(GameTestHelper helper) {
		Long seed = helper.getLevel().getSeed();
		Modifier thorny = ModifierRegistry.getModifier("thorny");
		ItemStack chestplate = newArmor(ToolType.CHESTPLATE);

		// The stack-free form of the grant, kept in step: it has to store the same thing.
		CompoundTag asTag = new CompoundTag();
		TraitGrant.grant(TraitEligibility.contextOf(chestplate), asTag, thorny, seed, RandomSource.create());

		TraitGrant.Outcome added = TraitGrant.grant(chestplate, thorny, seed);
		helper.assertTrue(added.kind() == TraitGrant.Kind.ADDED,
				"a trait the gear lacks should be ADDED, got " + added.kind());
		helper.assertTrue(added.granted() && added.changed() && added.refusal() == null && added.gear() == chestplate,
				"an ADDED outcome is a grant on the stack it was given, with nothing to explain");
		helper.assertTrue(traitName(chestplate, "thorny").equals("Thorny"),
				"the gear should carry Thorny at its first level, got " + traitName(chestplate, "thorny"));

		TraitGrant.Kind leveledAsTag = TraitGrant.grant(TraitEligibility.contextOf(chestplate), asTag, thorny, seed, RandomSource.create());
		TraitGrant.Outcome leveled = TraitGrant.grant(chestplate, thorny, seed);
		helper.assertTrue(leveledAsTag == TraitGrant.Kind.LEVELED
						&& asTag.equals(GearTags.read(chestplate, Modifier.MODTAG)),
				"a grant onto a tag should store what a grant onto a stack stores, got " + asTag + " and "
						+ GearTags.read(chestplate, Modifier.MODTAG));
		helper.assertTrue(leveled.kind() == TraitGrant.Kind.LEVELED && leveled.granted(),
				"a repeat of a trait that levels should be LEVELED, got " + leveled.kind());
		helper.assertTrue(traitName(chestplate, "thorny").equals("Thorny II"),
				"the gear's own Thorny should have gone up a level, got " + traitName(chestplate, "thorny"));

		// Keep granting until the cap answers.
		ItemStack before;
		TraitGrant.Outcome last;
		int grants = 2;
		do {
			before = chestplate.copy();
			last = TraitGrant.grant(chestplate, thorny, seed);
		} while (last.kind() == TraitGrant.Kind.LEVELED && ++grants < 64);

		helper.assertTrue(last.kind() == TraitGrant.Kind.REFUSED
						&& last.gate().verdict() == TraitEligibility.Verdict.ALREADY_MAXED,
				"a trait at its cap should be refused as ALREADY_MAXED after " + grants + " grants, got " + last.kind());
		helper.assertTrue(!last.granted() && !last.changed() && last.refusal() != null,
				"a refusal changes nothing and explains itself");
		helper.assertTrue(ItemStack.matches(before, chestplate), "a refused grant must leave the gear as it was");

		ServerPlayer granted = helper.makeMockServerPlayerInLevel();
		leveled.obtainedBy(granted, TraitObtainedTrigger.SOURCE_CRAFTED);
		assertAdvancementDone(helper, granted, "add_trait");
		ServerPlayer refused = helper.makeMockServerPlayerInLevel();
		last.obtainedBy(refused, TraitObtainedTrigger.SOURCE_CRAFTED);
		helper.assertFalse(advancementDone(helper, refused, "add_trait"),
				"a refused grant must not count as obtaining a trait");

		helper.succeed();
	}

	/**
	 * Trait grant refuses whatever the gate refuses: it says which rule it was, explains
	 * it for a player and leaves the gear alone. One case per gate reason.
	 */
	public static void traitGrantRefusesWhatTheGateRefuses(GameTestHelper helper) {
		Modifier critical = ModifierRegistry.getModifier("critical");
		Modifier veiny = ModifierRegistry.getModifier("veiny");

		assertRefused(helper, new ItemStack(Items.STICK), critical, TraitEligibility.Verdict.NOT_GEAR);

		ItemStack rolling = newTool(ToolType.SWORD);
		LootUtils.startRoll(rolling, helper.getLevel().getGameTime() + LootUtils.ROLL_TICKS);
		assertRefused(helper, rolling, critical, TraitEligibility.Verdict.ROLLING);

		assertRefused(helper, newTool(ToolType.SWORD), ModifierRegistry.getModifier("thorny"),
				TraitEligibility.Verdict.WRONG_TYPE);
		// Void-Touched is End-only. Test gear has no biome, which reads as the overworld.
		assertRefused(helper, newTool(ToolType.PICKAXE), ModifierRegistry.getModifier("void_touched"),
				TraitEligibility.Verdict.WRONG_BIOME);

		ItemStack veinyPickaxe = newTool(ToolType.PICKAXE, "veiny");
		assertRefused(helper, veinyPickaxe, ModifierRegistry.getModifier("excavator"),
				TraitEligibility.Verdict.INCOMPATIBLE);
		// Veiny has a single level, so a second one is refused, not silently dropped.
		assertRefused(helper, veinyPickaxe, veiny, TraitEligibility.Verdict.ALREADY_MAXED);

		try (Config.Substitution off = Config.DISABLED_TRAITS.substitute(List.of("critical"))) {
			assertRefused(helper, newTool(ToolType.SWORD), critical, TraitEligibility.Verdict.DISABLED);
		}

		helper.succeed();
	}

	/** Granting the trait is refused for the given reason, explains itself and changes nothing. */
	private static void assertRefused(GameTestHelper helper, ItemStack gear, Modifier trait,
			TraitEligibility.Verdict why) {
		ItemStack before = gear.copy();
		TraitGrant.Outcome outcome = TraitGrant.grant(gear, trait, helper.getLevel().getSeed());

		helper.assertTrue(outcome.kind() == TraitGrant.Kind.REFUSED && outcome.gate().verdict() == why,
				trait.tagName() + " should be refused as " + why + ", got " + outcome.kind()
						+ (outcome.gate() == null ? "" : " as " + outcome.gate().verdict()));
		helper.assertTrue(!outcome.granted() && !outcome.changed() && outcome.refusal() != null,
				"a refusal changes nothing and explains itself (" + why + ")");
		helper.assertTrue(ItemStack.matches(before, gear),
				"a refused grant must leave the gear as it was (" + why + ")");
	}

	/**
	 * Trait grant, the way out: a trait on the gear is REMOVED and one that is not there is
	 * NOT_PRESENT. No gate stands in the way, so a trait on the wrong kind of gear, or one
	 * switched off in the config, still comes off. Removing obtains nothing.
	 */
	public static void traitGrantRemoves(GameTestHelper helper) {
		Modifier critical = ModifierRegistry.getModifier("critical");
		Modifier thorny = ModifierRegistry.getModifier("thorny");

		ItemStack sword = newTool(ToolType.SWORD);
		TraitGrant.grant(sword, critical, helper.getLevel().getSeed());
		helper.assertTrue(LootUtils.hasRawTrait(sword, "critical"), "the sword should start with critical");

		TraitGrant.Outcome removed = TraitGrant.remove(sword, critical);
		helper.assertTrue(removed.kind() == TraitGrant.Kind.REMOVED,
				"a trait on the gear should be REMOVED, got " + removed.kind());
		helper.assertTrue(removed.changed() && !removed.granted() && removed.refusal() == null,
				"a removal changes the gear, grants nothing and has nothing to explain");
		helper.assertFalse(LootUtils.hasRawTrait(sword, "critical"), "a removed trait should be gone from the gear");

		ItemStack bare = sword.copy();
		TraitGrant.Outcome absent = TraitGrant.remove(sword, critical);
		helper.assertTrue(absent.kind() == TraitGrant.Kind.NOT_PRESENT && !absent.changed()
				&& absent.refusal() != null, "a trait the gear lacks should be NOT_PRESENT, got " + absent.kind());
		helper.assertTrue(ItemStack.matches(bare, sword), "removing a trait that is not there must change nothing");

		ItemStack thornySword = newTool(ToolType.SWORD, "thorny");
		helper.assertTrue(TraitGrant.remove(thornySword, thorny).kind() == TraitGrant.Kind.REMOVED,
				"a trait on the wrong kind of gear should still come off");

		ItemStack switchedOff = newTool(ToolType.SWORD, "critical");
		try (Config.Substitution off = Config.DISABLED_TRAITS.substitute(List.of("critical"))) {
			helper.assertTrue(TraitGrant.remove(switchedOff, critical).kind() == TraitGrant.Kind.REMOVED,
					"a trait switched off in the config should still come off");
		}

		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		removed.obtainedBy(player, TraitObtainedTrigger.SOURCE_CRAFTED);
		helper.assertFalse(advancementDone(helper, player, "add_trait"),
				"removing a trait must not count as obtaining one");

		helper.succeed();
	}

	/**
	 * A trait named after a forger goes on as this world's. Grant stamps the trait it adds
	 * and leaves the rest of the gear alone; restamp, the smithing table's sweep, re-forges
	 * everything the gear carries.
	 */
	public static void traitGrantStampsWorldForger(GameTestHelper helper) {
		Modifier dirtPlace = ModifierRegistry.getModifier("dirt_place");
		// The registry's own Grace names no forger, so a grant that skipped the stamp
		// cannot pass by matching the world's.
		helper.assertTrue(dirtPlace.name().equals("Grace"),
				"the registry's Grace should be named plainly, got " + dirtPlace.name());
		long seed = 0;
		String expected = worldGrace(seed);

		ItemStack shovel = newTool(ToolType.SHOVEL);
		TraitGrant.Outcome granted = TraitGrant.grant(shovel, dirtPlace, seed);
		helper.assertTrue(granted.kind() == TraitGrant.Kind.ADDED && granted.trait().name().equals(expected),
				"the outcome should name the trait after the world's forger, got " + granted.trait().name());
		helper.assertTrue(traitName(shovel, "dirt_place").equals(expected),
				"granted dirt_place should be named after the world's forger, got "
						+ traitName(shovel, "dirt_place") + " expected " + expected);

		ItemStack noWorld = newTool(ToolType.SHOVEL);
		TraitGrant.grant(noWorld, dirtPlace, null);
		helper.assertTrue(traitName(noWorld, "dirt_place").equals("Grace"),
				"with no world to forge for, the trait should go on as plain Grace, got "
						+ traitName(noWorld, "dirt_place"));

		ItemStack foreign = newTool(ToolType.SWORD);
		TraitGrant.force(foreign, graceOf("Nobody"));
		TraitGrant.grant(foreign, ModifierRegistry.getModifier("critical"), seed);
		helper.assertTrue(traitName(foreign, "dirt_place").equals("Nobody's Grace"),
				"granting another trait should not re-forge one already on the gear, got "
						+ traitName(foreign, "dirt_place"));

		TraitGrant.restamp(foreign, seed);
		helper.assertTrue(traitName(foreign, "dirt_place").equals(expected),
				"restamp should re-forge a trait the gear came in with, got " + traitName(foreign, "dirt_place"));

		helper.succeed();
	}

	/**
	 * Trait dispatch runs a hit trait that reads pre-hit state before the weapon's other
	 * hit traits. Another trait's bonus damage is a damage event too and overwrites the
	 * note, so a sword with Feasting and Early Bird has to out-damage one with Feasting
	 * alone. (Feasting's key iterates ahead of Early Bird's in the trait tag, so in
	 * stored order it would go first.)
	 */
	public static void traitDispatchRunsPreHitTraitsFirst(GameTestHelper helper) {
		ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.SWORD));

		float[] lost = new float[2];
		String[][] traitSets = { { "feasting", "early_bird" }, { "feasting" } };
		for (int i = 0; i < traitSets.length; i++) {
			ItemStack sword = gear(helper, ToolType.SWORD, false, traitSets[i]);
			LivingEntity target = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
			// The swing itself, which is the damage event the note is taken from.
			helper.hurt(target, target.damageSources().playerAttack(player), 6.0f);
			float afterHit = target.getHealth();
			TraitDispatch.hit(sword, target, player);
			lost[i] = afterHit - target.getHealth();
		}
		helper.assertTrue(lost[1] > 0.0f, "Feasting should add bonus damage for a well-fed attacker");
		helper.assertTrue(lost[0] > lost[1],
				"Early Bird should still trigger when the tool has another bonus-damage trait, lost "
						+ lost[0] + " vs " + lost[1]);

		helper.succeed();
	}

	/**
	 * Gear still in its reveal roll is inert: trait dispatch runs none of its traits and
	 * spends none of its durability, for a hit, a broken block, a right-click, a tick, a
	 * kill, a stat read, a direct durability charge, or - worn - damage to its wearer and
	 * to the piece itself. Each case runs on live gear first, so the rolling half cannot
	 * pass by doing nothing.
	 */
	public static void traitDispatchLeavesRollingGearInert(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.SWORD));
		// Off the block the dirt goes on, and crouching for the placing trait. A mock
		// player never ticks its own pose.
		player.setPos(helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)));
		player.setShiftKeyDown(true);
		player.setPose(Pose.CROUCHING);
		BlockPos floor = new BlockPos(1, 0, 1);
		BlockPos onFloor = floor.above();
		helper.setBlock(floor, Blocks.STONE);

		for (boolean rolling : new boolean[] { false, true }) {
			String state = rolling ? "rolling" : "live";

			// Hit: Critical adds bonus damage and the hit costs one durability.
			ItemStack sword = gear(helper, ToolType.SWORD, rolling, "critical");
			LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
			float health = zombie.getHealth();
			TraitDispatch.hit(sword, zombie, player);
			helper.assertTrue((zombie.getHealth() < health) != rolling,
					"a hit with a " + state + " sword: Critical " + (rolling ? "must not" : "should") + " fire");
			helper.assertTrue(sword.getDamageValue() == (rolling ? 0 : 1),
					"a hit with a " + state + " sword cost " + sword.getDamageValue() + " durability");
			zombie.discard();

			// Break: Learning counts the block and the break costs one durability.
			ItemStack pick = gear(helper, ToolType.PICKAXE, rolling, "learning");
			CompoundTag counted = storedTrait(pick, "learning");
			TraitDispatch.blockBroken(pick, Blocks.STONE.defaultBlockState(), helper.absolutePos(onFloor), player);
			helper.assertTrue(storedTrait(pick, "learning").equals(counted) == rolling,
					"a block broken with a " + state + " pickaxe: Learning "
							+ (rolling ? "must not" : "should") + " count it");
			helper.assertTrue(pick.getDamageValue() == (rolling ? 0 : 1),
					"a block broken with a " + state + " pickaxe cost " + pick.getDamageValue() + " durability");

			// Right-click anywhere: Flame Thrower fires and pays durability for it.
			ItemStack thrower = gear(helper, ToolType.SWORD, rolling, "flame_thrower");
			player.setItemInHand(InteractionHand.MAIN_HAND, thrower);
			helper.assertTrue(TraitDispatch.usesAnywhere(thrower) != rolling,
					"a " + state + " sword " + (rolling ? "must not" : "should") + " claim the click");
			helper.assertTrue(TraitDispatch.use(thrower, player) != rolling,
					"a right-click with a " + state + " sword: Flame Thrower "
							+ (rolling ? "must not" : "should") + " fire");
			helper.assertTrue((thrower.getDamageValue() > 0) != rolling,
					"a right-click with a " + state + " sword cost " + thrower.getDamageValue() + " durability");
			level.getEntitiesOfClass(LargeFireball.class, player.getBoundingBox().inflate(8.0))
					.forEach(LargeFireball::discard);

			// Right-click on a block: Grace places dirt for a crouching holder.
			ItemStack shovel = gear(helper, ToolType.SHOVEL, rolling, "dirt_place");
			player.setItemInHand(InteractionHand.MAIN_HAND, shovel);
			BlockPos clicked = helper.absolutePos(floor);
			InteractionResult placed = TraitDispatch.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
					new BlockHitResult(Vec3.atCenterOf(clicked), Direction.UP, clicked, false)));
			helper.assertTrue(placed.consumesAction() != rolling, "a click on a block with a " + state
					+ " shovel: the placing trait " + (rolling ? "must not" : "should") + " take it");
			helper.assertTrue(helper.getBlockState(onFloor).is(Blocks.DIRT) != rolling,
					"a " + state + " shovel " + (rolling ? "must not" : "should") + " place dirt");
			helper.setBlock(onFloor, Blocks.AIR);

			// Tick: Hasty gives its holder Haste.
			ItemStack hasty = gear(helper, ToolType.PICKAXE, rolling, "hasty");
			player.removeEffect(MobEffects.HASTE);
			TraitDispatch.tick(hasty, player);
			helper.assertTrue(player.hasEffect(MobEffects.HASTE) != rolling,
					"a tick of a " + state + " pickaxe: Hasty " + (rolling ? "must not" : "should") + " run");

			// Kill: Nemesis counts what its weapon kills.
			ItemStack nemesis = gear(helper, ToolType.SWORD, rolling, "nemesis");
			CompoundTag kills = storedTrait(nemesis, "nemesis");
			LivingEntity victim = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
			TraitDispatch.kill(nemesis, victim, player);
			helper.assertTrue(storedTrait(nemesis, "nemesis").equals(kills) == rolling,
					"a kill with a " + state + " sword: Nemesis " + (rolling ? "must not" : "should") + " count it");
			victim.discard();

			// Stats and a direct charge: Fragile speeds the tool up, and five points cost five.
			ItemStack fragile = gear(helper, ToolType.PICKAXE, rolling, "fragile");
			helper.assertTrue((TraitDispatch.statMultiplier(fragile) > 1.0f) != rolling,
					"a " + state + " pickaxe: Fragile " + (rolling ? "must not" : "should") + " raise its stats");
			TraitDispatch.spendDurability(fragile, 5, player, EquipmentSlot.MAINHAND);
			helper.assertTrue(fragile.getDamageValue() == (rolling ? 0 : 5),
					"a durability charge on a " + state + " pickaxe cost " + fragile.getDamageValue());

			// Damage to the wearer: Featherweight takes some of a fall.
			ItemStack boots = gear(helper, ToolType.BOOTS, rolling, "featherweight");
			float fall = TraitDispatch.wearerHurt(boots, player, player.damageSources().fall(), 10.0f);
			helper.assertTrue((fall < 10.0f) != rolling, "a fall in " + state + " boots: Featherweight "
					+ (rolling ? "must not" : "should") + " soften it, the wearer takes " + fall + " of 10");

			// Damage to the worn piece: Unbreaking rolls for each point. All 100 points
			// getting through live armor is a 1 in several billion chance.
			ItemStack chestplate = gear(helper, ToolType.CHESTPLATE, rolling, "unbreaking");
			float charged = TraitDispatch.armorDurability(chestplate, player, 100.0f);
			helper.assertTrue((charged < 100.0f) != rolling, "a hit on a " + state + " chestplate: Unbreaking "
					+ (rolling ? "must not" : "should") + " roll, the piece is charged " + charged + " of 100");
		}

		helper.succeed();
	}

	/**
	 * Trait dispatch saves a trait whose hook changed what it stores, and writes nothing
	 * for one that did not. A write to a held stack resets the block its holder is
	 * mining, and rewriting an untouched trait would move it off a legacy key it still
	 * reads. Traits never save themselves.
	 */
	public static void traitDispatchSavesOnlyChangedTraits(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.SWORD));
		LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));

		// Dexterous remembers when it last hit.
		ItemStack sword = gear(helper, ToolType.SWORD, false, "combo");
		TraitDispatch.hit(sword, zombie, player);
		long lastHit = storedTrait(sword, "combo").getLongOr(ModifierConstants.CHARGED, -1L);
		helper.assertTrue(lastHit == level.getGameTime(),
				"a hit should save the time Dexterous last struck, got " + lastHit);

		// A second hit in the same tick leaves that time as it is, so there is nothing to save.
		Object traitsAfterFirstHit = sword.get(ModDataComponents.TOOL_MODIFIER.get());
		TraitDispatch.hit(sword, zombie, player);
		helper.assertTrue(sword.get(ModDataComponents.TOOL_MODIFIER.get()) == traitsAfterFirstHit,
				"a hit that changed no trait's state must not rewrite the gear's traits");

		// Nemesis counts what its weapon kills.
		ItemStack nemesis = gear(helper, ToolType.SWORD, false, "nemesis");
		TraitDispatch.kill(nemesis, zombie, player);
		int kills = storedTrait(nemesis, "nemesis").getCompoundOrEmpty("killCounts").getIntOr("minecraft:zombie", 0);
		helper.assertTrue(kills == 1, "a kill should be saved on Nemesis, got " + kills);

		// A hold trait stores nothing new, tick after tick. This one sits on the gear
		// under the legacy level key, which a rewrite would replace.
		ItemStack pick = newTool(ToolType.PICKAXE);
		CompoundTag legacy = ModifierRegistry.getModifier("hasty").toNBT();
		legacy.remove(ModifierConstants.LEVEL);
		legacy.putInt(ModifierConstants.LEGACY_LEVEL, 2);
		GearTags.mutate(pick, Modifier.MODTAG, traits -> traits.put("hasty", legacy));
		Object traitsBeforeTicks = pick.get(ModDataComponents.TOOL_MODIFIER.get());
		player.removeEffect(MobEffects.HASTE);
		for (int tick = 0; tick < 3; tick++) {
			TraitDispatch.tick(pick, player);
		}
		MobEffectInstance haste = player.getEffect(MobEffects.HASTE);
		helper.assertTrue(haste != null && haste.getAmplifier() == 2,
				"Hasty should have run at the level its legacy key holds");
		helper.assertTrue(pick.get(ModDataComponents.TOOL_MODIFIER.get()) == traitsBeforeTicks,
				"ticking a hold trait must not write to the gear");
		helper.assertTrue(storedTrait(pick, "hasty").equals(legacy),
				"an untouched trait should keep its legacy key, got " + storedTrait(pick, "hasty"));

		helper.succeed();
	}

	/**
	 * A trait switched off in the config stays written on the gear but stops being one
	 * of its traits: {@code getModifiers} is what every trait dispatch reads.
	 */
	public static void disabledTraitIsFiltered(GameTestHelper helper) {
		ItemStack armor = newArmor(ToolType.CHESTPLATE, "thorny");
		helper.assertTrue(LootUtils.getModifiers(armor).size() == 1 && LootUtils.hasEnabledModifier(armor, "thorny"),
				"an enabled trait should be one of the gear's traits, got " + LootUtils.getModifiers(armor));

		try (Config.Substitution off = Config.DISABLED_TRAITS.substitute(List.of("thorny"))) {
			helper.assertTrue(LootUtils.getModifiers(armor).isEmpty(),
					"a disabled trait should be filtered out, got " + LootUtils.getModifiers(armor));
			helper.assertTrue(!LootUtils.hasEnabledModifier(armor, "thorny"),
					"a disabled trait should not count as enabled on the gear");
			helper.assertTrue(LootUtils.hasRawTrait(armor, "thorny"),
					"a disabled trait should still be written on the gear, so it can be removed");
		}

		helper.assertTrue(LootUtils.getModifiers(armor).size() == 1,
				"the trait should be back once the toggle is, got " + LootUtils.getModifiers(armor));

		helper.succeed();
	}

	/**
	 * A client connected to a server goes by that server's trait toggles, in the gear's
	 * traits, its tooltip and what recipe viewers list, whichever of the two has the trait off; and by its own
	 * again once it leaves. The server's toggles take the trip through a packet buffer.
	 *
	 * <p>Both sides are played by this one JVM, a side at a time, inside one tick.
	 */
	public static void clientFollowsServerToggles(GameTestHelper helper) {
		ItemStack armor = newArmor(ToolType.CHESTPLATE, "thorny");
		TraitAdditionRecipe thorny = traitRecipe(helper, "thorny");

		for (boolean onServer : new boolean[] { true, false }) {
			ServerTraitToggles sent;
			try (Config.Substitution server = Config.DISABLED_TRAITS.substitute(onServer ? List.of() : List.of("thorny"))) {
				sent = new ServerTraitToggles(Config.disabledTraits());
			}
			FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
			ServerTraitToggles.CODEC.encode(wire, sent);

			try (Config.Substitution client = Config.DISABLED_TRAITS.substitute(onServer ? List.of("thorny") : List.of())) {
				assertShowsThorny(helper, armor, !onServer, "before joining");
				TraitToggleSync.onReceived(ServerTraitToggles.CODEC.decode(wire));
				assertShowsThorny(helper, armor, onServer, "connected to a server with the trait " + (onServer ? "on" : "off"));
				helper.assertTrue(TraitRecipeExample.of(thorny).stream().anyMatch(TraitRecipeExample::adds) == onServer,
						"recipe viewers should list adding a trait exactly when the server has it on");
				TraitToggleSync.onClientConnectionChange();
				assertShowsThorny(helper, armor, !onServer, "after leaving");
			} finally {
				Config.dropServerToggles();
			}
		}

		helper.succeed();
	}

	private static void assertShowsThorny(GameTestHelper helper, ItemStack armor, boolean expected, String when) {
		String name = ModifierRegistry.getModifier("thorny").name();
		boolean inTooltip = armor.getTooltipLines(Item.TooltipContext.of(helper.getLevel()), null, TooltipFlag.NORMAL)
				.stream().anyMatch(line -> line.getString().contains(name));
		helper.assertTrue(inTooltip == expected, "the tooltip should " + (expected ? "" : "not ") + "list Thorny " + when);
		helper.assertTrue(LootUtils.hasEnabledModifier(armor, "thorny") == expected,
				"Thorny should " + (expected ? "" : "not ") + "count as enabled " + when);
	}

	/**
	 * Each Chaotic grant rolls a seed of its own. The registry holds one Chaotic, and
	 * every grant - case roll, level-up roll, command, smithing table - ends in
	 * TraitGrant writing that one onto the gear. So the seed it picked for itself at
	 * start-up went onto every Chaotic tool granted until the server restarted, and they
	 * all swung in step.
	 */
	public static void chaoticGrantsRollOwnSeeds(GameTestHelper helper) {
		Modifier chaotic = ModifierRegistry.getModifier("chaotic");

		List<ItemStack> tools = List.of(newTool(ToolType.SWORD), newTool(ToolType.SWORD), newTool(ToolType.SWORD));
		tools.forEach(tool -> TraitGrant.force(tool, chaotic));
		List<CompoundTag> granted = tools.stream().map(tool -> storedTrait(tool, "chaotic")).toList();
		helper.assertTrue(granted.stream().distinct().count() == 3,
				"three chaotic grants should carry three seeds, got " + granted);

		// Only the grant rolls: a seed that is on the gear stays there through a rewrite.
		ItemStack tool = tools.get(0);
		LootUtils.updateModifier(tool, LootUtils.getModifiers(tool).get(0));
		helper.assertTrue(storedTrait(tool, "chaotic").equals(granted.get(0)),
				"rewriting chaotic on the gear should keep its seed, got " + storedTrait(tool, "chaotic") + " after "
						+ granted.get(0));

		helper.succeed();
	}

	/**
	 * Blinding and Heat Resistant have a single level: vanilla only asks whether Blindness
	 * and Fire Resistance are present and never reads their amplifier, so a second level
	 * would take the recipe's items again and change nothing. Poisonous and Healing are the
	 * controls - the same setup has to keep leveling a trait whose amplifier does count.
	 */
	public static void singleLevelEffectsStopAtLevelOne(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		for (Modifier trait : List.of(ModifierRegistry.getModifier("blinding"), ModifierRegistry.getModifier("fire_resistance"))) {
			ItemStack once = previewAdd(helper, player, newTool(gearFor(trait)), trait);
			helper.assertTrue(hasTrait(once, trait.tagName()), "fresh gear should still take " + trait.name());
			helper.assertTrue(previewAdd(helper, player, once, trait).isEmpty(),
					"gear that already has " + trait.name() + " should not preview a second level");

			// Gear that bought levels before the cap existed reads back at level I.
			var saved = trait.toNBT();
			saved.putInt(ModifierConstants.POWER, 3);
			Modifier restored = trait.fromNBT(saved);
			helper.assertTrue(restored.name().equals(trait.name()) && !restored.canLevel(),
					trait.name() + " saved at a higher level should read back at level I, got " + restored.name());
		}

		for (Modifier trait : List.of(ModifierRegistry.getModifier("poison"), ModifierRegistry.getModifier("regeneration"))) {
			ItemStack once = previewAdd(helper, player, newTool(gearFor(trait)), trait);
			helper.assertTrue(!previewAdd(helper, player, once, trait).isEmpty(),
					trait.name() + " should still preview its next level");
		}

		helper.succeed();
	}

	/** Hurt effects go on weapons, held effects on mining tools. */
	private static ToolType gearFor(Modifier trait) {
		return trait.forTool(ToolType.SWORD) ? ToolType.SWORD : ToolType.PICKAXE;
	}

	/** The smithing preview for adding the trait to this gear, paid with a full stack so the price does not matter. */
	private static ItemStack previewAdd(GameTestHelper helper, ServerPlayer player, ItemStack gear, Modifier trait) {
		ItemStack payment = new ItemStack(traitRecipe(helper, trait.tagName()).additionItem(), 64);
		return openSmithing(helper, player, new ItemStack(ModItems.MOD_ADD.get()), gear, payment)
				.getSlot(SmithingMenu.RESULT_SLOT).getItem().copy();
	}
}
