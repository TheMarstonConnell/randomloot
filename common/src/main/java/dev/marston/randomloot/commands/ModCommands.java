package dev.marston.randomloot.commands;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;

import dev.marston.randomloot.loot.GearStats;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.TraitEligibility;
import dev.marston.randomloot.loot.TraitGrant;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import com.mojang.brigadier.CommandDispatcher;

import java.util.Locale;
import java.util.stream.Stream;

/**
 * Admin/debug commands for working with Random Loot gear:
 *
 * <pre>
 * /randomloot give &lt;type&gt;          - spawn a base (0 goodness) tool or armor piece
 * /randomloot trait add &lt;trait&gt;    - add a trait to the held gear (levels it if already present)
 * /randomloot trait remove &lt;trait&gt; - remove a trait from the held gear
 * /randomloot xp &lt;amount&gt;          - add XP to the held gear
 * </pre>
 */
public class ModCommands {

	private static final SuggestionProvider<CommandSourceStack> ADDABLE_TRAITS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
		if (!(ctx.getSource().entity() instanceof ServerPlayer player)) {
			return builder.buildFuture();
		}
		ItemStack held = player.getMainHandItem();
		if (!LootUtils.isLootGear(held)) {
			return builder.buildFuture();
		}
		return SuggestionContext.suggest(ModifierRegistry.getModifiers().values().stream()
				.filter(mod -> TraitEligibility.check(held, mod).allowed()).map(Modifier::tagName), builder);
	});

	private static final SuggestionProvider<CommandSourceStack> HELD_TRAITS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
		if (!(ctx.getSource().entity() instanceof ServerPlayer player)) {
			return builder.buildFuture();
		}
		// Raw tag keys, not getModifiers(): config-disabled traits should still be removable.
		return SuggestionContext
				.suggest(LootUtils.rawTraitNames(player.getMainHandItem()), builder);
	});

	private static final SuggestionProvider<CommandSourceStack> GEAR_TYPES = SuggestionProviders.serverOnly((server, ctx, builder) -> SuggestionContext
			.suggest(Stream.of(ToolType.values()).filter(t -> t != ToolType.NULL)
					.map(t -> t.name().toLowerCase(Locale.ROOT)), builder));

	/** Registers /randomloot; called from each loader's command-registration hook. */
	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		// A trait from a datapack is named by its id, and a word argument takes no colon.
		dispatcher.register(Commands.literal("randomloot")
				.requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
				.then(Commands.literal("give")
						.then(Commands.argument("type", StringArgument.word())
								.suggests(GEAR_TYPES)
								.executes(ctx -> give(ctx.getSource(), StringArgument.getString(ctx, "type")))))
				.then(Commands.literal("trait")
						.then(Commands.literal("add")
								.then(Commands.argument("trait", StringArgument.greedyString())
										.suggests(ADDABLE_TRAITS)
										.executes(ctx -> addTrait(ctx.getSource(),
												StringArgument.getString(ctx, "trait")))))
						.then(Commands.literal("remove")
								.then(Commands.argument("trait", StringArgument.greedyString())
										.suggests(HELD_TRAITS)
										.executes(ctx -> removeTrait(ctx.getSource(),
												StringArgument.getString(ctx, "trait"))))))
				.then(Commands.literal("xp")
						.then(Commands.argument("amount", IntegerArgument.integer(1))
								.executes(ctx -> addXp(ctx.getSource(),
										IntegerArgument.getInteger(ctx, "amount"))))));
	}

	private static int give(CommandSourceStack source, String typeName) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();

		ToolType type = Stream.of(ToolType.values())
				.filter(t -> t != ToolType.NULL && t.name().equalsIgnoreCase(typeName)).findFirst().orElse(null);
		if (type == null) {
			source.sendFailure(Component.literal("Unknown gear type: " + typeName));
			return 0;
		}

		ItemStack stack = LootUtils.buildTool(player, player.level(), player.blockPosition(), type, 0.0f);

		// Inventory.add drains the inserted stack, so grab the name first.
		Component name = stack.getDisplayName();

		if (!player.getInventory().add(stack)) {
			ItemEntity dropItem = new ItemEntity(EntityTypes.ITEM, player.level());
			dropItem.setItem(stack);
			dropItem.setPos(player.position());
			player.level().addFreshEntity(dropItem);
		}
		source.sendSuccess(() -> Component.literal("Spawned base ").append(type.displayName())
				.append(" ").append(name), true);
		return 1;
	}

	/**
	 * The held Random Loot tool/armor piece; if the main hand holds anything else, tells the
	 * source so and returns EMPTY.
	 */
	private static ItemStack heldGearOrFail(CommandSourceStack source) throws CommandSyntaxException {
		ItemStack held = source.getPlayerOrException().getMainHandItem();
		if (LootUtils.isLootGear(held)) {
			return held;
		}
		source.sendFailure(Component.literal("Hold a Random Loot tool or armor piece in your main hand."));
		return ItemStack.EMPTY;
	}

	private static int addTrait(CommandSourceStack source, String traitName) throws CommandSyntaxException {
		ItemStack held = heldGearOrFail(source);
		if (held.isEmpty()) {
			return 0;
		}

		Modifier mod = ModifierRegistry.getModifier(traitName);
		if (mod == null) {
			source.sendFailure(Component.literal("Unknown trait: " + traitName));
			return 0;
		}

		TraitGrant.Outcome outcome = TraitGrant.grant(held, mod, source.getLevel().getSeed());
		if (!outcome.granted()) {
			source.sendFailure(outcome.refusal());
			return 0;
		}

		boolean leveled = outcome.kind() == TraitGrant.Kind.LEVELED;
		// The trait as it was granted, not the registry's copy: Grace goes on under this
		// world's forger, and the registry's carries another.
		Component granted = outcome.trait().displayName();
		source.sendSuccess(() -> Component.literal(leveled ? "Leveled up " : "Added ").append(granted)
				.append(leveled ? " on " : " to ").append(held.getDisplayName()), true);
		return 1;
	}

	private static int removeTrait(CommandSourceStack source, String traitName) throws CommandSyntaxException {
		ItemStack held = heldGearOrFail(source);
		if (held.isEmpty()) {
			return 0;
		}

		Modifier mod = ModifierRegistry.getModifier(traitName);
		if (mod == null) {
			source.sendFailure(Component.literal("Unknown trait: " + traitName));
			return 0;
		}

		// No gate on the way out: a config-disabled trait is still on the item and
		// should still be removable.
		TraitGrant.Outcome outcome = TraitGrant.remove(held, mod);
		if (!outcome.changed()) {
			source.sendFailure(outcome.refusal());
			return 0;
		}

		source.sendSuccess(() -> Component.literal("Removed ").append(mod.displayName()).append(" from ")
				.append(held.getDisplayName()), true);
		return 1;
	}

	private static int addXp(CommandSourceStack source, int amount) throws CommandSyntaxException {
		ItemStack held = heldGearOrFail(source);
		if (held.isEmpty()) {
			return 0;
		}

		LootUtils.addXp(held, source.getPlayerOrException(), amount);

		int level = LootUtils.getLevel(held);
		int xp = LootUtils.getXP(held);
		int max = GearStats.maxXp(level);
		source.sendSuccess(() -> Component.literal("Added " + amount + " XP to ").append(held.getDisplayName())
				.append(" - now level " + level + " (" + xp + "/" + max + " XP)"), true);
		return 1;
	}
}
