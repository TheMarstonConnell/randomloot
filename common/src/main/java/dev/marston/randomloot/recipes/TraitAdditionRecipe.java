package dev.marston.randomloot.recipes;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import org.jetbrains.annotations.Nullable;

import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.advancements.TraitObtainedTrigger;
import dev.marston.randomloot.items.ModItems;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.TraitEligibility;
import dev.marston.randomloot.loot.TraitGrant;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.RecipeCraftingHolder;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SmithingRecipeDisplay;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

public class TraitAdditionRecipe implements SmithingRecipe {
	final Holder<Item> additionItem;
	/** How many of {@link #additionItem} the add template needs and consumes. */
	final int additionCount;
	final Optional<Ingredient> template;
	final Optional<Ingredient> base;
	final String trait;
	/** The server's config toggle for the trait, on a recipe a client was sent; null on the server's own. */
	@Nullable
	private final Boolean enabledOnServer;
	@Nullable
	private PlacementInfo placementInfo;
	/**
	 * The seed of the server world this recipe last matched in, which is the world its
	 * next {@link #assemble} is for. One server has one seed, so it never changes once set.
	 */
	@Nullable
	private Long worldSeed;

	/** The recipe JSON's {@code "item"} object: the addition and how many of it adding costs. */
	private record Addition(Holder<Item> item, int count) {
	}

	// Reads {"id": <item>, "count": <int>} via Item.CODEC, which (unlike ItemStack.CODEC) does
	// NOT require item data-components to be bound. Recipes are parsed during datapack load,
	// before components are bound, so ItemStack.CODEC made every trait recipe fail to load with
	// "Item ... does not have components yet" -- which left the tool unplaceable in the smithing
	// table (no recipe contributed it to the SMITHING_BASE set). The same ordering is why the
	// count is only range-checked here and not against the item's max stack size (a component);
	// the trait_recipe_counts_load gametest covers that instead.
	private static final Codec<Addition> ADDITION_CODEC = RecordCodecBuilder.create(
			i -> i.group(
							Item.CODEC.fieldOf("id").forGetter(Addition::item),
							ExtraCodecs.intRange(1, Item.ABSOLUTE_MAX_STACK_SIZE).optionalFieldOf("count", 1)
									.forGetter(Addition::count)
					)
					.apply(i, Addition::new)
	);

	public static final MapCodec<TraitAdditionRecipe> CODEC = RecordCodecBuilder.mapCodec(
			builder -> builder.group(
							ADDITION_CODEC.fieldOf("item").forGetter(g -> new Addition(g.additionItem, g.additionCount)),
							Codec.STRING.fieldOf("trait").forGetter(g -> g.trait)
					)
					.apply(builder, (addition, trait) -> new TraitAdditionRecipe(addition.item(), addition.count(), trait))
	);
	public static final StreamCodec<RegistryFriendlyByteBuf, TraitAdditionRecipe> STREAM_CODEC = StreamCodec.composite(
			Item.STREAM_CODEC,
			c -> c.additionItem,
			ByteBufCodecs.VAR_INT,
			c -> c.additionCount,
			ByteBufCodecs.STRING_UTF8,
			c -> c.trait,
			// The config is a local file on each side, so a client can only learn the server's toggle here.
			ByteBufCodecs.BOOL,
			TraitAdditionRecipe::canAdd,
			TraitAdditionRecipe::new
	);

	public TraitAdditionRecipe(Holder<Item> additionItem, int additionCount, String traitIn) {
		this(additionItem, additionCount, traitIn, null);
	}

	private TraitAdditionRecipe(Holder<Item> additionItem, int additionCount, String traitIn,
			@Nullable Boolean enabledOnServer) {
		this.enabledOnServer = enabledOnServer;
		this.additionItem = additionItem;
		this.additionCount = additionCount;
		this.trait = ModifierRegistry.tagOf(traitIn);
		this.base = Optional.of(Ingredient.of(ModItems.TOOL.get(), ModItems.ARMOR.get()));
		this.template= Optional.of(Ingredient.of(ModItems.MOD_SUB.get(), ModItems.MOD_ADD.get()));
	}

