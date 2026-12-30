package dev.marston.randomloot.gametest;

import static dev.marston.randomloot.gametest.GameTestHelpers.assertAdvancementDone;
import static dev.marston.randomloot.gametest.GameTestHelpers.enablePvp;
import static dev.marston.randomloot.gametest.GameTestHelpers.freshHit;
import static dev.marston.randomloot.gametest.GameTestHelpers.heldAttributes;
import static dev.marston.randomloot.gametest.GameTestHelpers.maxed;
import static dev.marston.randomloot.gametest.GameTestHelpers.mockVulnerablePlayer;
import static dev.marston.randomloot.gametest.GameTestHelpers.newArmor;
import static dev.marston.randomloot.gametest.GameTestHelpers.newTool;
import static dev.marston.randomloot.gametest.GameTestHelpers.raiseShield;
import static dev.marston.randomloot.gametest.GameTestHelpers.rightClick;
import static dev.marston.randomloot.gametest.GameTestHelpers.survivalPlayerHolding;
import static dev.marston.randomloot.gametest.GameTestHelpers.useOnBlock;
import static dev.marston.randomloot.gametest.GameTestHelpers.withPack;
import static dev.marston.randomloot.gametest.GameTestHelpers.writePack;

import dev.marston.randomloot.Config;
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
import dev.marston.randomloot.loot.TraitGrant;
import dev.marston.randomloot.loot.modifiers.ArmorDispatcher;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** The gear itself: rolling it, its stats, its experience and using it. */
public final class GearGameTests {

	private GearGameTests() {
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
}
