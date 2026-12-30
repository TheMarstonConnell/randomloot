package dev.marston.randomloot.loot.modifiers;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Changes the mining speed of a tool in a way that depends on who holds it. Asked on both sides. */
public interface HeldSpeedModifier {
	/** What the speed is multiplied by. */
	float heldSpeed(ItemStack tool, LivingEntity holder);

	/** Whether it ever is anything but 1. */
	default boolean changesHeldSpeed() {
		return true;
	}
}
