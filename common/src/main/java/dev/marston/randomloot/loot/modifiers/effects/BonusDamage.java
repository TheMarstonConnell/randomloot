package dev.marston.randomloot.loot.modifiers.effects;

import com.google.gson.JsonParseException;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import java.util.Set;
import net.minecraft.world.entity.LivingEntity;

/** Extra damage on a hit: a share of the weapon's attack damage, a flat amount, or both. */
public class BonusDamage extends TraitAction {
	private final LevelValue share;
	private final LevelValue amount;

	public BonusDamage(Trigger trigger, LevelValue share, LevelValue amount) {
		super(trigger);
		if (!trigger.on().equals(Set.of(On.HIT)) || trigger.target() == Target.HOLDER) {
			throw new JsonParseException("bonus_damage works on hit, against the target or nearby monsters");
		}
		this.share = share;
		this.amount = amount;
	}

	@Override
	protected void act(Event event, LivingEntity subject) {
		dealBonusDamage(subject, event.holder(), attackDamage(event.gear()) * at(this.share) + at(this.amount));
	}
}
