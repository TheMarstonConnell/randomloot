package dev.marston.randomloot.gametest;

import dev.marston.randomloot.stats.ModStat;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.items.ModItems;
import dev.marston.randomloot.loot.GearTags;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.NameGenerator;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.TraitGrant;
import dev.marston.randomloot.loot.modifiers.HolderWatch;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import dev.marston.randomloot.loot.modifiers.TraitLoader;
import dev.marston.randomloot.recipes.TraitAdditionRecipe;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.ParseContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.io.FileUtils;
import org.jetbrains.annotations.Nullable;

/** What more than one file of gametests needs. */
public final class GameTestHelpers {

	private GameTestHelpers() {
	}

	/** A Grace (dirt_place) as gear from some other world might carry it, credited to a made-up forger. */
	static Modifier graceOf(String forger) {
		CompoundTag stored = ModifierRegistry.getModifier("dirt_place").toNBT();
		stored.putString("name", forger + "'s Grace");
		return ModifierRegistry.loadModifier("dirt_place", stored);
	}

	/** DirtPlace's name in a world with this seed: its temperate forger's Grace. */
	static String worldGrace(long seed) {
		// 0.5f is the temperate band DirtPlace asks for.
		return NameGenerator.forgerForWorld(seed, 0.5f) + "'s Grace";
	}

	/** The name of the trait as the gear carries it, level included, or "nothing". */
	static String traitName(ItemStack gear, String tagName) {
		return LootUtils.getModifiers(gear).stream().filter(m -> m.tagName().equals(tagName)).map(Modifier::name)
				.findFirst().orElse("nothing");
	}

	/** Gear of the given type at goodness 4 with the given traits, put into its reveal roll if asked. */
	static ItemStack gear(GameTestHelper helper, ToolType type, boolean rolling, String... traits) {
		ItemStack gear = type.isArmor() ? newArmor(type, traits) : newTool(type, traits);
		LootUtils.setStats(gear, 4.0f);
		if (rolling) {
			LootUtils.startRoll(gear, helper.getLevel().getGameTime() + LootUtils.ROLL_TICKS);
		}
		return gear;
	}

	/** Catches a cod, breeds two cows and buys an emerald, as far as the game's own bookkeeping goes. */
	static void doDeeds(GameTestHelper helper, ServerPlayer player) {
		CriteriaTriggers.FISHING_ROD_HOOKED.trigger(player, new ItemStack(Items.FISHING_ROD),
				new FishingHook(player, helper.getLevel(), 0, 0), List.of(new ItemStack(Items.COD)));
		Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
		CriteriaTriggers.BRED_ANIMALS.trigger(player, cow, cow, null);
		CriteriaTriggers.TRADE.trigger(player, helper.spawn(EntityTypes.VILLAGER, new BlockPos(1, 2, 1)),
				new ItemStack(Items.EMERALD, 2));
	}

	static CompoundTag storedTrait(ItemStack gear, String tagName) {
		return GearTags.read(gear, Modifier.MODTAG).getCompoundOrEmpty(tagName);
	}

	/** Attributes live in the vanilla component now, refreshed by LootUtils.refreshDerivedComponents. */
	static ItemAttributeModifiers heldAttributes(ItemStack stack) {
		return stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
	}

	/**
	 * A mock player that can actually be hurt: survival-ish abilities, and its
	 * fake connection acknowledged as loaded - ServerPlayer.isInvulnerableTo
	 * returns true until hasClientLoaded(), which a mock connection never
	 * reaches on its own.
	 */
	static ServerPlayer mockVulnerablePlayer(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.getAbilities().instabuild = false;
		player.getAbilities().invulnerable = false;
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		return player;
	}

	/** A fresh Random Tool of the given type, carrying the given traits. */
	static ItemStack newTool(ToolType type, String... traits) {
		ItemStack tool = new ItemStack(ModItems.TOOL.get());
		LootUtils.setToolType(tool, type);
		return withTraits(tool, traits);
	}

	/** A fresh Random Armor piece of the given type (first texture set), carrying the given traits. */
	static ItemStack newArmor(ToolType type, String... traits) {
		ItemStack piece = new ItemStack(ModItems.ARMOR.get());
		LootUtils.setToolType(piece, type);
		LootUtils.setTexture(piece, 0);
		return withTraits(piece, traits);
	}

	/** Forces each trait onto the gear, past the gate, and returns the gear. */
	static ItemStack withTraits(ItemStack gear, String... traits) {
		for (String trait : traits) {
			TraitGrant.force(gear, ModifierRegistry.getModifier(trait));
		}
		return gear;
	}

	/** PvP (a game rule in 26.x) is off by default and gates ServerPlayer.hurtServer. */
	static void enablePvp(GameTestHelper helper) {
		helper.getLevel().getGameRules().set(GameRules.PVP, true, helper.getLevel().getServer());
	}

