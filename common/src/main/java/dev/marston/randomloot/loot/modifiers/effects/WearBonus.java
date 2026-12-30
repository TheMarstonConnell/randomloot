package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.HeldSpeedModifier;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.StatsModifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public class WearBonus extends TraitAction implements StatsModifier, HeldSpeedModifier {
	private final LevelValue damage;
	private final LevelValue speed;

	/**
	 * @param damage share of the attack damage added when the gear is about to break
	 * @param speed  the same for dig speed
	 */
	public WearBonus(Trigger trigger, LevelValue damage, LevelValue speed) {
		super(trigger);
		this.damage = damage;
		this.speed = speed;
	}

	/** How much of its durability the gear has used up, from 0 to 1. */
	private static float wornShare(ItemStack s) {
		float max = s.getMaxDamage();
		return max <= 0 ? 0.0f : s.getDamageValue() / max;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity hurtee) {
		// Rounded through 1 + x and back, as before the shrink, so the bonus stays the same float.
		float multiplier = 1.0f + wornShare(event.gear()) * at(this.damage);
		return dealBonusDamage(hurtee, event.holder(), weaponDamage(event) * (multiplier - 1.0f));
	}

	@Override
	public float getStats(ItemStack itemstack) {
		return this.speed.isLive() ? 1.0f : 1.0f + wornShare(itemstack) * at(this.speed);
	}

	@Override
	public boolean changesHeldSpeed() {
		return this.speed.isLive();
	}

	@Override
	public float heldSpeed(ItemStack tool, LivingEntity holder) {
		return this.speed.isLive() ? 1.0f + wornShare(tool) * at(this.speed) : 1.0f;
	}
}
