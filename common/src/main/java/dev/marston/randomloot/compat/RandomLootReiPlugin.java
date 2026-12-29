package dev.marston.randomloot.compat;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import dev.marston.randomloot.recipes.TraitAdditionRecipe;
import dev.marston.randomloot.recipes.TraitRecipeExample;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.plugins.REICommonPlugin;
import me.shedaniel.rei.api.common.registry.display.ServerDisplayRegistry;
import me.shedaniel.rei.api.common.util.EntryIngredients;
import me.shedaniel.rei.plugin.common.displays.DefaultSmithingDisplay;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;

/**
 * Shows trait recipes in REI's smithing category. Only REI loads this class: Fabric by
 * the {@code rei_common} entrypoint, NeoForge through an annotated subclass. REI builds
 * its displays on the server and sends them to clients.
 */
public class RandomLootReiPlugin implements REICommonPlugin {

	@Override
	public void registerDisplays(ServerDisplayRegistry registry) {
		registry.beginRecipeFiller(TraitAdditionRecipe.class)
				.filterType(RecipeType.SMITHING)
				.fillMultiple(RandomLootReiPlugin::displays);
	}

	/** One display for adding the trait and one for taking it off: they cost different amounts. */
	private static List<DefaultSmithingDisplay> displays(RecipeHolder<TraitAdditionRecipe> recipe) {
		List<TraitRecipeExample> examples = TraitRecipeExample.of(recipe.value());
		return Stream.of(true, false)
				.map(adds -> examples.stream().filter(e -> e.adds() == adds).toList())
				.filter(group -> !group.isEmpty())
				.map(group -> display(recipe, group))
				.toList();
	}

	private static DefaultSmithingDisplay display(RecipeHolder<?> recipe, List<TraitRecipeExample> group) {
		TraitRecipeExample first = group.getFirst();
		// ofItemStacks even for one stack: the overloads of EntryIngredients.of name an
		// Architectury class, which is not on our compile classpath.
		List<EntryIngredient> inputs = List.of(EntryIngredients.ofItemStacks(List.of(first.template())),
				EntryIngredients.ofItemStacks(group.stream().map(TraitRecipeExample::base).toList()),
				EntryIngredients.ofItemStacks(List.of(first.addition())));
		// Parallel to the gear above, so REI cycles a piece of gear and its result together.
		EntryIngredient results = EntryIngredients.ofItemStacks(group.stream().map(TraitRecipeExample::result).toList());
		return new DefaultSmithingDisplay(inputs, List.of(results),
				Optional.of(recipe.id().identifier()));
	}
}
