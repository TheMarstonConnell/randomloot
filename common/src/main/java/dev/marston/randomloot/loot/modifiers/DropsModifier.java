package dev.marston.randomloot.loot.modifiers;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;

/** Changes what a block the gear broke, or an entity it killed, is about to drop. */
public interface DropsModifier {
	/** The most stacks one effect can make of one drop. {@link TraitDispatch} limits all effects together. */
	int MAX_STACKS = 64;

	/** Returns the drops to use instead. {@code drops} is not to be changed. */
	List<ItemStack> changeDrops(TraitEvent event, List<ItemStack> drops);

	/**
	 * Whether a drop is a plain item. One with data of its own, such as a shulker box with
	 * something in it, is left alone: a second one would copy its contents, and another item
	 * in its place would lose them.
	 */
	static boolean isPlain(ItemStack drop) {
		return !drop.isEmpty() && drop.getComponentsPatch().isEmpty();
	}

	/** {@code count} of {@code item}, in stacks no larger than it stacks to. */
	static List<ItemStack> stacksOf(ItemStack item, long count) {
		int size = item.getMaxStackSize();
		long left = Math.min(count, (long) MAX_STACKS * size);
		List<ItemStack> stacks = new ArrayList<>();
		for (; left > 0; left -= size) {
			stacks.add(item.copyWithCount((int) Math.min(left, size)));
		}
		return stacks;
	}
}
