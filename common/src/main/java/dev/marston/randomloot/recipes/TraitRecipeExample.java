package dev.marston.randomloot.recipes;

import java.util.ArrayList;
import java.util.List;

import dev.marston.randomloot.items.ModItems;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.TraitEligibility;
import dev.marston.randomloot.loot.TraitGrant;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * One concrete use of a trait recipe, for a recipe viewer to draw: what goes in each
 * smithing slot, at the count it costs, and what comes out. A trait recipe itself only
 * says "any gear", which hides both the trait and the gear types it fits.
 */
public record TraitRecipeExample(ItemStack template, ItemStack base, ItemStack addition, ItemStack result) {

	/** True when this example puts the trait on, false when it takes it off. */
	public boolean adds() {
		return this.template.is(ModItems.MOD_ADD.get());
	}

	/**
	 * Every example of a recipe: adding the trait to plain gear of each type it fits, then
	 * taking it back off. A trait switched off in the server's config can only be taken off,
	 * and a trait id the registry does not know has no examples.
	 */
	public static List<TraitRecipeExample> of(TraitAdditionRecipe recipe) {
		Modifier trait = ModifierRegistry.getModifier(recipe.trait);
		if (trait == null) {
			return List.of();
		}

		List<TraitRecipeExample> adding = new ArrayList<>();
		List<TraitRecipeExample> removing = new ArrayList<>();
		for (ToolType type : ToolType.values()) {
			if (type == ToolType.NULL || !TraitEligibility.fits(type, trait)) {
				continue;
			}
			ItemStack plain = new ItemStack(type.isArmor() ? ModItems.ARMOR.get() : ModItems.TOOL.get());
			LootUtils.setToolType(plain, type);
			// Forced, because the gate would refuse a biome trait: example gear is from nowhere.
			ItemStack traited = TraitGrant.force(plain.copy(), trait).gear();

			if (TraitEligibility.enabled(recipe.trait)) {
				adding.add(example(recipe, ModItems.MOD_ADD.get(), plain, traited));
			}
			removing.add(example(recipe, ModItems.MOD_SUB.get(), traited, plain));
		}
		adding.addAll(removing);
		return adding;
	}

	private static TraitRecipeExample example(TraitAdditionRecipe recipe, Item template, ItemStack base,
			ItemStack result) {
		ItemStack templateStack = new ItemStack(template);
		return new TraitRecipeExample(templateStack, base,
				new ItemStack(recipe.additionItem(), recipe.additionCost(templateStack)), result);
	}
}
