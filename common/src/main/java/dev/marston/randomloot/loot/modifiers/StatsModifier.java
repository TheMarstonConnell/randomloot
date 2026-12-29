package dev.marston.randomloot.loot.modifiers;

import net.minecraft.world.item.ItemStack;

public interface StatsModifier {
	public float getStats(ItemStack itemstack);

}
