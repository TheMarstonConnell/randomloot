package dev.marston.randomloot.loot.modifiers.effects;

import com.google.gson.JsonParseException;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Costs the gear extra durability, which Unbreaking gets its roll against. */
public class DamageItem extends TraitAction {
	private final LevelValue points;

	public DamageItem(Trigger trigger, LevelValue points) {
		super(trigger);
		if (trigger.target() != Target.HOLDER) {
			throw new JsonParseException("damage_item is for the holder's own gear");
		}
		this.points = points;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		if (subject instanceof ServerPlayer player) {
			TraitDispatch.spendDurability(event.gear(), Math.round(at(this.points)), player,
					player.getEquipmentSlotForItem(event.gear()));
			return true;
		}
		return false;
	}
}