	/** The gear with the given trait leveled to its max. */
	static ItemStack maxed(ItemStack gear, String trait) {
		Modifier mod = ModifierRegistry.getModifier(trait);
		// First add lands at the base level; every repeat levels it up until maxed.
		for (int i = 0; i < 16; i++) {
			TraitGrant.force(gear, mod);
		}
		return gear;
	}

	/** Hurts the wearer once with full effect: no i-frames, health reset so they never die. */
	static void freshHit(GameTestHelper helper, ServerPlayer wearer, DamageSource source, float damage) {
		wearer.setHealth(wearer.getMaxHealth());
		wearer.damageCooldownTime = 0;
		helper.hurt(wearer, source, damage);
	}

	static boolean tableOffers(ItemStack stack, Holder<Enchantment> wanted, Holder<Enchantment> other) {
		return EnchantmentHelper
				.getAvailableEnchantmentResults(30, stack, Stream.of(wanted, other)).stream()
				.anyMatch(instance -> instance.enchantment() == wanted);
	}

	static void useOnBlock(GameTestHelper helper, ServerPlayer player, BlockPos relative) {
		BlockPos absolute = helper.absolutePos(relative);
		var hit = new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false);
		player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(),
				InteractionHand.MAIN_HAND, hit);
	}

	/** What an anvil offers for the two inputs. */
	static ItemStack anvilResult(GameTestHelper helper, ServerPlayer player, ItemStack left, ItemStack right) {
		var menu = new AnvilMenu(1, player.getInventory(),
				ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(BlockPos.ZERO)));
		menu.getSlot(0).set(left);
		menu.getSlot(1).set(right);
		menu.createResult();
		return menu.getSlot(2).getItem();
	}

	/** The vanilla loot table at the path, which has to exist. */
	static LootTable lootTable(GameTestHelper helper, String path) {
		LootTable table = helper.getLevel().getServer().reloadableRegistries()
				.getLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.withDefaultNamespace(path)));
		helper.assertTrue(table != LootTable.EMPTY, path + " loot table should exist");
		return table;
	}

	/**
	 * Raises a shield that blocks this share of a hit. It has no raise delay: a mock player
	 * is never ticked, so the vanilla quarter second would never pass.
	 */
	static void raiseShield(GameTestHelper helper, ServerPlayer wearer, float share) {
		ItemStack shield = new ItemStack(Items.SHIELD);
		shield.set(DataComponents.BLOCKS_ATTACKS, new BlocksAttacks(0.0f, 1.0f,
				List.of(new BlocksAttacks.DamageReduction(90.0f, Optional.empty(), 0.0f, share)),
				BlocksAttacks.ItemDamageFunction.DEFAULT, Optional.empty(), Optional.empty(), Optional.empty()));
		wearer.setItemInHand(InteractionHand.OFF_HAND, shield);
		wearer.startUsingItem(InteractionHand.OFF_HAND);
		helper.assertTrue(wearer.isBlocking(), "the shield should be up");
	}

	static void assertAdvancementDone(GameTestHelper helper, ServerPlayer player, String id) {
		helper.assertTrue(advancementDone(helper, player, id), "gameplay sequence should complete advancement: " + id);
	}

	static boolean advancementDone(GameTestHelper helper, ServerPlayer player, String id) {
		var advancement = helper.getLevel().getServer().getAdvancements()
				.get(Identifier.fromNamespaceAndPath(RandomLoot.MODID, id));
		helper.assertTrue(advancement != null, "advancement should be loaded: " + id);
		return player.getAdvancements().getOrStartProgress(advancement).isDone();
	}

	static boolean hasTrait(ItemStack tool, String tagName) {
		return LootUtils.getModifiers(tool).stream().anyMatch(m -> m.tagName().equals(tagName));
	}

	/** The datapack's recipe for a trait, as loaded. */
	static TraitAdditionRecipe traitRecipe(GameTestHelper helper, String trait) {
		Identifier id = Identifier.fromNamespaceAndPath(RandomLoot.MODID, "trait_" + trait);
		return helper.getLevel().recipeAccess().getRecipes().stream()
				.filter(h -> h.id().identifier().equals(id) && h.value() instanceof TraitAdditionRecipe)
				.map(h -> (TraitAdditionRecipe) h.value())
				.findFirst()
				.orElseThrow(() -> helper.assertionException(Component.literal("trait recipe should load: " + id)));
	}

	/** A smithing table with the given inputs in it, opened by the player. */
	static SmithingMenu openSmithing(GameTestHelper helper, ServerPlayer player, ItemStack template,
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

	/** Runs {@code body} with the pack's traits in play over the running server's own, then restores those. */
	static void withPack(GameTestHelper helper, Path root, Runnable body) {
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

	/** Out of reach of the other tests, which run next to this one: an effect goes up to 64 blocks. */
	static BlockPos fuzzFloor(GameTestHelper helper) {
		return helper.absolutePos(BlockPos.ZERO).above(200);
	}

	/** Removes what a round left behind, before it gets to tick. */
	static void clearFuzzArena(GameTestHelper helper) {
		BlockPos floor = fuzzFloor(helper);
		for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-7, -5, -7), floor.offset(7, 8, 7))) {
			helper.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
		}
		helper.getLevel().getEntities((Entity) null, new AABB(floor).inflate(100), e -> !(e instanceof ServerPlayer))
				.forEach(Entity::discard);
	}

	/** Also what effects with a long reach left farther out. */
	static void removeFuzzArena(GameTestHelper helper) {
		clearFuzzArena(helper);
		ServerLevel level = helper.getLevel();
		BlockPos floor = fuzzFloor(helper);
		for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-70, -70, -70), floor.offset(70, 70, 70))) {
			if (level.isLoaded(pos) && !level.getBlockState(pos).isAir()) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
			}
		}
	}

	static BlockPos resetFuzzArena(GameTestHelper helper) {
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

	static LivingEntity fuzzMob(GameTestHelper helper, BlockPos feet) {
		LivingEntity cow = helper.spawn(EntityTypes.COW, BlockPos.ZERO);
		cow.setPos(Vec3.atBottomCenterOf(feet));
		return cow;
	}

	static void pickUp(ServerPlayer player, ItemStack stack) {
		ItemEntity item = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), stack);
		item.playerTouch(player);
		item.discard();
	}

	static void pickUpOrb(ServerPlayer player, int value) {
		player.takeXpDelay = 0;
		ExperienceOrb orb = new ExperienceOrb(player.level(), player.getX(), player.getY(), player.getZ(), value);
		orb.playerTouch(player);
		orb.discard();
	}

	/** Lets the player come down after falling this far. */
	static void fall(ServerPlayer player, float distance) {
		player.setOnGround(false);
		player.fallDistance = distance;
		HolderWatch.tick(player);
		player.fallDistance = 0;
		player.setOnGround(true);
		HolderWatch.tick(player);
	}

	/** Eats a loaf from the off hand, bite by bite. */
	static void eatBread(ServerPlayer player) {
		player.getFoodData().setFoodLevel(10);
		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.BREAD));
		player.startUsingItem(InteractionHand.OFF_HAND);
		for (int i = 0; i < 40 && player.isUsingItem(); i++) {
			player.doTick();
		}
	}

	static int counter(ItemStack gear, String trait, String name) {
		return storedTrait(gear, trait).getCompoundOrEmpty("counters").getIntOr(name, 0);
	}

	/** A datapack folder. Takes a path under {@code data/} and that file's text, any number of times. */
	static Path writePack(String... pathsAndTexts) {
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

	/** Builds one creative tab's contents, as the client does when the creative inventory opens. */
	static CreativeModeTab buildCreativeTab(GameTestHelper helper, ResourceKey<CreativeModeTab> key) {
		CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(key);
		tab.buildContents(new CreativeModeTab.ItemDisplayParameters(helper.getLevel().enabledFeatures(), true,
				helper.getLevel().registryAccess()));
		return tab;
	}

	/** 26.4: Commands keeps no dispatcher; parse through the server's tree, then execute. */
	static int execute(Commands commands, CommandSourceStack source, String command)
			throws CommandSyntaxException {
		return commands.parseBox().parse(command, ParseContext.of(source)).unpack().executeAll(source,
				(ctx, success, result) -> {
				});
	}

	static int run(Commands commands, CommandSourceStack source, String command) {
		try {
			return execute(commands, source, command);
		} catch (CommandSyntaxException e) {
			throw new IllegalStateException("command failed to parse: " + command, e);
		}
	}

	/** A survival mock player holding the given stack in the main hand. */
	static ServerPlayer survivalPlayerHolding(GameTestHelper helper, ItemStack held) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
		player.setItemInHand(InteractionHand.MAIN_HAND, held);
		return player;
	}

	/** Puts gear with the trait in the player's hand, with {@code saved} changed in what it stores. */
	static ItemStack oldGear(ServerPlayer player, ToolType type, String trait, Consumer<CompoundTag> saved) {
		ItemStack gear = newTool(type, trait);
		GearTags.mutate(gear, Modifier.MODTAG, traits -> {
			CompoundTag tag = traits.getCompoundOrEmpty(trait).copy();
			saved.accept(tag);
			traits.put(trait, tag);
		});
		player.setItemInHand(InteractionHand.MAIN_HAND, gear);
		return gear;
	}

	static void rightClick(GameTestHelper helper, ServerPlayer player, @Nullable BlockPos target) {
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

	static void assertStat(GameTestHelper helper, ServerPlayer player, ModStat stat, int expected) {
		helper.assertTrue(stat.get(player) == expected,
				"the stat " + stat.id() + " should be " + expected + ", got " + stat.get(player));
	}
}
