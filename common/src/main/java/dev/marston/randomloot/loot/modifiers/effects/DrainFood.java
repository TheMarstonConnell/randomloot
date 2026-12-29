package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;

/** Takes hunger points from a player. */
public class DrainFood extends TraitAction {
	private final LevelValue points;

	public DrainFood(Trigger trigger, LevelValue points) {
		super(trigger);
		this.points = points;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		if (subject instanceof Player player) {
			FoodData food = player.getFoodData();
			food.setFoodLevel(Math.max(0, food.getFoodLevel() - Math.round(at(this.points))));
			return true;
		}
		return false;
	}
}
