package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Costs the gear extra durability, which Unbreaking gets its roll against. */
public class DamageItem extends TraitAction {
	private final LevelValue points;

	public DamageItem(Trigger trigger, LevelValue points) {
		super(trigger);
		this.points = points;
	}

	@Override
	protected void act(Event event, LivingEntity subject) {
		if (subject instanceof ServerPlayer player) {
			TraitDispatch.spendDurability(event.gear(), Math.round(at(this.points)), player,
					player.getEquipmentSlotForItem(event.gear()));
		}
	}
}
