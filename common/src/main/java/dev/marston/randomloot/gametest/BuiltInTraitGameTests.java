package dev.marston.randomloot.gametest;

import static dev.marston.randomloot.gametest.GameTestHelpers.assertAdvancementDone;
import static dev.marston.randomloot.gametest.GameTestHelpers.enablePvp;
import static dev.marston.randomloot.gametest.GameTestHelpers.freshHit;
import static dev.marston.randomloot.gametest.GameTestHelpers.gear;
import static dev.marston.randomloot.gametest.GameTestHelpers.maxed;
import static dev.marston.randomloot.gametest.GameTestHelpers.mockVulnerablePlayer;
import static dev.marston.randomloot.gametest.GameTestHelpers.newArmor;
import static dev.marston.randomloot.gametest.GameTestHelpers.newTool;
import static dev.marston.randomloot.gametest.GameTestHelpers.oldGear;
import static dev.marston.randomloot.gametest.GameTestHelpers.storedTrait;
import static dev.marston.randomloot.gametest.GameTestHelpers.survivalPlayerHolding;
import static dev.marston.randomloot.gametest.GameTestHelpers.useOnBlock;

import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.GearTags;
import dev.marston.randomloot.loot.LootItem;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.modifiers.Later;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierConstants;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** What the mod's own traits do. */
public final class BuiltInTraitGameTests {

	private BuiltInTraitGameTests() {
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

	/** Crouching in Stonewall armor takes a fifth of the damage, no fire, and no steps or jumps. */
	public static void stonewallBracesWhileCrouching(GameTestHelper helper) {
		ServerPlayer player = mockVulnerablePlayer(helper);
		ItemStack chest = newArmor(ToolType.CHESTPLATE, "stonewall");
		TraitDispatch.tick(chest, player);
		helper.assertTrue(player.getActiveEffects().isEmpty() && player.getAttributeValue(Attributes.JUMP_STRENGTH) > 0,
				"standing changes nothing: " + player.getActiveEffects());

		player.setPose(Pose.CROUCHING);
		TraitDispatch.tick(chest, player);
		helper.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0, "speed: " + player.getAttributeValue(Attributes.MOVEMENT_SPEED));
		helper.assertTrue(player.getAttributeValue(Attributes.JUMP_STRENGTH) == 0, "jump: " + player.getAttributeValue(Attributes.JUMP_STRENGTH));
		float health = player.getHealth();
		freshHit(helper, player, helper.getLevel().damageSources().lava(), 10);
		helper.assertTrue(player.getHealth() == health, "lava did " + (health - player.getHealth()));
		freshHit(helper, player, helper.getLevel().damageSources().magic(), 10);
		helper.assertTrue(Math.abs(health - player.getHealth() - 2) < 0.01, "10 damage did " + (health - player.getHealth()));
		helper.succeed();
	}

	/** A crouched right-click turns stone, and only stone, into gold ore for 15 durability. */
	public static void midasTouchTurnsStoneToGoldOre(GameTestHelper helper) {
		ItemStack pickaxe = newTool(ToolType.PICKAXE, "midas_touch");
		ServerPlayer player = survivalPlayerHolding(helper, pickaxe);
		BlockPos stone = new BlockPos(0, 1, 0);
		BlockPos neighbour = new BlockPos(1, 1, 0);
		BlockPos dirt = new BlockPos(2, 1, 0);
		helper.setBlock(stone, Blocks.STONE);
		helper.setBlock(neighbour, Blocks.STONE);
		helper.setBlock(dirt, Blocks.DIRT);

		useOnBlock(helper, player, stone);
		helper.assertBlockPresent(Blocks.STONE, stone);

		player.setShiftKeyDown(true);
		player.setPose(Pose.CROUCHING);
		useOnBlock(helper, player, dirt);
		helper.assertBlockPresent(Blocks.DIRT, dirt);
		helper.assertTrue(pickaxe.getDamageValue() == 0, "neither click should cost anything");

		useOnBlock(helper, player, stone);
		helper.assertBlockPresent(Blocks.GOLD_ORE, stone);
		helper.assertBlockPresent(Blocks.STONE, neighbour);
		helper.assertTrue(pickaxe.getDamageValue() == 15, "it should cost 15, not " + pickaxe.getDamageValue());

		useOnBlock(helper, player, stone);
		helper.assertTrue(pickaxe.getDamageValue() == 15, "gold ore should cost nothing more");
		helper.succeed();
	}
}