	public Holder<Item> additionItem() {
		return this.additionItem;
	}

	/**
	 * Whether the server's config lets this recipe add its trait, on either side. A client
	 * knows the answer as of the last recipe sync: joining, or {@code /reload}.
	 */
	public boolean canAdd() {
		return this.enabledOnServer != null ? this.enabledOnServer : TraitEligibility.enabled(this.trait);
	}

	/** The count from the recipe JSON: what adding the trait costs. */
	public int additionCount() {
		return this.additionCount;
	}

	/**
	 * How many of the addition item this template needs in the slot and uses up. Adding
	 * pays the recipe's full count; stripping a trait back off costs a single item, so
	 * undoing Spelunking is not another 64 torches.
	 */
	public int additionCost(ItemStack template) {
		return template.is(ModItems.MOD_ADD.get()) ? this.additionCount : 1;
	}

	/**
	 * What a trait recipe does when its result leaves the table, by a click or a
	 * shift-click ({@link dev.marston.randomloot.platform.GameHook#SMITHING_TAKE}). Call
	 * it once per take, before the inputs shrink. Only the server records the recipe
	 * used, so on the client this does nothing.
	 */
	public static void onTake(SmithingMenu menu, Player player) {
		if (!(menu.getSlot(SmithingMenu.RESULT_SLOT).container instanceof RecipeCraftingHolder results)) {
			return;
		}
		RecipeHolder<?> used = results.getRecipeUsed();
		if (used == null || !(used.value() instanceof TraitAdditionRecipe recipe)) {
			return;
		}
		SmithingRecipeInput input = new SmithingRecipeInput(menu.getSlot(SmithingMenu.TEMPLATE_SLOT).getItem(),
				menu.getSlot(SmithingMenu.BASE_SLOT).getItem(), menu.getSlot(SmithingMenu.ADDITIONAL_SLOT).getItem());

		// A shift-click has already moved the taken stack into the inventory, out of
		// reach. The inputs are still whole and change to the same gear. Only a grant
		// obtains a trait; the Subtraction Template shares this recipe and takes one off.
		if (player instanceof ServerPlayer serverPlayer) {
			TraitGrant.Outcome outcome = recipe.change(input);
			if (outcome != null) {
				outcome.obtainedBy(serverPlayer, TraitObtainedTrigger.SOURCE_CRAFTED);
			}
		}

		// Vanilla's onTake shrinks every input by one; the rest of additionCost leaves the
		// addition slot here.
		int extra = recipe.additionCost(input.template()) - 1;
		if (extra > 0) {
			// No setChanged: vanilla's own shrink of this slot follows immediately and
			// re-runs createResult against the final contents.
			input.addition().shrink(extra);
		}
	}

	@Override
	public boolean matches(SmithingRecipeInput input, Level level) {

		if (!input.base().is(ModItems.TOOL.get()) && !input.base().is(ModItems.ARMOR.get())) {
			return false;
		}

		// Gear that is still rolling has no settled identity to smith against.
		if (LootUtils.isRolling(input.base())) {
			return false;
		}

		if (!input.addition().is(this.additionItem.value())) {
			return false;
		}

		// The count in the recipe JSON is the price. It used to be parsed and dropped, so
		// a single torch bought Spelunking; the preview now stays empty until the slot
		// holds enough to pay.
		if (input.addition().getCount() < additionCost(input.template())) {
			return false;
		}

		// An unknown/typo'd trait id (e.g. from a stale data pack) must not match, or the
		// recipe would consume the template + addition while producing an unchanged tool.
		Modifier modToAdd = ModifierRegistry.getModifier(this.trait);
		if (modToAdd == null) {
			return false;
		}

		// Adding runs the same gate as the case roll and /randomloot trait add: type,
		// biome, config toggle, compatibility and the level cap. Skipping any of them
		// here used to eat the template and the addition for an unchanged tool. The
		// subtraction template stays ungated so mismatched traits can always be stripped -
		// but the trait does have to be on the gear, or it has the same problem: the
		// materials are consumed and an identical item comes back.
		if (input.template().is(ModItems.MOD_ADD.get())) {
			TraitEligibility.Result verdict = TraitEligibility.check(input.base(), modToAdd);
			if (!verdict.allowed()) {
				RandomLoot.LOGGER.debug("Recipe blocked: {} cannot be added to this gear ({})", this.trait,
						verdict.verdict());
				return false;
			}
		} else if (input.template().is(ModItems.MOD_SUB.get())
				&& !LootUtils.hasRawTrait(input.base(), this.trait)) {
			return false;
		}

		if (!this.template.get().test(input.template())) {
			return false;
		}

		// assemble() is handed no level, so the match leaves it the world to forge for.
		if (level instanceof ServerLevel serverLevel) {
			this.worldSeed = serverLevel.getSeed();
		}
		return true;
	}

