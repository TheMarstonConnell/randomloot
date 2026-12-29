package dev.marston.randomloot.loot.modifiers.effects;

import com.google.gson.JsonParseException;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import net.minecraft.world.entity.LivingEntity;

/** Extra damage on a hit: a share of the weapon's attack damage, a flat amount, or both. */
public class BonusDamage extends TraitAction {
	private final LevelValue share;
	private final LevelValue amount;

	public BonusDamage(Trigger trigger, LevelValue share, boolean usesShare, LevelValue amount) {
		super(trigger);
		if (trigger.target() == Target.HOLDER) {
			throw new JsonParseException("it needs target: target or nearby_monsters");
		}
		if (usesShare) {
			trigger.requireWeapon();
		}
		this.share = share;
		this.amount = amount;
	}

	@Override
	protected void act(Event event, LivingEntity subject) {
		dealBonusDamage(subject, event.holder(), attackDamage(event.gear()) * at(this.share) + at(this.amount));
	}
}
