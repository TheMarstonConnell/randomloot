package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import org.jetbrains.annotations.Nullable;
import dev.marston.randomloot.loot.modifiers.BlockBreakModifier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;

public class PullDrops extends TraitAction {
	@Nullable
	private final ItemMatch items;

	/** @param items the drops it works on, or null for all of them */
	public PullDrops(Trigger trigger, @Nullable ItemMatch items) {
		super(trigger);
		this.items = items;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		LivingEntity holder = event.holder();
		BlockBreakModifier.forDropsAfter(100, event.serverLevel(), dropsAt(event, subject), item -> {
			if (this.items == null || this.items.matches(item.getItem())) {
				item.setPos(holder.position());
			}
		});
		return true;
	}

	/** Where the drops of what happened to {@code subject} land. */
	static BlockPos dropsAt(TraitEvent event, LivingEntity subject) {
		return event.blockPos() != null && subject == event.holder() ? event.blockPos() : subject.blockPosition();
	}
}