	/**
	 * What this recipe makes of its inputs: a copy of the base gear with the trait granted
	 * (Addition Template) or taken off (Subtraction Template), and what happened to it.
	 * Null when the recipe has nothing to do: a trait id the registry does not know, or a
	 * template that is neither of the two. {@link #matches} never accepts either.
	 */
	@Nullable
	private TraitGrant.Outcome change(SmithingRecipeInput input) {
		Modifier trait = ModifierRegistry.getModifier(this.trait);
		if (trait == null) {
			RandomLoot.LOGGER.warn("Unknown modifier trait in recipe: {}", this.trait);
			return null;
		}

		ItemStack result = LootUtils.CloneItem(input.base());
		TraitGrant.Outcome outcome;
		if (input.template().is(ModItems.MOD_ADD.get())) {
			outcome = TraitGrant.grant(result, trait, this.worldSeed);
		} else if (input.template().is(ModItems.MOD_SUB.get())) {
			outcome = TraitGrant.remove(result, trait);
		} else {
			return null;
		}

		// Stamped as the result is built, not as it is taken: nothing can get at the
		// stack a shift-click takes (see onTake), and the preview shows the name the
		// player will actually get. The table re-forges every trait the gear carries,
		// not only the one it grants. A refused change is no change: that gear goes
		// back exactly as it came.
		if (outcome.changed() && this.worldSeed != null) {
			TraitGrant.restamp(result, this.worldSeed);
		}

		return outcome;
	}

	@Override
	public ItemStack assemble(SmithingRecipeInput input) {
		TraitGrant.Outcome outcome = change(input);
		return outcome == null ? LootUtils.CloneItem(input.base()) : outcome.gear();
	}

	@Override
	public String group() {
		return "";
	}

	@Override
	public boolean showNotification() {
		return true;
	}

	@Override
	public Optional<Ingredient> templateIngredient() {
		return this.template;
	}

	@Override
	public Ingredient baseIngredient() {
		return this.base.get();
	}

	@Override
	public Optional<Ingredient> additionIngredient() {
		return Optional.of(Ingredient.of(this.additionItem.value()));
	}

	@Override
	public @NotNull RecipeSerializer<TraitAdditionRecipe> getSerializer() {
		return Recipies.TRAIT_ADDITION_RECIPE.get();
	}

	@Override
	public PlacementInfo placementInfo() {
		if (this.placementInfo == null) {
			this.placementInfo = PlacementInfo.createFromOptionals(List.of(templateIngredient(), Optional.of(baseIngredient()), additionIngredient()));
		}

		return this.placementInfo;
	}

	/**
	 * One entry per template, because they cost different amounts: adding shows the
	 * recipe's count on the addition, removing shows a single item.
	 */
	@Override
	public List<RecipeDisplay> display() {
		return List.of(displayFor(ModItems.MOD_ADD.get(), this.additionCount), displayFor(ModItems.MOD_SUB.get(), 1));
	}

	private RecipeDisplay displayFor(Item template, int cost) {
		return new SmithingRecipeDisplay(
				new SlotDisplay.ItemSlotDisplay(template),
				baseIngredient().display(),
				new SlotDisplay.ItemStackSlotDisplay(
						new ItemStackTemplate(this.additionItem, cost, DataComponentPatch.EMPTY)),
				baseIngredient().display(),
				new SlotDisplay.ItemSlotDisplay(Items.SMITHING_TABLE)
		);
	}
}
