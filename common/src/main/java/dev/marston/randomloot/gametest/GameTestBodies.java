package dev.marston.randomloot.gametest;

import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import dev.marston.randomloot.Config;
import dev.marston.randomloot.GenWiki;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.advancements.TraitObtainedTrigger;
import dev.marston.randomloot.component.ModDataComponents;
import dev.marston.randomloot.items.ModItems;
import dev.marston.randomloot.loot.GearRoll;
import dev.marston.randomloot.loot.GearStats;
import dev.marston.randomloot.loot.GearTags;
import dev.marston.randomloot.loot.LootArmorItem;
import dev.marston.randomloot.loot.LootGearItem;
import dev.marston.randomloot.loot.LootItem;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.NameGenerator;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.TraitEligibility;
import dev.marston.randomloot.loot.TraitGrant;
import dev.marston.randomloot.loot.modifiers.ArmorDispatcher;
import dev.marston.randomloot.loot.modifiers.HolderWatch;
import dev.marston.randomloot.loot.modifiers.ChargeTracker;
import dev.marston.randomloot.loot.modifiers.Later;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierConstants;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import dev.marston.randomloot.loot.modifiers.TraitBlocks;
import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.TraitLoader;
import dev.marston.randomloot.loot.modifiers.effects.AttributeBoost;
import dev.marston.randomloot.network.ServerTraitToggles;
import dev.marston.randomloot.network.TraitToggleSync;
import dev.marston.randomloot.platform.GameHook;
import dev.marston.randomloot.platform.GameHooks;
import dev.marston.randomloot.recipes.TraitAdditionRecipe;
import dev.marston.randomloot.recipes.TraitRecipeExample;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.ParseContext;
import net.minecraft.commands.ServerPlayerSuggestionContext;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.stats.Stats;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.io.FileUtils;
import org.jetbrains.annotations.Nullable;

/**
 * Loader-neutral gametest bodies. Each one runs on both loaders once it has a row in
 * {@link GameTestTable}; a body without a row never runs (GameTestTableTest catches that).
 * Everything here uses only vanilla + common APIs.
 */
public final class GameTestBodies {

