package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Armor trait: while worn, nearby dropped items drift toward the wearer.
 */
public class PullItems extends TraitAction {
	/** Pull radius in blocks. */
	private final LevelValue radius;
	/** How much faster the items get each time, in blocks per tick. */
	private final LevelValue speed;

	public PullItems(Trigger trigger, LevelValue radius, LevelValue speed) {
		super(trigger);
		this.radius = radius;
		this.speed = speed;
	}


	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		ServerLevel level = event.serverLevel();
		List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, subject.getBoundingBox().inflate(at(this.radius)));

		for (ItemEntity item : items) {
			Vec3 toSubject = subject.position().add(0, subject.getBbHeight() / 2.0, 0).subtract(item.position());
			double dist = toSubject.length();

			// Inside arm's reach vanilla pickup takes over; don't jitter the item.
			if (dist < 1.0) {
				continue;
			}

			item.setDeltaMovement(item.getDeltaMovement().scale(0.8).add(toSubject.normalize().scale(at(this.speed))));
		}
		return !items.isEmpty();
	}
}
