package dev.marston.randomloot.gametest;

import static dev.marston.randomloot.gametest.GameTestHelpers.fall;
import static dev.marston.randomloot.gametest.GameTestHelpers.freshHit;
import static dev.marston.randomloot.gametest.GameTestHelpers.fuzzMob;
import static dev.marston.randomloot.gametest.GameTestHelpers.mockVulnerablePlayer;
import static dev.marston.randomloot.gametest.GameTestHelpers.newArmor;
import static dev.marston.randomloot.gametest.GameTestHelpers.newTool;
import static dev.marston.randomloot.gametest.GameTestHelpers.pickUp;
import static dev.marston.randomloot.gametest.GameTestHelpers.pickUpOrb;
import static dev.marston.randomloot.gametest.GameTestHelpers.removeFuzzArena;
import static dev.marston.randomloot.gametest.GameTestHelpers.resetFuzzArena;
import static dev.marston.randomloot.gametest.GameTestHelpers.withPack;
import static dev.marston.randomloot.gametest.GameTestHelpers.withTraits;
import static dev.marston.randomloot.gametest.GameTestHelpers.writePack;

import com.google.gson.JsonObject;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.modifiers.ArmorDispatcher;
import dev.marston.randomloot.loot.modifiers.HolderWatch;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.platform.GameHooks;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Random traits from {@link TraitFuzz}, together on real gear. */
public final class TraitFuzzGameTests {

	private TraitFuzzGameTests() {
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
}
