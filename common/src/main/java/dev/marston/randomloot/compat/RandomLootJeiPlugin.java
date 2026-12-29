package dev.marston.randomloot.compat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.items.ModItems;
import dev.marston.randomloot.recipes.TraitAdditionRecipe;
import dev.marston.randomloot.recipes.TraitRecipeExample;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IIngredientAcceptor;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.extensions.vanilla.smithing.ISmithingCategoryExtension;
import mezz.jei.api.registration.IVanillaCategoryExtensionRegistration;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Shows trait recipes in JEI's smithing category. Only JEI loads this class: NeoForge
 * finds it by the annotation, Fabric by the {@code jei_mod_plugin} entrypoint.
 */
@JeiPlugin
public class RandomLootJeiPlugin implements IModPlugin {

	@Override
	public Identifier getPluginUid() {
		return Identifier.fromNamespaceAndPath(RandomLoot.MODID, "jei");
	}

	@Override
	public void registerVanillaCategoryExtensions(IVanillaCategoryExtensionRegistration registration) {
		registration.getSmithingCategory().addExtension(TraitAdditionRecipe.class, new TraitExtension());
	}

	private static class TraitExtension implements ISmithingCategoryExtension<TraitAdditionRecipe> {

		/** Built once per recipe: some traits roll a value when granted, so a rebuilt example need not match. */
		private final Map<TraitAdditionRecipe, List<TraitRecipeExample>> examples = new ConcurrentHashMap<>();

		private List<TraitRecipeExample> examples(TraitAdditionRecipe recipe) {
			return this.examples.computeIfAbsent(recipe, TraitRecipeExample::of);
		}

		@Override
		public <T extends IIngredientAcceptor<T>> void setTemplate(TraitAdditionRecipe recipe, T slot) {
			// Distinct, so the slot lists two templates and not one per gear type.
			examples(recipe).stream().map(e -> e.template().getItem()).distinct().forEach(slot::add);
		}

		@Override
		public <T extends IIngredientAcceptor<T>> void setBase(TraitAdditionRecipe recipe, T slot) {
			examples(recipe).forEach(e -> slot.add(e.base()));
		}

		@Override
		public <T extends IIngredientAcceptor<T>> void setAddition(TraitAdditionRecipe recipe, T slot) {
			slot.add(new ItemStack(recipe.additionItem(), recipe.additionCount()));
		}

		@Override
		public <T extends IIngredientAcceptor<T>> void setOutput(TraitAdditionRecipe recipe, T slot) {
			examples(recipe).forEach(e -> slot.add(e.result()));
		}

		/**
		 * JEI cycles each slot on its own, and a focus narrows some slots and not others,
		 * so left alone the four can show a combination that is not a recipe. The gear slot
		 * leads and the other slots follow the example it belongs to.
		 */
		@Override
		public void onDisplayedIngredientsUpdate(TraitAdditionRecipe recipe, IRecipeSlotDrawable templateSlot,
				IRecipeSlotDrawable baseSlot, IRecipeSlotDrawable additionSlot, IRecipeSlotDrawable outputSlot,
				IFocusGroup focuses) {
			boolean byResult = focuses.getItemStackFocuses(RecipeIngredientRole.OUTPUT).findAny().isPresent();
			ItemStack lead = (byResult ? outputSlot : baseSlot).getDisplayedItemStack().orElse(ItemStack.EMPTY);

			TraitRecipeExample shown = find(recipe,
					e -> ItemStack.isSameItemSameComponents(byResult ? e.result() : e.base(), lead));
			if (shown == null) {
				return;
			}
			if (focuses.getItemStackFocuses(RecipeIngredientRole.INPUT)
					.anyMatch(focus -> isOtherTemplate(focus.getTypedValue().getIngredient(), shown))) {
				// The player asked about the other template, which undoes what this example does.
				TraitRecipeExample undone = find(recipe,
						e -> ItemStack.isSameItemSameComponents(e.base(), shown.result()));
				show(undone == null ? shown : undone, templateSlot, baseSlot, additionSlot, outputSlot);
				return;
			}
			show(shown, templateSlot, baseSlot, additionSlot, outputSlot);
		}

		@Nullable
		private TraitRecipeExample find(TraitAdditionRecipe recipe, Predicate<TraitRecipeExample> wanted) {
			return examples(recipe).stream().filter(wanted).findFirst().orElse(null);
		}

		private static boolean isOtherTemplate(ItemStack stack, TraitRecipeExample shown) {
			return stack.is((shown.adds() ? ModItems.MOD_SUB : ModItems.MOD_ADD).get());
		}

		private static void show(TraitRecipeExample shown, IRecipeSlotDrawable templateSlot,
				IRecipeSlotDrawable baseSlot, IRecipeSlotDrawable additionSlot, IRecipeSlotDrawable outputSlot) {
			templateSlot.createDisplayOverrides().add(shown.template());
			baseSlot.createDisplayOverrides().add(shown.base());
			additionSlot.createDisplayOverrides().add(shown.addition());
			outputSlot.createDisplayOverrides().add(shown.result());
		}
	}
}
