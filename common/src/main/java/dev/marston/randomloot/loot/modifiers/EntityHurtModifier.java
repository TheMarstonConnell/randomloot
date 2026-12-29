package dev.marston.randomloot.loot.modifiers;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public interface EntityHurtModifier {
	/**
	 * Called by {@link TraitDispatch#hit} after a melee hit with the gear has landed, on
	 * the server only. The hit's durability is the dispatch's to spend, and so is saving
	 * this trait if the hook changed what it stores.
	 */
	void hurtEnemy(ItemStack itemstack, LivingEntity hurtee, LivingEntity hurter);
}
