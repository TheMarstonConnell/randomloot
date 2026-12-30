package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** Rewards a full stomach: mines faster and hits harder. A hungry player can be made to mine slower instead. */
public class WellFed extends TraitAction {
	private final LevelValue share;
	private final LevelValue hunger;
	private final boolean slowWhenHungry;

	/** @param hunger the food, from 0 to 20, from which somebody counts as well fed */
	public WellFed(Trigger trigger, LevelValue share, LevelValue hunger, boolean slowWhenHungry) {
		super(trigger);
		this.share = share;
		this.hunger = hunger;
		this.slowWhenHungry = slowWhenHungry;
	}

	private boolean isWellFed(LivingEntity entity) {
		// Somebody without a stomach is always well fed.
		return !(entity instanceof Player player) || player.getFoodData().getFoodLevel() >= at(this.hunger);
	}

	/** Deals bonus damage to somebody else, and changes how fast the holder mines. */
	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		boolean fed = isWellFed(event.holder());
		if (subject != event.holder()) {
			// Being hungry cannot weaken a hit that has landed, so that only slows mining.
			return fed && dealBonusDamage(subject, event.holder(), weaponDamage(event) * at(this.share));
		}
		if (!(subject instanceof Player player) || !fed && !this.slowWhenHungry) {
			return false;
		}
		// Renewed every tick while held; anything else happens once, so it lasts a while.
		int ticks = event.on() == TraitEvent.On.HOLD ? 2 : 100;
		player.addEffect(new MobEffectInstance(fed ? MobEffects.HASTE : MobEffects.MINING_FATIGUE, ticks, 0, true, false));
		return true;
	}
}