	private GameTestBodies() {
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

		try (Config.Substitution off = Config.traitToggle("critical").substitute(false)) {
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
		try (Config.Substitution off = Config.traitToggle("critical").substitute(false)) {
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

	/** A Grace (dirt_place) as gear from some other world might carry it, credited to a made-up forger. */
	private static Modifier graceOf(String forger) {
		CompoundTag stored = ModifierRegistry.getModifier("dirt_place").toNBT();
		stored.putString("name", forger + "'s Grace");
		return ModifierRegistry.loadModifier("dirt_place", stored);
	}

	/** DirtPlace's name in a world with this seed: its temperate forger's Grace. */
	private static String worldGrace(long seed) {
		// 0.5f is the temperate band DirtPlace asks for.
		return NameGenerator.forgerForWorld(seed, 0.5f) + "'s Grace";
	}

	/** The name of the trait as the gear carries it, level included, or "nothing". */
	private static String traitName(ItemStack gear, String tagName) {
		return LootUtils.getModifiers(gear).stream().filter(m -> m.tagName().equals(tagName)).map(Modifier::name)
				.findFirst().orElse("nothing");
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
	 * Unbreaking has one rule for tools and worn armor: it saves its share of every cost,
	 * and what is left of a point is the chance of a whole one. Armor used to get a single
	 * roll that cancelled the whole hit or none of it, so at Unbreaking's first level (20%)
	 * a 100-point hit cost the piece 0 or 100.
	 */
	public static void unbreakingRollsPerDurabilityPoint(GameTestHelper helper) {
		ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.SWORD));

		ItemStack axe = gear(helper, ToolType.AXE, false, "unbreaking");
		helper.assertTrue(axe.getMaxDamage() > 100, "the axe has to survive 100 points to be measured");
		TraitDispatch.spendDurability(axe, 100, player, EquipmentSlot.MAINHAND);
		helper.assertTrue(axe.getDamageValue() > 0 && axe.getDamageValue() < 100,
				"a tool should save a share of the points, spent " + axe.getDamageValue() + " of 100");

		ItemStack chestplate = newArmor(ToolType.CHESTPLATE, "unbreaking");
		float charged = TraitDispatch.armorDurability(chestplate, player, 100.0f);
		helper.assertTrue(charged > 0.0f && charged < 100.0f,
				"worn armor should save a share of the points, charged " + charged + " of 100");

		// A piece without the trait is charged exactly what vanilla asked for.
		helper.assertTrue(TraitDispatch.armorDurability(newArmor(ToolType.CHESTPLATE), player, 2.5f) == 2.5f,
				"armor without Unbreaking should be charged the hit as it came");

		helper.succeed();
	}

	/** Gear of the given type at goodness 4 with the given traits, put into its reveal roll if asked. */
	private static ItemStack gear(GameTestHelper helper, ToolType type, boolean rolling, String... traits) {
		ItemStack gear = type.isArmor() ? newArmor(type, traits) : newTool(type, traits);
		LootUtils.setStats(gear, 4.0f);
		if (rolling) {
			LootUtils.startRoll(gear, helper.getLevel().getGameTime() + LootUtils.ROLL_TICKS);
		}
		return gear;
	}

	/** What the gear stores for a trait. */
	/** Catches a cod, breeds two cows and buys an emerald, as far as the game's own bookkeeping goes. */
	private static void doDeeds(GameTestHelper helper, ServerPlayer player) {
		CriteriaTriggers.FISHING_ROD_HOOKED.trigger(player, new ItemStack(Items.FISHING_ROD),
				new FishingHook(player, helper.getLevel(), 0, 0), List.of(new ItemStack(Items.COD)));
		Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
		CriteriaTriggers.BRED_ANIMALS.trigger(player, cow, cow, null);
		CriteriaTriggers.TRADE.trigger(player, helper.spawn(EntityTypes.VILLAGER, new BlockPos(1, 2, 1)),
				new ItemStack(Items.EMERALD, 2));
	}

	private static CompoundTag storedTrait(ItemStack gear, String tagName) {
		return GearTags.read(gear, Modifier.MODTAG).getCompoundOrEmpty(tagName);
	}

	/**
	 * Stamping makes the item the gear roll decided on, and nothing reads differently
	 * off the stack: a tool and an armor piece, checked field by field through the
	 * accessors the rest of the mod uses. The vanilla components that derive from those
	 * fields are built once, at the end, so they have to match what a refresh would give.
	 */
	public static void stampWritesWhatTheGearRollDecided(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		GearRoll.Scene scene = new GearRoll.Scene(new GearRoll.Place("minecraft:jungle", 0.95f, "minecraft:the_nether"),
				level.getSeed(), false, new GearRoll.Owner("11111111-2222-3333-4444-555555555555", "Tester"));

		for (ToolType type : new ToolType[] { ToolType.SWORD, ToolType.CHESTPLATE }) {
			// Goodness 6 earns three trait picks.
			GearRoll.Rolled rolled = GearRoll.ofType(type, 6.0f, scene, RandomSource.create(type.ordinal()));
			ItemStack gear = LootUtils.stamp(rolled);

			helper.assertTrue(gear.is(type.isArmor() ? ModItems.ARMOR.get() : ModItems.TOOL.get()),
					type + " should be stamped onto the " + (type.isArmor() ? "armor" : "tool") + " item");
			helper.assertTrue(LootUtils.getToolType(gear) == type && LootUtils.getStats(gear) == 6.0f,
					type + " should carry its type and goodness");
			helper.assertTrue(LootUtils.getBiomeKey(gear).equals("minecraft:jungle")
							&& LootUtils.getBiomeTemperature(gear) == 0.95f
							&& LootUtils.getDimension(gear).equals("minecraft:the_nether"),
					type + " should carry where it was made");
			helper.assertTrue(LootUtils.getOwnerUUID(gear).equals("11111111-2222-3333-4444-555555555555")
					&& LootUtils.getOwnerName(gear).equals("Tester"), type + " should carry who opened it");
			helper.assertTrue(LootUtils.getTextureIndex(gear) == rolled.texture(), type + " should carry its look");
			helper.assertTrue(LootUtils.getItemLore(gear).equals(rolled.lore()), type + " should carry its lore");

			Component name = gear.get(DataComponents.CUSTOM_NAME);
			helper.assertTrue(name != null && name.getString().equals(rolled.name())
							&& name.getStyle().getColor().serialize().equalsIgnoreCase(rolled.nameColor()),
					type + " should be named " + rolled.name() + " in " + rolled.nameColor() + ", got " + name);

			helper.assertTrue(!rolled.traits().isEmpty() && GearTags.read(gear, Modifier.MODTAG).equals(rolled.traits()),
					type + " should store the traits exactly as rolled, got " + GearTags.read(gear, Modifier.MODTAG));
			helper.assertFalse(GearTags.has(gear, GearTags.XP), type + " should start with no XP written");

			helper.assertTrue((gear.get(DataComponents.EQUIPPABLE) != null) == type.isArmor(),
					"only armor should be equippable, " + type);
			LootGearItem item = (LootGearItem) gear.getItem();
			helper.assertTrue(!heldAttributes(gear).modifiers().isEmpty()
							&& heldAttributes(gear).equals(item.buildAttributeModifiers(gear)),
					type + " should be stamped with the attributes its stats and traits give");
			helper.assertTrue(gear.getMaxDamage() == LootGearItem.computeMaxDamage(gear),
					type + " should be stamped with its own durability");
		}

		// A player's case, through the entry point the case item uses: the scene is read
		// off the world, so the lore credits this world's forger for the biome's band.
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		ItemStack opened = LootUtils.openCase(player);
		helper.assertTrue(LootUtils.getStats(opened) == GearStats.goodnessForCases(0, Config.GOODNESS.get()),
				"a first case should roll first-case goodness, got " + LootUtils.getStats(opened));
		helper.assertTrue(LootUtils.getOwnerUUID(opened).equals(player.getStringUUID()),
				"an opened case should record its opener");
		String forger = NameGenerator.forgerForWorld(level.getSeed(), LootUtils.getBiomeTemperature(opened));
		helper.assertTrue(LootUtils.getItemLore(opened).endsWith(", forged by " + forger + "."),
				"an opened case should credit this world's forger, " + forger + ", got "
						+ LootUtils.getItemLore(opened));

		helper.succeed();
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
	 * Case-opened gear starts in the rolling state - no name, no worn-armor component,
	 * no attributes - and reveals all three once the roll's game time elapses. The
	 * production inventoryTick entry point is driven manually because gametest mock
	 * players don't reliably tick their inventories.
	 */
	public static void caseRollReveal(GameTestHelper helper) {
		ServerPlayer player = survivalPlayerHolding(helper, new ItemStack(ModItems.CASE.get()));

		player.gameMode.useItem(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);

		ItemStack held = player.getMainHandItem();
		helper.assertTrue(LootUtils.isRolling(held), "freshly opened gear should be rolling");
		assertRolling(helper, held);
		helper.assertTrue(LootUtils.getRollEnd(held) == helper.getLevel().getGameTime() + LootUtils.ROLL_TICKS,
				"the roll should end ROLL_TICKS after opening");

		helper.onEachTick(() -> {
			ItemStack inHand = player.getMainHandItem();
			if (LootUtils.isRolling(inHand)) {
				inHand.inventoryTick(helper.getLevel(), player, EquipmentSlot.MAINHAND);
			}
		});

		helper.succeedWhen(() -> assertRevealed(helper, player.getMainHandItem()));
	}

	/** Both item implementations reveal through their production inventoryTick lifecycle. */
	public static void deterministicRollLifecycles(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		ItemStack sword = LootUtils.buildTool(player, helper.getLevel(), player.blockPosition(),
				ToolType.SWORD, 4.0f);
		ItemStack chestplate = LootUtils.buildTool(player, helper.getLevel(), player.blockPosition(),
				ToolType.CHESTPLATE, 4.0f);

		helper.assertTrue(sword.get(DataComponents.CUSTOM_NAME) != null,
				"the deterministic tool fixture should start named");
		helper.assertTrue(chestplate.get(DataComponents.CUSTOM_NAME) != null,
				"the deterministic armor fixture should start named");

		long revealTime = helper.getLevel().getGameTime() + 5;
		LootUtils.startRoll(sword, revealTime);
		LootUtils.startRoll(chestplate, revealTime);
		player.setItemInHand(InteractionHand.MAIN_HAND, sword);
		player.setItemInHand(InteractionHand.OFF_HAND, chestplate);

		assertRolling(helper, sword);
		assertRolling(helper, chestplate);

		helper.onEachTick(() -> {
			sword.inventoryTick(helper.getLevel(), player, EquipmentSlot.MAINHAND);
			chestplate.inventoryTick(helper.getLevel(), player, EquipmentSlot.OFFHAND);
		});

		helper.succeedWhen(() -> {
			assertRevealed(helper, sword);
			assertRevealed(helper, chestplate);
		});
	}

	/** Gear in its reveal roll hides its name, is not equippable and grants no attributes. */
	private static void assertRolling(GameTestHelper helper, ItemStack gear) {
		ToolType type = LootUtils.getToolType(gear);
		helper.assertTrue(gear.get(DataComponents.CUSTOM_NAME) == null, "rolling " + type + " should hide its name");
		helper.assertTrue(gear.get(DataComponents.EQUIPPABLE) == null, "rolling " + type + " should not be equippable");
		helper.assertTrue(heldAttributes(gear).modifiers().isEmpty(), "rolling " + type + " should grant no attributes");
	}

	/** Revealed gear has finished its roll and has its name, attributes and (armor) equippable back. */
	private static void assertRevealed(GameTestHelper helper, ItemStack gear) {
		ToolType type = LootUtils.getToolType(gear);
		helper.assertFalse(LootUtils.isRolling(gear), type + " roll should finish through inventoryTick");
		helper.assertTrue(gear.get(DataComponents.CUSTOM_NAME) != null, "revealed " + type + " should restore its name");
		helper.assertTrue(!type.isArmor() || gear.get(DataComponents.EQUIPPABLE) != null,
				"revealed " + type + " should restore its equippable component");
		helper.assertFalse(heldAttributes(gear).modifiers().isEmpty(),
				"revealed " + type + " should restore attributes");
	}

	/** Attributes live in the vanilla component now, refreshed by LootUtils.refreshDerivedComponents. */
	public static ItemAttributeModifiers heldAttributes(ItemStack stack) {
		return stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
	}

	/**
	 * Building an armor piece wires up the per-stack EQUIPPABLE component (slot + worn
	 * texture asset) and produces positive defense and durability.
	 */
	public static void armorComponents(GameTestHelper helper) {
		ItemStack helmet = new ItemStack(ModItems.ARMOR.get());
		LootUtils.setStats(helmet, 4.0f);
		LootUtils.setToolType(helmet, ToolType.HELMET);
		LootUtils.setTexture(helmet, 3);

		Equippable equippable = helmet.get(DataComponents.EQUIPPABLE);
		helper.assertTrue(equippable != null, "armor should carry an EQUIPPABLE component after setTexture");
		helper.assertTrue(equippable.slot() == EquipmentSlot.HEAD, "helmet should equip in the head slot");
		helper.assertTrue(equippable.assetId().isPresent()
						&& equippable.assetId().get().identifier().toString().equals("randomloot:set4"),
				"texture index 3 should map to equipment asset randomloot:set4");

		helper.assertTrue(LootArmorItem.getDefense(helmet, ToolType.HELMET) > 0f,
				"helmet should have positive defense");
		helper.assertTrue(helmet.getMaxDamage() > 0, "helmet should have positive durability");

		// Texture cycling wraps within the armor set count and keeps the asset in sync.
		LootUtils.addTexture(helmet, LootUtils.ARMOR_SET_COUNT - 3);
		Equippable wrapped = helmet.get(DataComponents.EQUIPPABLE);
		helper.assertTrue(wrapped != null && wrapped.assetId().isPresent()
						&& wrapped.assetId().get().identifier().toString().equals("randomloot:set1"),
				"texture cycling should wrap back to equipment asset randomloot:set1");

		helper.succeed();
	}

	/**
	 * Thorny reflects a share of the damage its wearer took, for a player and for a mob.
	 *
	 * <p>Two Fabric regressions live here. The armor-trait hook was once a mixin into
	 * LivingEntity.actuallyHurt, which Player re-implements, so Thorny (and every
	 * the wearer-hurt hook) silently did nothing for players while the zombie-based tests
	 * passed. Later it wrapped the actuallyHurt call, which handed the traits the hit
	 * before armor where NeoForge's LivingDamageEvent.Pre hands them the damage after it:
	 * for the hit below Thorny reflected 7.5 on Fabric and 3.0 on NeoForge.
	 */
	public static void thornyReflectsForPlayer(GameTestHelper helper) {
		// A player attacker: mob damage scales with difficulty and zeroes out on the
		// gametest server's Peaceful setting before it ever reaches the armor hooks.
		// PvP (a game rule in 26.x) is off by default and gates ServerPlayer.hurtServer.
		enablePvp(helper);
		ServerPlayer player = mockVulnerablePlayer(helper);
		ServerPlayer attacker = mockVulnerablePlayer(helper);
		assertThornyReflectsDamageTaken(helper, player, attacker, player.damageSources().playerAttack(attacker));

		// The mob wearer is a witch. She shrugs off 85% of magic in her own override of
		// the last reduction, so she also tells "after the reductions" from "inside the
		// shared one": a hook on LivingEntity.getDamageAfterMagicAbsorb itself runs before
		// her share comes off.
		LivingEntity witch = helper.spawn(EntityTypes.WITCH, new BlockPos(1, 2, 1));
		// The attacker is a mob too, for the Peaceful reason again: a mob's thorns would
		// scale to nothing against a player. Its own 2 armor would shave the reflected hit.
		LivingEntity witchAttacker = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		witchAttacker.getAttribute(Attributes.ARMOR).setBaseValue(0.0);
		assertThornyReflectsDamageTaken(helper, witch, witchAttacker,
				witch.damageSources().indirectMagic(witchAttacker, witchAttacker));

		helper.succeed();
	}

	/** Hits a maxed-Thorny wearer who mitigates most of it and checks what comes back at the attacker. */
	private static void assertThornyReflectsDamageTaken(GameTestHelper helper, LivingEntity wearer,
			LivingEntity attacker, DamageSource source) {
		wearer.setItemSlot(EquipmentSlot.CHEST, maxed(newArmor(ToolType.CHESTPLATE), "thorny"));
		// Full diamond's worth of armor, so the hit before and after it are far apart.
		wearer.getAttribute(Attributes.ARMOR).setBaseValue(20.0);

		float hit = 10.0f;
		// Maxed Thorny: 15% at level 0 and 15% more for each of its 4 levels.
		float share = 0.75f;
		float wearerHealth = wearer.getHealth();
		float attackerHealth = attacker.getHealth();
		helper.hurt(wearer, source, hit);

		float taken = wearerHealth - wearer.getHealth();
		float reflected = attackerHealth - attacker.getHealth();
		String who = wearer.getType().getDescriptionId();

		helper.assertTrue(taken > 0.0f && taken < hit * 0.6f,
				who + ": a large part of the hit should be mitigated, took " + taken + " of " + hit);
		helper.assertTrue(Math.abs(reflected - taken * share) < 0.01f,
				who + ": thorny should reflect " + share + " of the " + taken + " the wearer took (" + taken * share
						+ "), not of the " + hit + " dealt (" + hit * share + "); reflected " + reflected);
	}

	/**
	 * A mock player that can actually be hurt: survival-ish abilities, and its
	 * fake connection acknowledged as loaded - ServerPlayer.isInvulnerableTo
	 * returns true until hasClientLoaded(), which a mock connection never
	 * reaches on its own.
	 */
	private static ServerPlayer mockVulnerablePlayer(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.getAbilities().instabuild = false;
		player.getAbilities().invulnerable = false;
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		return player;
	}

	/** A fresh Random Tool of the given type, carrying the given traits. */
	private static ItemStack newTool(ToolType type, String... traits) {
		ItemStack tool = new ItemStack(ModItems.TOOL.get());
		LootUtils.setToolType(tool, type);
		return withTraits(tool, traits);
	}

	/** A fresh Random Armor piece of the given type (first texture set), carrying the given traits. */
	private static ItemStack newArmor(ToolType type, String... traits) {
		ItemStack piece = new ItemStack(ModItems.ARMOR.get());
		LootUtils.setToolType(piece, type);
		LootUtils.setTexture(piece, 0);
		return withTraits(piece, traits);
	}

	/** Forces each trait onto the gear, past the gate, and returns the gear. */
	private static ItemStack withTraits(ItemStack gear, String... traits) {
		for (String trait : traits) {
			TraitGrant.force(gear, ModifierRegistry.getModifier(trait));
		}
		return gear;
	}

	/** PvP (a game rule in 26.x) is off by default and gates ServerPlayer.hurtServer. */
	private static void enablePvp(GameTestHelper helper) {
		helper.getLevel().getGameRules().set(GameRules.PVP, true, helper.getLevel().getServer());
	}

	/** The gear with the given trait leveled to its max. */
	private static ItemStack maxed(ItemStack gear, String trait) {
		Modifier mod = ModifierRegistry.getModifier(trait);
		// First add lands at the base level; every repeat levels it up until maxed.
		for (int i = 0; i < 16; i++) {
			TraitGrant.force(gear, mod);
		}
		return gear;
	}

	/** Hurts the wearer once with full effect: no i-frames, health reset so they never die. */
	private static void freshHit(GameTestHelper helper, ServerPlayer wearer, DamageSource source, float damage) {
		wearer.setHealth(wearer.getMaxHealth());
		wearer.damageCooldownTime = 0;
		helper.hurt(wearer, source, damage);
	}

	/**
	 * Items from before the multiloader port have no ATTRIBUTE_MODIFIERS /
	 * MAX_DAMAGE component patch (attributes were dynamic NeoForge item-method
	 * overrides); inventoryTick must stamp them on first contact.
	 */
	public static void migrationRestoresDerivedComponents(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		// Build an "old" item through GearTags.write, the raw layer that skips the
		// derived-component refresh GearTags.mutate performs.
		ItemStack tool = new ItemStack(ModItems.TOOL.get());
		var info = GearTags.read(tool, GearTags.INFO);
		info.putString("type", ToolType.SWORD.name());
		GearTags.write(tool, GearTags.INFO, info);
		var stats = GearTags.read(tool, GearTags.STATS);
		stats.putFloat("goodness", 5.0f);
		GearTags.write(tool, GearTags.STATS, stats);

		helper.assertTrue(heldAttributes(tool).modifiers().isEmpty(),
				"pre-migration item should have no stamped attributes");

		tool.getItem().inventoryTick(tool, helper.getLevel(), player, EquipmentSlot.MAINHAND);

		helper.assertFalse(heldAttributes(tool).modifiers().isEmpty(),
				"inventoryTick should stamp attributes onto a pre-component item");
		helper.assertTrue(tool.getMaxDamage() == LootItem.computeMaxDamage(tool),
				"inventoryTick should stamp the stats-derived max damage, got " + tool.getMaxDamage());

		helper.succeed();
	}

	/** Featherweight (maxed = 100%) cancels fall damage for a player wearer. */
	public static void featherweightSoftensFallDamage(GameTestHelper helper) {
		ServerPlayer traited = mockVulnerablePlayer(helper);
		traited.setItemSlot(EquipmentSlot.FEET, maxed(newArmor(ToolType.BOOTS), "featherweight"));

		ServerPlayer plain = mockVulnerablePlayer(helper);
		ItemStack plainBoots = newArmor(ToolType.BOOTS);
		plain.setItemSlot(EquipmentSlot.FEET, plainBoots);

		freshHit(helper, plain, plain.damageSources().fall(), 6.0f);
		helper.assertTrue(plain.getHealth() < plain.getMaxHealth(),
				"control wearer should take fall damage");

		freshHit(helper, traited, traited.damageSources().fall(), 6.0f);
		helper.assertTrue(traited.getHealth() == traited.getMaxHealth(),
				"maxed featherweight should cancel fall damage, health " + traited.getHealth());

		helper.succeed();
	}

	/** Adrenaline grants a speed burst when the wearer is hit. */
	public static void adrenalineGrantsSpeed(GameTestHelper helper) {
		ServerPlayer player = mockVulnerablePlayer(helper);
		ItemStack chest = newArmor(ToolType.CHESTPLATE, "adrenaline");
		player.setItemSlot(EquipmentSlot.CHEST, chest);

		helper.assertFalse(player.hasEffect(MobEffects.SPEED), "no speed before the hit");
		freshHit(helper, player, player.damageSources().generic(), 4.0f);
		helper.assertTrue(player.hasEffect(MobEffects.SPEED), "adrenaline should grant speed on hit");

		helper.succeed();
	}

	/** Bulwark (maxed = 50% chance to halve a hit) measurably reduces damage over many hits. */
	public static void bulwarkBlocksSomeHits(GameTestHelper helper) {
		ServerPlayer player = mockVulnerablePlayer(helper);
		player.setItemSlot(EquipmentSlot.CHEST, maxed(newArmor(ToolType.CHESTPLATE), "bulwark"));

		int hits = 60;
		float perHit = 4.0f;
		float taken = 0.0f;
		for (int i = 0; i < hits; i++) {
			freshHit(helper, player, player.damageSources().generic(), perHit);
			taken += player.getMaxHealth() - player.getHealth();
		}

		// Expected factor 0.75 of raw damage; 0.92 leaves ~4 sigma of headroom, and
		// the floor catches a hook that suddenly zeroes everything.
		helper.assertTrue(taken < hits * perHit * 0.92f,
				"maxed bulwark should halve ~50% of hits, took " + taken + "/" + hits * perHit);
		helper.assertTrue(taken > hits * perHit * 0.4f,
				"bulwark should not block more than half of all damage, took " + taken);

		helper.succeed();
	}

	/** Unbreaking (maxed = 100%) skips all armor durability loss from soaked hits. */
	public static void unbreakingSkipsArmorDurability(GameTestHelper helper) {
		enablePvp(helper);
		ServerPlayer attacker = mockVulnerablePlayer(helper);

		// Control: plain armor must lose durability on this path, or the assert below is vacuous.
		ServerPlayer plain = mockVulnerablePlayer(helper);
		ItemStack plainChest = newArmor(ToolType.CHESTPLATE);
		plain.setItemSlot(EquipmentSlot.CHEST, plainChest);
		for (int i = 0; i < 5; i++) {
			freshHit(helper, plain, plain.damageSources().playerAttack(attacker), 8.0f);
		}
		helper.assertTrue(plain.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() > 0,
				"control armor should lose durability from soaked hits");

		ServerPlayer player = mockVulnerablePlayer(helper);
		player.setItemSlot(EquipmentSlot.CHEST, maxed(newArmor(ToolType.CHESTPLATE), "unbreaking"));
		for (int i = 0; i < 5; i++) {
			freshHit(helper, player, player.damageSources().playerAttack(attacker), 8.0f);
		}
		helper.assertTrue(player.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() == 0,
				"maxed unbreaking should skip all armor durability loss, lost "
						+ player.getItemBySlot(EquipmentSlot.CHEST).getDamageValue());

		helper.succeed();
	}

	/** Soulbound gives its original owner a mining speed bonus (break-speed hook on both loaders). */
	public static void soulboundOwnerMinesFaster(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		ItemStack pick = newTool(ToolType.PICKAXE, "soulbound");
		LootUtils.setOwnerUUID(pick, player.getStringUUID());
		player.setItemInHand(InteractionHand.MAIN_HAND, pick);

		float owned = player.getDestroySpeed(Blocks.STONE.defaultBlockState());

		LootUtils.setOwnerUUID(pick, "00000000-0000-0000-0000-000000000000");
		float unowned = player.getDestroySpeed(Blocks.STONE.defaultBlockState());

		helper.assertTrue(Math.abs(owned - unowned * 1.15f) < 0.001f,
				"soulbound should mine 1.15 times as fast for its owner: owned=" + owned + " unowned=" + unowned);

		helper.succeed();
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

	private static boolean tableOffers(ItemStack stack, Holder<Enchantment> wanted, Holder<Enchantment> other) {
		return EnchantmentHelper
				.getAvailableEnchantmentResults(30, stack, Stream.of(wanted, other)).stream()
				.anyMatch(instance -> instance.enchantment() == wanted);
	}

	/** A Random Axe strips logs (preserving the axis), scrapes and un-waxes copper. */
	public static void axeToolActions(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		ItemStack axe = newTool(ToolType.AXE);
		player.setItemInHand(InteractionHand.MAIN_HAND, axe);

		BlockPos logPos = new BlockPos(1, 1, 1);
		helper.setBlock(logPos, Blocks.OAK_LOG.defaultBlockState()
				.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
		useOnBlock(helper, player, logPos);
		helper.assertBlockPresent(Blocks.STRIPPED_OAK_LOG, logPos);
		helper.assertTrue(helper.getBlockState(logPos)
						.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.X,
				"stripping should preserve the log's axis");

		BlockPos copperPos = new BlockPos(2, 1, 1);
		helper.setBlock(copperPos, Blocks.COPPER_BLOCK.weathering().oxidized());
		useOnBlock(helper, player, copperPos);
		helper.assertBlockPresent(Blocks.COPPER_BLOCK.weathering().weathered(), copperPos);

		BlockPos waxedPos = new BlockPos(3, 1, 1);
		helper.setBlock(waxedPos, Blocks.COPPER_BLOCK.waxed().unaffected());
		useOnBlock(helper, player, waxedPos);
		helper.assertBlockPresent(Blocks.COPPER_BLOCK.weathering().unaffected(), waxedPos);

		helper.succeed();
	}

	/** A Random Shovel flattens grass into dirt path. */
	public static void shovelFlattens(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		ItemStack shovel = newTool(ToolType.SHOVEL);
		player.setItemInHand(InteractionHand.MAIN_HAND, shovel);

		BlockPos grassPos = new BlockPos(1, 1, 1);
		helper.setBlock(grassPos, Blocks.GRASS_BLOCK);
		useOnBlock(helper, player, grassPos);
		helper.assertBlockPresent(Blocks.DIRT_PATH, grassPos);

		helper.succeed();
	}

	private static void useOnBlock(GameTestHelper helper, ServerPlayer player, BlockPos relative) {
		BlockPos absolute = helper.absolutePos(relative);
		var hit = new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false);
		player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(),
				InteractionHand.MAIN_HAND, hit);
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

	/** What an anvil offers for the two inputs. */
	private static ItemStack anvilResult(GameTestHelper helper, ServerPlayer player, ItemStack left, ItemStack right) {
		var menu = new AnvilMenu(1, player.getInventory(),
				ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(BlockPos.ZERO)));
		menu.getSlot(0).set(left);
		menu.getSlot(1).set(right);
		menu.createResult();
		return menu.getSlot(2).getItem();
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

	/** The vanilla loot table at the path, which has to exist. */
	private static LootTable lootTable(GameTestHelper helper, String path) {
		LootTable table = helper.getLevel().getServer().reloadableRegistries()
				.getLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.withDefaultNamespace(path)));
		helper.assertTrue(table != LootTable.EMPTY, path + " loot table should exist");
		return table;
	}

	/** Worn Random Armor gains XP when its wearer takes damage (the armor leveling path). */
	public static void armorXpOnDamage(GameTestHelper helper) {
		ItemStack chest = newArmor(ToolType.CHESTPLATE);

		LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		zombie.setItemSlot(EquipmentSlot.CHEST, chest);

		helper.hurt(zombie, zombie.damageSources().generic(), 6.0f);

		ItemStack worn = zombie.getItemBySlot(EquipmentSlot.CHEST);
		helper.assertTrue(LootUtils.getXP(worn) > 0 || LootUtils.getLevel(worn) > 0,
				"worn armor should gain XP from its wearer taking damage");

		helper.succeed();
	}

	/**
	 * Armor earns XP for the damage its wearer actually takes, the same on both loaders.
	 * The DAMAGE_POST hook hands over the hit as it stands after a shield, armor and the
	 * wearer-hurt traits, and it comes for a killing hit too.
	 *
	 * <p>Fabric used to hand over the hit as dealt, never a killing one, and its shim
	 * dropped any hit a shield blocked part of. What Fabric gave then is noted on each case
	 * where it differed.
	 */
	public static void armorXpPerHit(GameTestHelper helper) {
		enablePvp(helper);
		ServerPlayer attacker = mockVulnerablePlayer(helper);

		// Generic damage skips armor: 10 dealt, 10 taken.
		ServerPlayer plain = chestplateWearer(helper, attacker, 0.0);
		assertArmorXpFromHit(helper, "an unmitigated hit", plain, EquipmentSlot.CHEST,
				plain.damageSources().generic(), 10.0f, 10.0f, 10);

		// 20 armor takes 10 down to 4. Fabric gave 10.
		ServerPlayer armored = chestplateWearer(helper, attacker, 20.0);
		assertArmorXpFromHit(helper, "a hit against 20 armor", armored, EquipmentSlot.CHEST,
				armored.damageSources().playerAttack(attacker), 10.0f, 4.0f, 4);

		// Half of 10 gets past the shield and 20 armor takes that down to 1.5. Fabric gave 0.
		ServerPlayer halfBlocker = chestplateWearer(helper, attacker, 20.0);
		raiseShield(helper, halfBlocker, 0.5f);
		assertArmorXpFromHit(helper, "a half-blocked hit", halfBlocker, EquipmentSlot.CHEST,
				halfBlocker.damageSources().playerAttack(attacker), 10.0f, 1.5f, 2);

		ServerPlayer blocker = chestplateWearer(helper, attacker, 20.0);
		raiseShield(helper, blocker, 1.0f);
		assertArmorXpFromHit(helper, "a fully blocked hit", blocker, EquipmentSlot.CHEST,
				blocker.damageSources().playerAttack(attacker), 10.0f, 0.0f, 0);

		// Maxed Featherweight cancels the fall; boots that soaked nothing learn nothing. Fabric gave 6.
		ServerPlayer faller = mockVulnerablePlayer(helper);
		faller.setItemSlot(EquipmentSlot.FEET, maxed(newArmor(ToolType.BOOTS), "featherweight"));
		assertArmorXpFromHit(helper, "a fall Featherweight cancels", faller, EquipmentSlot.FEET,
				faller.damageSources().fall(), 6.0f, 0.0f, 0);

		// A bigger hit inside the first one's invulnerability counts for the difference: 4,
		// then 10 that lands as 6. It is the other path through hurtServer to the hook.
		ServerPlayer twice = chestplateWearer(helper, attacker, 0.0);
		helper.hurt(twice, twice.damageSources().generic(), 4.0f);
		helper.hurt(twice, twice.damageSources().generic(), 10.0f);
		helper.assertTrue(twice.getMaxHealth() - twice.getHealth() == 10.0f,
				"hits for 4 then 10 in one invulnerability window should take 10 health, took "
						+ (twice.getMaxHealth() - twice.getHealth()));
		helper.assertTrue(LootUtils.getXP(twice.getItemBySlot(EquipmentSlot.CHEST)) == 10,
				"hits for 4 then 10 in one invulnerability window should earn 4 + 6 armor XP, earned "
						+ LootUtils.getXP(twice.getItemBySlot(EquipmentSlot.CHEST)));

		// A killing hit counts, capped at the wearer's 20 health. Fabric gave 0.
		LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		ItemStack zombieChest = newArmor(ToolType.CHESTPLATE);
		zombie.setItemSlot(EquipmentSlot.CHEST, zombieChest);
		helper.hurt(zombie, zombie.damageSources().generic(), 1000.0f);
		helper.assertTrue(zombie.isDeadOrDying(), "the zombie should die to a hit for 1000");
		helper.assertTrue(LootUtils.getLevel(zombieChest) == 0 && LootUtils.getXP(zombieChest) == 20,
				"a killing hit should earn the wearer's 20 max health in armor XP, got "
						+ LootUtils.getXP(zombieChest));

		helper.succeed();
	}

	/**
	 * A hurtable player in a fresh Random Armor chestplate with this much armor, standing
	 * two blocks down +z from the attacker's side and looking along +z at them, so a raised
	 * shield faces the attack.
	 */
	private static ServerPlayer chestplateWearer(GameTestHelper helper, ServerPlayer attacker, double armor) {
		ServerPlayer wearer = mockVulnerablePlayer(helper);
		wearer.setItemSlot(EquipmentSlot.CHEST, newArmor(ToolType.CHESTPLATE));
		wearer.getAttribute(Attributes.ARMOR).setBaseValue(armor);
		wearer.snapTo(attacker.getX(), attacker.getY(), attacker.getZ() - 2.0, 0.0f, 0.0f);
		wearer.setYHeadRot(0.0f);
		return wearer;
	}

	/**
	 * Raises a shield that blocks this share of a hit. It has no raise delay: a mock player
	 * is never ticked, so the vanilla quarter second would never pass.
	 */
	private static void raiseShield(GameTestHelper helper, ServerPlayer wearer, float share) {
		ItemStack shield = new ItemStack(Items.SHIELD);
		shield.set(DataComponents.BLOCKS_ATTACKS, new BlocksAttacks(0.0f, 1.0f,
				List.of(new BlocksAttacks.DamageReduction(90.0f, Optional.empty(), 0.0f, share)),
				BlocksAttacks.ItemDamageFunction.DEFAULT, Optional.empty(), Optional.empty(), Optional.empty()));
		wearer.setItemInHand(InteractionHand.OFF_HAND, shield);
		wearer.startUsingItem(InteractionHand.OFF_HAND);
		helper.assertTrue(wearer.isBlocking(), "the shield should be up");
	}

	/** Hits the wearer once at full health and checks what they took and what the worn piece earned from it. */
	private static void assertArmorXpFromHit(GameTestHelper helper, String what, ServerPlayer wearer,
			EquipmentSlot slot, DamageSource source, float dealt, float taken, int xp) {
		int xpBefore = LootUtils.getXP(wearer.getItemBySlot(slot));
		freshHit(helper, wearer, source, dealt);

		float lost = wearer.getMaxHealth() - wearer.getHealth();
		helper.assertTrue(Math.abs(lost - taken) < 0.001f,
				what + " for " + dealt + " should take " + taken + " health, took " + lost);
		ItemStack worn = wearer.getItemBySlot(slot);
		int earned = LootUtils.getXP(worn) - xpBefore;
		helper.assertTrue(LootUtils.getLevel(worn) == 0 && earned == xp,
				what + " for " + dealt + " (" + taken + " taken) should earn " + xp + " armor XP, earned " + earned);
	}

	/** The anvil's material-repair path accepts items from the armor_repair_materials tag. */
	public static void armorRepairable(GameTestHelper helper) {
		assertDiamondRepairsOnly(helper, ModItems.ARMOR.get(), "armor_repair_materials");
	}

	/** A survival player mines with Random Loot gear through the real server game-mode path. */
	public static void breakBlock(GameTestHelper helper) {
		ItemStack tool = newTool(ToolType.SHOVEL);
		ServerPlayer player = survivalPlayerHolding(helper, tool);
		BlockPos relative = new BlockPos(1, 1, 1);
		helper.setBlock(relative, Blocks.DIRT);

		BlockPos absolute = helper.absolutePos(relative);
		int damageBefore = tool.getDamageValue();
		int xpBefore = LootUtils.getXP(tool);

		boolean destroyed = player.gameMode.destroyBlock(absolute);

		helper.assertTrue(destroyed, "the server player game mode should destroy a harvestable block");
		helper.assertBlockNotPresent(Blocks.DIRT, relative);
		helper.assertTrue(LootUtils.getXP(tool) == xpBefore + 1,
				"a real mined block should award one tool XP");
		helper.assertTrue(tool.getDamageValue() == damageBefore + 1,
				"a real mined block should consume one durability");

		helper.succeed();
	}

	/**
	 * Kill traits fire through the LivingDeathEvent dispatcher. Hailey's Wrath spawns a
	 * bee and Nemesis records the kill on the tool's NBT. The regression was both traits
	 * checking victim health inside hurtEnemy, which never sees indirect kills and made
	 * Hailey's Wrath effectively dead.
	 */
	public static void killTraitHooks(GameTestHelper helper) {
		ItemStack tool = newTool(ToolType.SWORD, "haileys_wrath", "nemesis");
		ServerPlayer player = survivalPlayerHolding(helper, tool);
		int damageBefore = tool.getDamageValue();
		int xpBefore = LootUtils.getXP(tool);

		LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		zombie.setHealth(0.1f);
		player.attack(zombie);

		helper.assertTrue(zombie.isDeadOrDying(), "zombie should die to the player's attack");
		helper.assertTrue(LootUtils.getXP(tool) == xpBefore + 1,
				"a real weapon hit should award one tool XP");
		helper.assertTrue(tool.getDamageValue() == damageBefore + 1,
				"a real weapon hit should consume one durability");
		helper.assertEntityPresent(EntityTypes.BEE);

		int zombieKills = storedTrait(tool, "nemesis").getCompoundOrEmpty("killCounts").getIntOr("minecraft:zombie", 0);
		helper.assertTrue(zombieKills == 1, "nemesis should record the zombie kill, got " + zombieKills);
		assertAdvancementDone(helper, player, "beekeeper");

		helper.succeed();
	}

	/**
	 * Catalyst (cinnabar) slows the decay of beneficial effects and leaves harmful ones
	 * alone. Driving the held tool's inventoryTick many times without vanilla's per-tick
	 * decrement lets the beneficial duration climb past its start while the harmful one
	 * stays put -- exercising both the holder dispatch and beneficial-effect filter.
	 */
	public static void catalystExtendsEffects(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		player.addEffect(new MobEffectInstance(MobEffects.SPEED, 100, 0, false, false));
		player.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 0, false, false));

		ItemStack tool = newTool(ToolType.SWORD, "catalyst");
		player.setItemInHand(InteractionHand.MAIN_HAND, tool);

		for (int i = 0; i < 200; i++) {
			tool.inventoryTick(helper.getLevel(), player, EquipmentSlot.MAINHAND);
		}

		MobEffectInstance speed = player.getEffect(MobEffects.SPEED);
		MobEffectInstance poison = player.getEffect(MobEffects.POISON);
		helper.assertTrue(speed != null && speed.getDuration() > 100,
				"catalyst should extend the beneficial speed effect, got "
						+ (speed == null ? "none" : speed.getDuration()));
		helper.assertTrue(poison != null && poison.getDuration() == 100,
				"catalyst must not touch the harmful poison effect, got "
						+ (poison == null ? "none" : poison.getDuration()));

		helper.succeed();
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

	/** Stench (sulfur) afflicts hostile mobs inside its radius with Slowness and Weakness. */
	public static void stenchDebuffsMobs(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		// Stand the holder on the zombie so it's well within the aura radius.
		player.setPos(zombie.getX(), zombie.getY(), zombie.getZ());

		ItemStack tool = newTool(ToolType.SWORD, "stench");
		player.setItemInHand(InteractionHand.MAIN_HAND, tool);

		tool.inventoryTick(helper.getLevel(), player, EquipmentSlot.MAINHAND);

		helper.assertTrue(zombie.hasEffect(MobEffects.SLOWNESS), "stench should slow nearby hostiles");
		helper.assertTrue(zombie.hasEffect(MobEffects.WEAKNESS), "stench should weaken nearby hostiles");

		helper.succeed();
	}

	/**
	 * A single XP dump crosses each level threshold at that level's own cost. Level 0->1
	 * costs 500 and 1->2 costs 1000, so 1600 XP lands at exactly level 2 with 100 left
	 * over. The regression was the loop reusing the starting level's threshold, which
	 * turned the same 1600 XP into three 500-cost levels.
	 */
	public static void xpLevelCurve(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		ItemStack tool = newTool(ToolType.PICKAXE);

		LootUtils.addXp(tool, player, 1600);

		helper.assertTrue(LootUtils.getLevel(tool) == 2,
				"1600 XP should reach exactly level 2, got " + LootUtils.getLevel(tool));
		helper.assertTrue(LootUtils.getXP(tool) == 100,
				"100 XP should remain after leveling, got " + LootUtils.getXP(tool));
		assertAdvancementDone(helper, player, "tool_level_1");

		helper.succeed();
	}

	/**
	 * levelUpTraitChance gates the bonus trait roll on every level-up: at 1.0 a single
	 * level-up rolls exactly one trait onto a bare tool, at 0.0 two level-ups roll none.
	 */
	public static void levelUpRollsTrait(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		try (Config.Substitution always = Config.LEVEL_UP_TRAIT_CHANCE.substitute(1.0)) {
			ItemStack rolled = newTool(ToolType.PICKAXE);
			LootUtils.addXp(rolled, player, 500);
			helper.assertTrue(LootUtils.rawTraitNames(rolled).size() == 1,
					"one level-up at chance 1.0 should roll one trait, got " + LootUtils.rawTraitNames(rolled));
		}

		try (Config.Substitution never = Config.LEVEL_UP_TRAIT_CHANCE.substitute(0.0)) {
			ItemStack plain = newTool(ToolType.PICKAXE);
			LootUtils.addXp(plain, player, 1600);
			helper.assertTrue(LootUtils.rawTraitNames(plain).isEmpty(),
					"level-ups at chance 0.0 should roll no traits, got " + LootUtils.rawTraitNames(plain));
		}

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

		try (Config.Substitution off = Config.traitToggle("thorny").substitute(false)) {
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
			try (Config.Substitution server = Config.traitToggle("thorny").substitute(onServer)) {
				sent = new ServerTraitToggles(Config.disabledTraits());
			}
			FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
			ServerTraitToggles.CODEC.encode(wire, sent);

			try (Config.Substitution client = Config.traitToggle("thorny").substitute(!onServer)) {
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

	private static void assertAdvancementDone(GameTestHelper helper, ServerPlayer player, String id) {
		helper.assertTrue(advancementDone(helper, player, id), "gameplay sequence should complete advancement: " + id);
	}

	private static boolean advancementDone(GameTestHelper helper, ServerPlayer player, String id) {
		var advancement = helper.getLevel().getServer().getAdvancements()
				.get(Identifier.fromNamespaceAndPath(RandomLoot.MODID, id));
		helper.assertTrue(advancement != null, "advancement should be loaded: " + id);
		return player.getAdvancements().getOrStartProgress(advancement).isDone();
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

	public static boolean hasTrait(ItemStack tool, String tagName) {
		return LootUtils.getModifiers(tool).stream().anyMatch(m -> m.tagName().equals(tagName));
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

		try (Config.Substitution off = Config.traitToggle("critical").substitute(false)) {
			helper.assertFalse(TraitRecipeExample.of(traitRecipe(helper, "critical")).stream()
					.anyMatch(TraitRecipeExample::adds), "a disabled trait should not show as addable");
		}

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

	/** The datapack's recipe for a trait, as loaded. */
	private static TraitAdditionRecipe traitRecipe(GameTestHelper helper, String trait) {
		Identifier id = Identifier.fromNamespaceAndPath(RandomLoot.MODID, "trait_" + trait);
		return helper.getLevel().recipeAccess().getRecipes().stream()
				.filter(h -> h.id().identifier().equals(id) && h.value() instanceof TraitAdditionRecipe)
				.map(h -> (TraitAdditionRecipe) h.value())
				.findFirst()
				.orElseThrow(() -> helper.assertionException(Component.literal("trait recipe should load: " + id)));
	}

	/** A smithing table with the given inputs in it, opened by the player. */
	private static SmithingMenu openSmithing(GameTestHelper helper, ServerPlayer player, ItemStack template,
			ItemStack base, ItemStack addition) {
		BlockPos tablePos = new BlockPos(1, 1, 1);
		helper.setBlock(tablePos, Blocks.SMITHING_TABLE);

		SmithingMenu menu = new SmithingMenu(1, player.getInventory(),
				ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(tablePos)));
		// NeoForge's take hook finds the menu through the player, as the game does.
		player.containerMenu = menu;
		menu.getSlot(SmithingMenu.TEMPLATE_SLOT).set(template);
		menu.getSlot(SmithingMenu.BASE_SLOT).set(base);
		menu.getSlot(SmithingMenu.ADDITIONAL_SLOT).set(addition);
		return menu;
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

		helper.succeed();
	}

	/** Chaotic changes the holder's attack damage while it is held, by another amount each time and never downwards. */
	public static void chaoticFluctuatesAttackDamage(GameTestHelper helper) {
		ItemStack tool = newTool(ToolType.SWORD, "chaotic");
		ServerPlayer player = survivalPlayerHolding(helper, tool);
		Set<Double> amounts = new HashSet<>();
		for (long seed = 0; seed < 30; seed++) {
			CompoundTag saved = storedTrait(tool, "chaotic").copy();
			saved.putLong("chaoticSeed", seed * 0x9E3779B97F4A7C15L);
			GearTags.mutate(tool, Modifier.MODTAG, traits -> traits.put("chaotic", saved));
			TraitDispatch.tick(tool, player);
			player.getAttribute(Attributes.ATTACK_DAMAGE).getModifiers().stream()
					.filter(modifier -> modifier.id().getPath().startsWith("trait/chaotic/"))
					.forEach(modifier -> amounts.add(modifier.amount()));
		}
		helper.assertTrue(amounts.size() > 5 && amounts.contains(0.0)
				&& amounts.stream().allMatch(amount -> amount >= 0 && amount <= 0.5),
				"attack damage should fluctuate from +0% to +50%, got " + amounts);
		helper.succeed();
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

	/** Runs {@code body} with the pack's traits in play over the running server's own, then restores those. */
	private static void withPack(GameTestHelper helper, Path root, Runnable body) {
		MinecraftServer server = helper.getLevel().getServer();
		ResourceManager running = server.getResourceManager();
		TraitLoader loader = new TraitLoader(server.registryAccess());
		try {
			// Not closed: that would close the server's own packs with it.
			loader.load(new MultiPackResourceManager(PackType.SERVER_DATA,
					Stream.concat(running.listPacks(), Stream.of(new PathPackResources(new PackLocationInfo("test",
							Component.literal("test"), PackSource.WORLD, Optional.empty()), root))).toList()));
			body.run();
		} finally {
			loader.load(running);
			FileUtils.deleteQuietly(root.toFile());
		}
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

	/** A find used to throw while the block was being broken, so breaking stone with Prospector crashed the server. */
	public static void prospectorFinds(GameTestHelper helper) {
		ItemStack pickaxe = newTool(ToolType.PICKAXE, "prospector");
		ServerPlayer player = survivalPlayerHolding(helper, pickaxe);
		BlockPos stone = helper.absolutePos(new BlockPos(1, 1, 1));
		for (int i = 0; i < 1000 && helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(stone)).isEmpty(); i++) {
			TraitDispatch.blockBroken(pickaxe, Blocks.STONE.defaultBlockState(), stone, player);
			pickaxe.setDamageValue(0);
		}
		helper.assertFalse(helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(stone)).isEmpty(),
				"a thousand stones should hold a find");
		helper.succeed();
	}

	/** Definitions a fuzz test makes up, each of which gets a piece of gear. {@code RL_FUZZ_ROUNDS} sets another number. */
	private static final int FUZZ_ROUNDS = Integer.parseInt(System.getenv().getOrDefault("RL_FUZZ_ROUNDS", "400"));

	/**
	 * Puts random traits together on real gear and sends every event through the game's own
	 * entry points. Nothing may throw, and gear and players have to stay in a sane state. A
	 * failure prints the definitions involved. {@code RL_FUZZ_SEED} picks other definitions.
	 */
	public static void traitFuzz(GameTestHelper helper) {
		long seed = Long.parseLong(System.getenv().getOrDefault("RL_FUZZ_SEED", "1"));
		RandomSource random = RandomSource.create(seed);
		Map<String, String> definitions = fuzzTraits(random, TraitFuzz::definition);
		List<String> tags = List.copyOf(definitions.keySet());

		withPack(helper, fuzzPack(definitions), () -> {
			ServerPlayer player = null;
			ServerPlayer other = null;
			for (int round = 0; round < FUZZ_ROUNDS; round++) {
				ToolType type = ToolType.values()[random.nextInt(ToolType.values().length)];
				ItemStack gear = type.isArmor() ? newArmor(type) : newTool(type);
				// Every definition gets a turn, together with up to two others.
				Set<String> used = new LinkedHashSet<>(List.of(tags.get(round)));
				for (int i = random.nextInt(3); i > 0; i--) {
					used.add(tags.get(random.nextInt(tags.size())));
				}
				for (String tag : used) {
					helper.assertTrue(ModifierRegistry.getModifier(tag) != null, "refused " + definitions.get(tag));
					for (int i = random.nextInt(3); i >= 0; i--) {
						withTraits(gear, tag);
					}
				}

				BlockPos floor = resetFuzzArena(helper);
				player = fuzzPlayer(helper, player, floor.offset(0, 1, 0));
				other = fuzzPlayer(helper, other, floor.offset(2, 1, 0));
				On event = null;
				try {
					for (int i = 0; i < 8; i++) {
						event = On.values()[random.nextInt(On.values().length)];
						fuzzEvent(helper, event, gear, player, other, floor);
						checkFuzzed(helper, gear, player);
					}
				} catch (RuntimeException | StackOverflowError e) {
					throw new IllegalStateException("seed " + seed + ", " + event + " with a " + type + ": " + e + "\n"
							+ used.stream().map(definitions::get).collect(Collectors.joining("\n")), e);
				}
			}
			removeFuzzArena(helper);
			player.discard();
			other.discard();
		});
		helper.succeed();
	}

	/** Random effects whose conditions never hold leave every event as it would be without the trait. */
	public static void traitFuzzConditionsHoldBack(GameTestHelper helper) {
		Map<String, String> definitions = fuzzTraits(RandomSource.create(1), TraitFuzz::inertDefinition);
		withPack(helper, fuzzPack(definitions), () -> {
			BlockPos floor = resetFuzzArena(helper);
			ServerLevel level = helper.getLevel();
			ServerPlayer player = fuzzPlayer(helper, null, floor.above());
			player.removeAllEffects();
			LivingEntity cow = fuzzMob(helper, floor.offset(1, 1, 0));
			AABB arena = new AABB(floor).inflate(16);
			int entities = level.getEntities(null, arena).size();
			for (Map.Entry<String, String> definition : definitions.entrySet()) {
				ItemStack tool = newTool(ToolType.PICKAXE, definition.getKey());
				ItemStack armor = newArmor(ToolType.CHESTPLATE, definition.getKey());
				player.setItemInHand(InteractionHand.MAIN_HAND, tool);
				String made = definition.getValue();

				TraitDispatch.hit(tool, cow, player);
				TraitDispatch.kill(tool, cow, player);
				TraitDispatch.blockBroken(tool, Blocks.COAL_ORE.defaultBlockState(), floor, player);
				TraitDispatch.tick(tool, player);
				helper.assertFalse(TraitDispatch.use(tool, player), made);
				helper.assertFalse(TraitDispatch.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
						new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false))).consumesAction(), made);
				float damage = TraitDispatch.wearerHurt(armor, player, player.damageSources().mobAttack(cow), 4.0f);
				for (On on : List.of(On.JUMP, On.LAND, On.SNEAK, On.UNSNEAK, On.EAT, On.SHIELD_BLOCK)) {
					TraitDispatch.holderEvent(player, on, player.damageSources().mobAttack(cow), 3.0f);
				}

				helper.assertTrue(ArmorDispatcher.onLivingDamagePre(cow, player.damageSources().playerAttack(player), 4.0f) == 4.0f,
						made);
				List<ItemStack> drops = List.of(new ItemStack(Items.COAL), new ItemStack(Items.LEATHER));
				helper.assertTrue(TraitDispatch.blockDrops(Blocks.COAL_ORE.defaultBlockState(), floor, player, tool, drops) == drops
						&& TraitDispatch.killDrops(cow, player.damageSources().playerAttack(player), drops) == drops, made);
				helper.assertTrue(damage == 4.0f, "damage became " + damage + ": " + made);
				// The hit and the block cost a point each whatever the traits are.
				helper.assertTrue(tool.getDamageValue() == 2 && armor.getDamageValue() == 0, "durability: " + made);
				helper.assertTrue(cow.getHealth() == cow.getMaxHealth() && player.getHealth() == player.getMaxHealth()
						&& cow.getActiveEffects().isEmpty() && player.getActiveEffects().isEmpty(), made);
				helper.assertTrue(level.getEntities(null, arena).size() == entities, "it made an entity: " + made);
			}
			removeFuzzArena(helper);
			player.discard();
		});
		helper.succeed();
	}

	private static Map<String, String> fuzzTraits(RandomSource random, Function<RandomSource, JsonObject> maker) {
		Map<String, String> definitions = new LinkedHashMap<>();
		for (int i = 0; i < FUZZ_ROUNDS; i++) {
			definitions.put("fuzz:t" + i, maker.apply(random).toString());
		}
		return definitions;
	}

	private static Path fuzzPack(Map<String, String> definitions) {
		return writePack(definitions.entrySet().stream()
				.flatMap(e -> Stream.of(e.getKey().replace(":", "/randomloot/trait/") + ".json", e.getValue()))
				.toArray(String[]::new));
	}

	/** Out of reach of the other tests, which run next to this one: an effect goes up to 64 blocks. */
	private static BlockPos fuzzFloor(GameTestHelper helper) {
		return helper.absolutePos(BlockPos.ZERO).above(200);
	}

	/** Removes what a round left behind, before it gets to tick. */
	private static void clearFuzzArena(GameTestHelper helper) {
		BlockPos floor = fuzzFloor(helper);
		for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-7, -5, -7), floor.offset(7, 8, 7))) {
			helper.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
		}
		helper.getLevel().getEntities((Entity) null, new AABB(floor).inflate(100), e -> !(e instanceof ServerPlayer))
				.forEach(Entity::discard);
	}

	/** Also what effects with a long reach left farther out. */
	private static void removeFuzzArena(GameTestHelper helper) {
		clearFuzzArena(helper);
		ServerLevel level = helper.getLevel();
		BlockPos floor = fuzzFloor(helper);
		for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-70, -70, -70), floor.offset(70, 70, 70))) {
			if (level.isLoaded(pos) && !level.getBlockState(pos).isAir()) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
			}
		}
	}

	private static BlockPos resetFuzzArena(GameTestHelper helper) {
		clearFuzzArena(helper);
		BlockPos floor = fuzzFloor(helper);
		for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-4, 0, -4), floor.offset(4, 0, 4))) {
			helper.getLevel().setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
		}
		// Something to freeze, and something to grow.
		helper.getLevel().setBlock(floor.offset(-1, 0, 0), Blocks.WATER.defaultBlockState(), 2);
		helper.getLevel().setBlock(floor.offset(0, 0, -1), Blocks.FARMLAND.defaultBlockState(), 2);
		helper.getLevel().setBlock(floor.offset(0, 1, -1), Blocks.WHEAT.defaultBlockState(), 2);
		return floor;
	}

	/** {@code old}, or somebody new if they did not live through the last round. */
	private static ServerPlayer fuzzPlayer(GameTestHelper helper, @Nullable ServerPlayer old, BlockPos feet) {
		ServerPlayer player = old;
		if (old == null || !old.isAlive()) {
			if (old != null) {
				old.discard();
			}
			player = mockVulnerablePlayer(helper);
			player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
		}
		player.getInventory().clearContent();
		player.removeAllEffects();
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, 200));
		player.setHealth(player.getMaxHealth());
		player.setPos(Vec3.atBottomCenterOf(feet));
		return player;
	}

	private static LivingEntity fuzzMob(GameTestHelper helper, BlockPos feet) {
		LivingEntity cow = helper.spawn(EntityTypes.COW, BlockPos.ZERO);
		cow.setPos(Vec3.atBottomCenterOf(feet));
		return cow;
	}

	/** Sends one event to the gear, if both it and the player are still there. */
	private static void fuzzEvent(GameTestHelper helper, On event, ItemStack gear, ServerPlayer player,
			ServerPlayer other, BlockPos floor) {
		ServerLevel level = helper.getLevel();
		if (!player.isAlive() || gear.isEmpty()) {
			return;
		}
		EquipmentSlot slot = player.getEquipmentSlotForItem(gear);
		player.setItemSlot(slot, gear);
		player.setPos(Vec3.atBottomCenterOf(floor.above()));
		boolean crouch = helper.getLevel().getRandom().nextBoolean();
		player.setShiftKeyDown(crouch);
		player.setPose(crouch ? Pose.CROUCHING : Pose.STANDING);
		BlockPos block = floor.offset(1, 0, 1);

		switch (event) {
		case HIT, KILL -> {
			LivingEntity mob = fuzzMob(helper, floor.offset(1, 1, 0));
			if (event == On.KILL) {
				mob.setHealth(0.1f);
			}
			player.attack(mob);
		}
		case BLOCK_BREAK -> {
			level.setBlock(block, Blocks.COAL_ORE.defaultBlockState(), 2);
			level.setBlock(block.above(), Blocks.OAK_LOG.defaultBlockState(), 2);
			player.gameMode.destroyBlock(block.above());
			player.gameMode.destroyBlock(block);
		}
		case HOLD -> gear.inventoryTick(level, player, slot);
		case HURT -> freshHit(helper, player, player.damageSources().playerAttack(other), 4.0f);
		case USE -> player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND);
		case USE_ON_BLOCK -> player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(block), Direction.UP, block, false));
		case JUMP -> player.jumpFromGround();
		case LAND -> fall(player, 5);
		case SNEAK, UNSNEAK -> {
			player.setPose(event == On.SNEAK ? Pose.STANDING : Pose.CROUCHING);
			HolderWatch.tick(player);
			player.setPose(event == On.SNEAK ? Pose.CROUCHING : Pose.STANDING);
			HolderWatch.tick(player);
		}
		case EAT -> GameHooks.finishedUsing(player, new ItemStack(Items.BREAD));
		case EQUIP -> {
			player.setItemSlot(slot, ItemStack.EMPTY);
			HolderWatch.tick(player);
			player.setItemSlot(slot, gear);
			HolderWatch.tick(player);
		}
		case SHIELD_BLOCK -> GameHooks.shieldBlock(player, player.damageSources().playerAttack(other), 3.0f);
		case CRITICAL_HIT -> {
			LivingEntity mob = fuzzMob(helper, floor.offset(1, 1, 0));
			GameHooks.criticalHit(player, mob);
			player.attack(mob);
		}
		case LOW_HEALTH -> {
			HolderWatch.tick(player);
			player.setHealth(1);
			HolderWatch.tick(player);
		}
		case DEATH -> freshHit(helper, player, player.damageSources().playerAttack(other), 1000);
		case ITEM_BREAK -> {
			gear.setDamageValue(gear.getMaxDamage() - 1);
			gear.hurtAndBreak(3, player, slot);
		}
		case LEVEL_UP -> LootUtils.addXp(gear, player, 1000);
		case PICKUP -> pickUp(player, new ItemStack(Items.COAL, 3));
		case PICKUP_EXPERIENCE -> pickUpOrb(player, 5);
		case ENTER_BIOME, ENTER_DIMENSION, SLEEP -> TraitDispatch.holderEvent(player, event, null, 0);
		case FISH -> GameHooks.fished(player, List.of(new ItemStack(Items.COD)));
		case BREED -> GameHooks.bred(player, fuzzMob(helper, floor.offset(1, 1, 0)), null);
		case TRADE -> GameHooks.traded(player, fuzzMob(helper, floor.offset(1, 1, 0)), new ItemStack(Items.EMERALD));
		case CUSTOM -> TraitDispatch.custom(player, Identifier.fromNamespaceAndPath("fuzz", "event"), 2);
		}
	}

	private static void pickUp(ServerPlayer player, ItemStack stack) {
		ItemEntity item = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), stack);
		item.playerTouch(player);
		item.discard();
	}

	private static void pickUpOrb(ServerPlayer player, int value) {
		player.takeXpDelay = 0;
		ExperienceOrb orb = new ExperienceOrb(player.level(), player.getX(), player.getY(), player.getZ(), value);
		orb.playerTouch(player);
		orb.discard();
	}

	/** Lets the player come down after falling this far. */
	private static void fall(ServerPlayer player, float distance) {
		player.setOnGround(false);
		player.fallDistance = distance;
		HolderWatch.tick(player);
		player.fallDistance = 0;
		player.setOnGround(true);
		HolderWatch.tick(player);
	}

	private static void checkFuzzed(GameTestHelper helper, ItemStack gear, ServerPlayer player) {
		helper.assertTrue(Float.isFinite(player.getHealth()) && Float.isFinite(player.getAbsorptionAmount()),
				"health is " + player.getHealth());
		helper.assertTrue(Double.isFinite(player.position().lengthSqr())
				&& Double.isFinite(player.getDeltaMovement().lengthSqr()), "position is " + player.position());
		if (gear.isEmpty()) {
			return;
		}
		helper.assertTrue(gear.getDamageValue() >= 0 && gear.getDamageValue() < gear.getMaxDamage(),
				"durability is " + gear.getDamageValue() + " of " + gear.getMaxDamage());
		for (Modifier trait : LootUtils.getModifiers(gear)) {
			trait.effects().forEach(effect -> effect.writeDetailsToLore(helper.getLevel()));
			CompoundTag saved = trait.toNBT();
			helper.assertTrue(saved.equals(ModifierRegistry.loadModifier(trait.tagName(), saved).toNBT()),
					"it does not load as it was saved: " + saved);
		}
	}

	/** Eats a loaf from the off hand, bite by bite. */
	private static void eatBread(ServerPlayer player) {
		player.getFoodData().setFoodLevel(10);
		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.BREAD));
		player.startUsingItem(InteractionHand.OFF_HAND);
		for (int i = 0; i < 40 && player.isUsingItem(); i++) {
			player.doTick();
		}
	}

	private static int counter(ItemStack gear, String trait, String name) {
		return storedTrait(gear, trait).getCompoundOrEmpty("counters").getIntOr(name, 0);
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

	public static void traitBlocksLoad(GameTestHelper helper) {
		Map<String, String> examples = TraitBlocks.examples();
		String[] files = examples.entrySet().stream()
				.flatMap(e -> Stream.of("blocks/randomloot/trait/" + e.getKey() + ".json", e.getValue())).toArray(String[]::new);
		withPack(helper, writePack(files), () -> examples.forEach((name, example) -> helper.assertTrue(
				ModifierRegistry.getModifier("blocks:" + name) != null, "does not load, see the log: " + example)));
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

	/** Gear stamped while a datapack trait raised its stats loses that once the trait is gone, on its next check. */
	public static void reloadRefreshesStats(GameTestHelper helper) {
		ItemStack chestplate = newArmor(ToolType.CHESTPLATE);
		LootUtils.setStats(chestplate, 4.0f);
		var plain = chestplate.get(DataComponents.ATTRIBUTE_MODIFIERS);
		withPack(helper, writePack("tough/randomloot/trait/tough.json", """
				{ "name": "Tough", "description": "x", "fits": ["#armor"],
				  "effects": [{ "type": "stat_boost", "share": 1 }] }
				"""), () -> {
			TraitGrant.force(chestplate, ModifierRegistry.getModifier("tough:tough"));
			helper.assertFalse(plain.equals(chestplate.get(DataComponents.ATTRIBUTE_MODIFIERS)),
					"the trait should raise the defense");
		});
		LootUtils.restampDerivedComponents(chestplate);
		helper.assertTrue(plain.equals(chestplate.get(DataComponents.ATTRIBUTE_MODIFIERS)),
				"and without it the defense should be back to normal");
		helper.succeed();
	}

	/** A datapack folder. Takes a path under {@code data/} and that file's text, any number of times. */
	private static Path writePack(String... pathsAndTexts) {
		try {
			Path root = Files.createTempDirectory("randomloot-pack");
			for (int i = 0; i < pathsAndTexts.length; i += 2) {
				Path file = root.resolve("data").resolve(pathsAndTexts[i]);
				Files.createDirectories(file.getParent());
				Files.writeString(file, pathsAndTexts[i + 1]);
			}
			return root;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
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

	/** Builds one creative tab's contents, as the client does when the creative inventory opens. */
	private static CreativeModeTab buildCreativeTab(GameTestHelper helper, ResourceKey<CreativeModeTab> key) {
		CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(key);
		tab.buildContents(new CreativeModeTab.ItemDisplayParameters(helper.getLevel().enabledFeatures(), true,
				helper.getLevel().registryAccess()));
		return tab;
	}

	/** 26.4: Commands keeps no dispatcher; parse through the server's tree, then execute. */
	private static int execute(Commands commands, CommandSourceStack source, String command)
			throws CommandSyntaxException {
		return commands.parseBox().parse(command, ParseContext.of(source)).unpack().executeAll(source,
				(ctx, success, result) -> {
				});
	}

	public static int run(Commands commands, CommandSourceStack source, String command) {
		try {
			return execute(commands, source, command);
		} catch (CommandSyntaxException e) {
			throw new IllegalStateException("command failed to parse: " + command, e);
		}
	}

	/** A survival mock player holding the given stack in the main hand. */
	private static ServerPlayer survivalPlayerHolding(GameTestHelper helper, ItemStack held) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
		player.setItemInHand(InteractionHand.MAIN_HAND, held);
		return player;
	}

	/**
	 * Lumbering fells the logs above the one the player broke, through the real
	 * game-mode path. NeoForge calls Item.mineBlock before it removes the block and
	 * vanilla/Fabric after, so a trait that re-read the broken position from the world
	 * saw air on Fabric and silently never fired.
	 */
	public static void lumberingFellsTree(GameTestHelper helper) {
		for (int y = 0; y < 3; y++) {
			helper.setBlock(new BlockPos(1, y, 1), Blocks.OAK_LOG);
		}
		ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.AXE, "lumbering"));

		helper.assertTrue(player.gameMode.destroyBlock(helper.absolutePos(new BlockPos(1, 0, 1))),
				"the bottom log should break");
		helper.assertBlockNotPresent(Blocks.OAK_LOG, new BlockPos(1, 1, 1));
		helper.assertBlockNotPresent(Blocks.OAK_LOG, new BlockPos(1, 2, 1));

		helper.succeed();
	}

	/** Veiny follows the vein out from the block the player broke; same ordering trap as Lumbering. */
	public static void veinyBreaksVein(GameTestHelper helper) {
		for (int x = 0; x < 3; x++) {
			helper.setBlock(new BlockPos(x, 1, 1), Blocks.IRON_ORE);
		}
		ItemStack pick = newTool(ToolType.PICKAXE, "veiny");
		ServerPlayer player = survivalPlayerHolding(helper, pick);
		// Veiny only spreads while crouching; a mock player never ticks its own pose.
		player.setShiftKeyDown(true);
		player.setPose(Pose.CROUCHING);

		helper.assertTrue(player.gameMode.destroyBlock(helper.absolutePos(new BlockPos(0, 1, 1))),
				"the first ore should break");
		helper.assertBlockNotPresent(Blocks.IRON_ORE, new BlockPos(1, 1, 1));
		helper.assertBlockNotPresent(Blocks.IRON_ORE, new BlockPos(2, 1, 1));
		helper.assertTrue(pick.getDamageValue() == 3,
				"each ore in the vein should cost one durability, got " + pick.getDamageValue());

		helper.succeed();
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
				  "effects": [{ "type": "pull_items", "on": "use", "instant": true, "radius": 1, "cost": 7 }, { "type": "give", "what": "health", "on": "use", "amount": 1, "cost": 50 }] }"""), () -> {
			ItemStack unlucky = newTool(ToolType.PICKAXE, "pd:pull");
			TraitDispatch.blockBroken(unlucky, Blocks.STONE.defaultBlockState(), helper.absolutePos(new BlockPos(1, 5, 1)), player);
			ItemStack lucky = newTool(ToolType.PICKAXE, "pd:pull");
			TraitDispatch.blockBroken(lucky, Blocks.STONE.defaultBlockState(), drop, player);
			int before = unlucky.getDamageValue();
			// The effect waits in real time. So does this, because by the next tick the fuzz arena may have cleared the coal away.
			long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
			helper.getLevel().getServer().managedBlock(() -> lucky.getDamageValue() > before || System.nanoTime() > end);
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
			helper.assertTrue(ChargeTracker.getCharge(level, level.getGameTime() - 1000, 200_000_000) > 0, "a long charge should still fill up");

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

	/** Berserk, Crowd Pleaser, Fierce and Soulbound are plain bonus damage with a number or condition from the game. */
	public static void bonusDamageFollowsTheGame(GameTestHelper helper) {
		ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.SWORD));
		LivingEntity target = helper.spawn(EntityTypes.IRON_GOLEM, new BlockPos(1, 2, 1));
		helper.spawn(EntityTypes.IRON_GOLEM, new BlockPos(2, 2, 1));
		helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 2));
		player.setHealth(5);
		assertBonus(helper, player, target, "bezerk", 0.05f * 3);
		assertBonus(helper, player, target, "crowd_pleaser", 0.05f);
		assertBonus(helper, player, target, "fierce", 0.5f * 0.5f);
		assertBonus(helper, player, target, "soulbound", 0.15f);
		player.setHealth(20);
		assertBonus(helper, player, target, "bezerk", 0);
		helper.succeed();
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

	/** Executioner is a hit that nothing survives, on what has little health left. Its advancement is for any effect that did something. */
	public static void executionerFinishesTheWeak(GameTestHelper helper) {
		ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.SWORD, "executioner"));
		LivingEntity golem = helper.spawn(EntityTypes.IRON_GOLEM, new BlockPos(1, 2, 1));
		var advancement = helper.getLevel().getServer().getAdvancements().get(Identifier.fromNamespaceAndPath(RandomLoot.MODID, "executioner_kill"));
		golem.setHealth(golem.getMaxHealth() * 0.3f);
		TraitDispatch.hit(player.getMainHandItem(), golem, player);
		helper.assertTrue(golem.isAlive() && !player.getAdvancements().getOrStartProgress(advancement).isDone(), "should spare it at 30% health");
		LivingEntity dead = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
		dead.setHealth(0);
		TraitDispatch.hit(player.getMainHandItem(), dead, player);
		helper.assertFalse(player.getAdvancements().getOrStartProgress(advancement).isDone(), "what the hit itself killed is not executed");
		golem.setHealth(golem.getMaxHealth() * 0.15f);
		TraitDispatch.hit(player.getMainHandItem(), golem, player);
		helper.assertTrue(golem.isDeadOrDying(), "should kill it at 15% health");
		helper.assertTrue(player.getAdvancements().getOrStartProgress(advancement).isDone(), "and that is an advancement");
		helper.succeed();
	}

	/** Traits that count, on gear from before they had counters: what they do, and the keys they keep it under. */
	public static void countingTraitsKeepOldGear(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.SWORD));
		LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		LivingEntity cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 2, 1));

		ItemStack nemesis = oldGear(player, ToolType.SWORD, "nemesis", saved -> {
			CompoundTag kills = new CompoundTag();
			kills.putInt("minecraft:zombie", 2);
			kills.putInt("minecraft:cow", 1);
			saved.put("killCounts", kills);
		});
		assertHurts(helper, player, zombie, 0.05f);
		assertHurts(helper, player, cow, 0);
		TraitDispatch.kill(nemesis, cow, player);
		TraitDispatch.kill(nemesis, cow, player);
		assertHurts(helper, player, cow, 0.05f);
		CompoundTag saved = storedTrait(nemesis, "nemesis");
		helper.assertTrue(saved.getCompoundOrEmpty("killCounts").getIntOr("minecraft:cow", 0) == 3 && !saved.contains("counters"),
				"should count where it always has: " + saved);
		assertDetails(helper, nemesis, "nemesis", "Cow +5%");

		// Old gear with a window of 5 seconds, last used 3 seconds ago, and then 6.
		for (int ago : new int[] { 60, 120 }) {
			ItemStack combo = oldGear(player, ToolType.SWORD, "combo", tag -> {
				tag.putInt("points", 5);
				tag.putLong("charged", level.getGameTime() - ago);
			});
			assertHurts(helper, player, zombie, ago < 100 ? 0.25f : 0);
			helper.assertTrue(storedTrait(combo, "combo").getLongOr("charged", 0) == level.getGameTime(), "every hit counts");
		}

		ItemStack learning = oldGear(player, ToolType.PICKAXE, "learning", tag -> {
			tag.putInt("points", 9);
			tag.putInt("count", 8);
		});
		assertDetails(helper, learning, "learning", "80% Learned");
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		for (int expected : new int[] { 0, 9, 9 }) {
			TraitDispatch.blockBroken(learning, Blocks.STONE.defaultBlockState(), pos, player);
			helper.assertTrue(player.totalExperience == expected, "should have " + expected + " experience, not " + player.totalExperience);
		}
		helper.assertTrue(storedTrait(learning, "learning").getIntOr("count", 0) == 1, "count: " + storedTrait(learning, "learning"));

		// At this level it is certain to find something.
		ItemStack prospector = oldGear(player, ToolType.PICKAXE, "prospector", tag -> {
			tag.putInt("totalFinds", 12);
			tag.putInt(ModifierConstants.LEVEL, 100);
		});
		TraitDispatch.blockBroken(prospector, Blocks.STONE.defaultBlockState(), pos, player);
		TraitDispatch.blockBroken(prospector, Blocks.DIRT.defaultBlockState(), pos, player);
		helper.assertTrue(storedTrait(prospector, "prospector").getIntOr("totalFinds", 0) == 13, "only stone has minerals");
		assertDetails(helper, prospector, "prospector", "13 minerals found");
		helper.assertTrue(!level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1)).isEmpty(), "and they should drop");
		helper.succeed();
	}

	/** Living, Munchies, Fragile, Necrotic and Flaming all give or take something. */
	public static void traitsGiveAndTake(GameTestHelper helper) {
		ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.SWORD));
		LivingEntity golem = helper.spawn(EntityTypes.IRON_GOLEM, new BlockPos(1, 2, 1));

		// 10 repairs are to be expected. None is a chance of one in 20,000.
		ItemStack living = oldGear(player, ToolType.SWORD, "living", tag -> { });
		living.setDamageValue(100);
		for (int tick = 0; tick < 2000; tick++) {
			TraitDispatch.tick(living, player);
		}
		helper.assertTrue(living.getDamageValue() < 100 && living.getDamageValue() > 60, "should repair now and then: " + living.getDamageValue());

		player.getFoodData().setFoodLevel(10);
		ItemStack munchies = oldGear(player, ToolType.SWORD, "munchies", tag -> { });
		for (int hit = 0; hit < 200; hit++) {
			TraitDispatch.hit(munchies, golem, player);
			golem.setHealth(golem.getMaxHealth());
		}
		helper.assertTrue(player.getFoodData().getFoodLevel() < 10, "should get hungry");

		ItemStack fragile = oldGear(player, ToolType.SWORD, "fragile", tag -> { });
		TraitDispatch.hit(fragile, golem, player);
		helper.assertTrue(fragile.getDamageValue() == 2, "should cost twice the durability, cost " + fragile.getDamageValue());

		ItemStack necrotic = oldGear(player, ToolType.SWORD, "necrotic", tag -> { });
		player.setHealth(5);
		TraitDispatch.hit(necrotic, golem, player);
		float healed = LootItem.getAttackDamage(necrotic, ToolType.SWORD) * 0.1f;
		helper.assertTrue(Math.abs(player.getHealth() - 5 - healed) < 0.01f, "should heal " + healed + ", has " + player.getHealth());

		TraitDispatch.hit(oldGear(player, ToolType.SWORD, "flaming", tag -> { }), golem, player);
		helper.assertTrue(golem.getRemainingFireTicks() == 40, "should burn for 2 seconds, burns " + golem.getRemainingFireTicks());
		helper.succeed();
	}

	/** Puts gear with the trait in the player's hand, with {@code saved} changed in what it stores. */
	private static ItemStack oldGear(ServerPlayer player, ToolType type, String trait, Consumer<CompoundTag> saved) {
		ItemStack gear = newTool(type, trait);
		GearTags.mutate(gear, Modifier.MODTAG, traits -> {
			CompoundTag tag = traits.getCompoundOrEmpty(trait).copy();
			saved.accept(tag);
			traits.put(trait, tag);
		});
		player.setItemInHand(InteractionHand.MAIN_HAND, gear);
		return gear;
	}

	private static void assertDetails(GameTestHelper helper, ItemStack gear, String trait, String expected) {
		Component details = ModifierRegistry.getModifier(trait).fromNBT(storedTrait(gear, trait)).writeDetailsToLore(helper.getLevel());
		helper.assertTrue(details != null && details.getString().equals(expected), trait + " should show " + expected + ", not " + details);
	}

	/** One hit with what the player holds adds {@code share} of its damage. */
	private static void assertHurts(GameTestHelper helper, ServerPlayer player, LivingEntity target, float share) {
		ItemStack weapon = player.getMainHandItem();
		float expected = LootItem.getAttackDamage(weapon, ToolType.SWORD) * share;
		target.setHealth(target.getMaxHealth());
		TraitDispatch.hit(weapon, target, player);
		float lost = target.getMaxHealth() - target.getHealth();
		helper.assertTrue(expected == 0 ? lost == 0 : lost > expected / 2 && lost < expected + 0.05f, "should add " + expected + " damage, added " + lost);
	}

	private static void assertBonus(GameTestHelper helper, ServerPlayer player, LivingEntity target, String trait, float share) {
		ItemStack sword = newTool(ToolType.SWORD, trait);
		LootUtils.setOwnerUUID(sword, player.getStringUUID());
		sword.setDamageValue(sword.getMaxDamage() / 2);
		player.setItemInHand(InteractionHand.MAIN_HAND, sword);
		float expected = LootItem.getAttackDamage(sword, ToolType.SWORD) * share;
		target.setHealth(target.getMaxHealth());
		TraitDispatch.hit(sword, target, player);
		float lost = target.getMaxHealth() - target.getHealth();
		helper.assertTrue(Math.abs(lost - expected) < 0.05f, trait + " should add " + expected + " damage, added " + lost);
	}

	/**
	 * Melting smelts every dropped item. A smelting recipe's result is for one input item,
	 * so using it as it is would turn copper ore's 2-5 raw copper into a single ingot.
	 */
	public static void meltingKeepsStackCount(GameTestHelper helper) {
		ItemStack pick = newTool(ToolType.PICKAXE, "melting");
		ServerPlayer player = survivalPlayerHolding(helper, pick);
		List<ItemStack> drops = TraitDispatch.blockDrops(Blocks.COPPER_ORE.defaultBlockState(),
				helper.absolutePos(new BlockPos(1, 1, 1)), player, pick, List.of(new ItemStack(Items.RAW_COPPER, 5)));
		helper.assertTrue(drops.size() == 1 && drops.getFirst().is(Items.COPPER_INGOT) && drops.getFirst().getCount() == 5,
				"5 raw copper should smelt into 5 ingots, got " + drops);
		helper.succeed();
	}

	/**
	 * Blocks broken on the player's behalf (Excavator, Veiny, Lumbering) hand their
	 * block entity to the drop logic the way vanilla does. A shulker box's loot copies
	 * its contents from the block entity, so without it the box dropped empty.
	 */
	public static void areaBreakKeepsShulkerContents(GameTestHelper helper) {
		BlockPos relative = new BlockPos(1, 1, 1);
		helper.setBlock(new BlockPos(1, 0, 1), Blocks.STONE);
		helper.setBlock(relative, Blocks.SHULKER_BOX);
		helper.getBlockEntity(relative, ShulkerBoxBlockEntity.class).setItem(0, new ItemStack(Items.DIAMOND, 3));

		ItemStack pick = newTool(ToolType.PICKAXE);
		ServerPlayer player = survivalPlayerHolding(helper, pick);
		BlockPos absolute = helper.absolutePos(relative);

		helper.assertTrue(LootUtils.breakBlockAsPlayer(pick, absolute, player, helper.getLevel(),
				helper.getLevel().getBlockState(absolute)), "the shulker box should break");

		ItemStack dropped = ItemStack.EMPTY;
		for (ItemEntity item : helper.getEntities(EntityTypes.ITEM, relative, 2.0)) {
			if (item.getItem().is(Items.SHULKER_BOX)) {
				dropped = item.getItem();
			}
		}
		helper.assertFalse(dropped.isEmpty(), "the shulker box should drop as an item");
		ItemContainerContents contents = dropped.get(DataComponents.CONTAINER);
		helper.assertTrue(contents != null && contents.nonEmptyItems().iterator().hasNext(),
				"the dropped shulker box should still hold its contents");

		helper.succeed();
	}

	/**
	 * A Detecting marker is tagged-ore driven, is never saved, and is discarded outright
	 * when its block goes away. Markers used to be "killed" by teleporting them to
	 * (0, -256, 0) with zero health, where - that chunk being unloaded - they stopped
	 * ticking and were written to disk instead.
	 */
	public static void detectingMarkersAreDiscarded(GameTestHelper helper) {
		BlockPos relative = new BlockPos(1, 1, 1);
		helper.setBlock(relative, Blocks.COAL_ORE);
		ItemStack pick = newTool(ToolType.PICKAXE, "detecting");
		ServerPlayer player = survivalPlayerHolding(helper, pick);
		player.setPos(helper.absoluteVec(new Vec3(1.5, 2.0, 1.5)));

		ServerLevel level = helper.getLevel();
		boolean[] scanning = { true };
		// hold() only scans on every 20th game tick, so offer it every tick.
		helper.onEachTick(() -> {
			if (scanning[0]) {
				TraitDispatch.tick(pick, player);
			}
		});

		helper.runAfterDelay(21, () -> {
			List<Shulker> markers = helper.getEntities(EntityTypes.SHULKER, relative, 1.0);
			helper.assertTrue(markers.size() == 1, "one marker should highlight the ore, got " + markers.size());
			Shulker marker = markers.get(0);
			helper.assertFalse(marker.shouldBeSaved(), "markers must never be written to disk");

			scanning[0] = false;
			helper.setBlock(relative, Blocks.AIR);
			// The lifecycle sweep runs every 10 ticks.
			helper.runAfterDelay(12, () -> {
				helper.assertTrue(marker.isRemoved(), "the marker should be discarded once its ore is gone");
				helper.succeed();
			});
		});
	}

	/**
	 * Armor XP per hit is capped at the wearer's max health. The reported damage is not
	 * capped at the wearer's health - /kill passes Float.MAX_VALUE - which
	 * used to round to Integer.MAX_VALUE XP: ~22 levels at once, or a negative total.
	 */
	public static void armorXpIsCapped(GameTestHelper helper) {
		ItemStack chest = newArmor(ToolType.CHESTPLATE);
		LootUtils.setLevelAndXP(chest, 0, 5);

		LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		zombie.setItemSlot(EquipmentSlot.CHEST, chest);

		ArmorDispatcher.onLivingDamagePost(zombie, Float.MAX_VALUE);

		ItemStack worn = zombie.getItemBySlot(EquipmentSlot.CHEST);
		int expected = 5 + Math.round(zombie.getMaxHealth());
		helper.assertTrue(LootUtils.getLevel(worn) == 0 && LootUtils.getXP(worn) == expected,
				"a huge hit should grant at most a health bar of XP (" + expected + "), got level "
						+ LootUtils.getLevel(worn) + " xp " + LootUtils.getXP(worn));

		helper.succeed();
	}

	/**
	 * A maxed ("Unbreakable") Unbreaking trait covers every durability cost a tool
	 * pays, not just block breaks and hits: here the shared helper and a log strip.
	 */
	public static void unbreakableToolKeepsDurability(GameTestHelper helper) {
		ItemStack axe = maxed(newTool(ToolType.AXE), "unbreaking");
		ServerPlayer player = survivalPlayerHolding(helper, axe);

		TraitDispatch.spendDurability(axe, 25, player, EquipmentSlot.MAINHAND);
		helper.assertTrue(axe.getDamageValue() == 0, "spending durability should cost an Unbreakable tool nothing");

		BlockPos logPos = new BlockPos(1, 1, 1);
		helper.setBlock(logPos, Blocks.OAK_LOG);
		useOnBlock(helper, player, logPos);
		helper.assertBlockPresent(Blocks.STRIPPED_OAK_LOG, logPos);
		helper.assertTrue(player.getMainHandItem().getDamageValue() == 0,
				"stripping a log should not wear an Unbreakable axe");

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

	/**
	 * Early Bird keys off the target's health before the hit, read from the pre-damage
	 * hook. It used to add the tool's base damage back onto the post-hit health, which
	 * undercounts any hit bigger than that (a crit, Sharpness, Strength) and so missed
	 * genuinely untouched targets.
	 */
	public static void earlyBirdReadsPreHitHealth(GameTestHelper helper) {
		ItemStack sword = newTool(ToolType.SWORD, "early_bird");
		LootUtils.setStats(sword, 4.0f);
		ServerPlayer player = survivalPlayerHolding(helper, sword);

		// Untouched target, hit for far more than the tool's own base damage.
		LivingEntity fresh = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		helper.hurt(fresh, fresh.damageSources().playerAttack(player), 12.0f);
		float freshAfterHit = fresh.getHealth();
		TraitDispatch.hit(sword, fresh, player);
		helper.assertTrue(fresh.getHealth() < freshAfterHit,
				"Early Bird should add bonus damage to a target that was at full health before the hit");

		// Already-wounded target: no bonus, even when it is only a scratch short of full.
		LivingEntity wounded = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		wounded.setHealth(wounded.getMaxHealth() * 0.97f);
		helper.hurt(wounded, wounded.damageSources().playerAttack(player), 4.0f);
		float woundedAfterHit = wounded.getHealth();
		TraitDispatch.hit(sword, wounded, player);
		helper.assertTrue(wounded.getHealth() == woundedAfterHit,
				"Early Bird should not trigger on a target that was already wounded");

		// A full-health hit earlier in the same tick must not vouch for a later hit: the
		// record describes the latest hit, and by then the target is wounded.
		LivingEntity hitTwice = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		helper.hurt(hitTwice, hitTwice.damageSources().generic(), 2.0f);
		helper.hurt(hitTwice, hitTwice.damageSources().playerAttack(player), 8.0f);
		float hitTwiceAfter = hitTwice.getHealth();
		helper.assertTrue(hitTwiceAfter < hitTwice.getMaxHealth() - 2.0f, "the second hit should have landed");
		TraitDispatch.hit(sword, hitTwice, player);
		helper.assertTrue(hitTwice.getHealth() == hitTwiceAfter,
				"Early Bird should not reuse an earlier same-tick full-health hit for a wounded target");

		helper.succeed();
	}

	/**
	 * Fragile ("25% more damage and speed") and Munchies ("15% stat boost") pay out in
	 * melee too. Their stat multiplier only reaches mining speed, so on a sword they
	 * used to be pure penalties.
	 */
	public static void statBoostTraitsBoostMelee(GameTestHelper helper) {
		ServerPlayer player = survivalPlayerHolding(helper, newTool(ToolType.SWORD));

		for (String trait : new String[] { "fragile", "munchies" }) {
			LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
			float before = zombie.getHealth();
			ItemStack sword = newTool(ToolType.SWORD, trait);
			LootUtils.setStats(sword, 4.0f);
			TraitDispatch.hit(sword, zombie, player);
			helper.assertTrue(zombie.getHealth() < before, trait + " should add melee damage on a sword");
		}

		helper.succeed();
	}

	/**
	 * A right-click-anywhere trait on the main-hand tool gives the off-hand item the
	 * click first and fires only when that item really did nothing with it - decided by
	 * the off-hand use's actual result, not by what kind of item it is. Driven the way
	 * the client sends a click; Flame Thrower costs durability when it fires, so the
	 * sword's damage says which way the click went.
	 */
	public static void rightClickTraitsYieldToUsableOffhand(GameTestHelper helper) {
		ItemStack sword = newTool(ToolType.SWORD, "flame_thrower");
		ServerPlayer player = survivalPlayerHolding(helper, sword);
		BlockPos floor = new BlockPos(1, 0, 1);
		helper.setBlock(floor, Blocks.STONE);
		Vec3 onFloor = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
		// High above the test, so no block is within reach in any direction.
		Vec3 inTheAir = onFloor.add(0.0, 60.0, 0.0);

		player.setPos(inTheAir);
		helper.assertTrue(flameThrowerFires(helper, player, sword, null),
				"Flame Thrower should fire with an empty off hand");

		// Off-hand items that act on a click in the air take it; the trait stays quiet.
		player.getFoodData().setFoodLevel(10);
		for (Item item : List.of(Items.SHIELD, Items.BREAD, Items.ENDER_PEARL, Items.SNOWBALL, Items.EGG,
				Items.FISHING_ROD)) {
			player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(item));
			helper.assertFalse(flameThrowerFires(helper, player, sword, null),
					"a right-click trait should yield to an off-hand " + item);
		}

		// Off-hand items that do nothing with this click leave it to the trait - including
		// usable ones that have nothing to act on: an empty bucket aimed at the sky, bread
		// on a full stomach, a bow with no arrows.
		player.getFoodData().setFoodLevel(20);
		for (Item item : List.of(Items.TOTEM_OF_UNDYING, Items.STICK, Items.FIREWORK_ROCKET, Items.BUCKET,
				Items.BREAD, Items.BOW, Items.TORCH)) {
			player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(item));
			helper.assertTrue(flameThrowerFires(helper, player, sword, null),
					"a right-click trait should fire when an off-hand " + item + " does nothing");
		}

		// On a targeted block the same rule holds: the torch and the flint and steel act on
		// the stone, so the trait yields; bone meal and a loot axe cannot, so it fires.
		player.setPos(onFloor);
		for (ItemStack acts : List.of(new ItemStack(Items.TORCH), new ItemStack(Items.FLINT_AND_STEEL))) {
			player.setItemInHand(InteractionHand.OFF_HAND, acts);
			helper.assertFalse(flameThrowerFires(helper, player, sword, floor),
					"a right-click trait should yield while an off-hand " + acts.getItem() + " acts on the block");
			helper.setBlock(floor.above(), Blocks.AIR);
		}
		for (ItemStack cannot : List.of(new ItemStack(Items.BONE_MEAL), newTool(ToolType.AXE))) {
			player.setItemInHand(InteractionHand.OFF_HAND, cannot);
			helper.assertTrue(flameThrowerFires(helper, player, sword, floor),
					"a right-click trait should fire when an off-hand " + cannot.getItem()
							+ " cannot act on the block");
		}
		// ...and the same loot axe does take the click on a log it can strip.
		helper.setBlock(floor, Blocks.OAK_LOG);
		helper.assertFalse(flameThrowerFires(helper, player, sword, floor),
				"a right-click trait should yield while an off-hand loot axe strips the log");
		helper.setBlock(floor, Blocks.STONE);

		// Held in the off hand, the tool has nothing to yield to once the main hand passes.
		player.setPos(inTheAir);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
		player.setItemInHand(InteractionHand.OFF_HAND, sword);
		helper.assertTrue(flameThrowerFires(helper, player, sword, null),
				"a right-click trait used from the off hand should fire");

		// A click the off hand settled on a block leaves nothing pending: an unrelated
		// off-hand item use right behind it, in the same tick, must not set the trait off.
		player.setItemInHand(InteractionHand.MAIN_HAND, sword);
		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TORCH));
		player.setPos(onFloor);
		helper.assertFalse(flameThrowerFires(helper, player, sword, floor), "the torch should take the click");
		helper.setBlock(floor.above(), Blocks.AIR);
		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STICK));
		player.gameMode.useItem(player, helper.getLevel(), player.getOffhandItem(), InteractionHand.OFF_HAND);
		helper.assertTrue(sword.getDamageValue() == 0,
				"a click the off hand used on a block must not leave the trait pending");

		// And a deferral nothing answers at all goes stale: the main-hand use arrives
		// alone, then an unrelated off-hand use a few ticks later must not fire it.
		player.setPos(inTheAir);
		player.gameMode.useItem(player, helper.getLevel(), sword, InteractionHand.MAIN_HAND);
		helper.runAfterDelay(3, () -> {
			player.gameMode.useItem(player, helper.getLevel(), player.getOffhandItem(), InteractionHand.OFF_HAND);
			helper.assertTrue(sword.getDamageValue() == 0, "a stale deferral must not fire the trait later");
			helper.succeed();
		});
	}

	/**
	 * Right-clicks the way the client sends it and reports whether the Flame Thrower
	 * sword fired. For each hand in turn: the block use when a block is targeted, then
	 * the item use, stopping at the first that succeeds (or, for a block use, fails).
	 */
	private static boolean flameThrowerFires(GameTestHelper helper, ServerPlayer player, ItemStack sword,
			@Nullable BlockPos target) {
		sword.setDamageValue(0);
		rightClick(helper, player, target);
		boolean fired = sword.getDamageValue() > 0;

		// Leave nothing behind for the next case or the neighbouring tests: thrown
		// projectiles, fireballs, a raised shield.
		player.stopUsingItem();
		helper.getLevel().getEntities(player, player.getBoundingBox().inflate(8.0), e -> !(e instanceof ServerPlayer))
				.forEach(e -> e.discard());
		return fired;
	}

	private static void rightClick(GameTestHelper helper, ServerPlayer player, @Nullable BlockPos target) {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = player.getItemInHand(hand);

			if (target != null) {
				BlockPos absolute = helper.absolutePos(target);
				var hit = new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false);
				InteractionResult onBlock = player.gameMode.useItemOn(player, helper.getLevel(), held, hand, hit);
				if (onBlock instanceof InteractionResult.Success || onBlock instanceof InteractionResult.Fail) {
					return;
				}
			}

			if (!held.isEmpty() && player.gameMode.useItem(player, helper.getLevel(), held,
					hand) instanceof InteractionResult.Success) {
				return;
			}
		}
	}
}
