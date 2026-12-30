package dev.marston.randomloot.loot.modifiers.effects;

import net.minecraft.world.entity.LivingEntity;
import dev.marston.randomloot.loot.modifiers.HeldSpeedModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.StatsModifier;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.world.item.ItemStack;

/** Raises a tool's dig speed, or an armor piece's defense, by a share of what it is. */
public class StatBoost extends TraitEffect implements StatsModifier, HeldSpeedModifier {
	private final LevelValue share;

	public StatBoost(LevelValue share) {
		this.share = share;
	}

	@Override
	public float getStats(ItemStack gear) {
		return this.share.isLive() ? 1.0f : 1.0f + at(this.share);
	}

	@Override
	public boolean changesHeldSpeed() {
		return this.share.isLive();
	}

	@Override
	public float heldSpeed(ItemStack tool, LivingEntity holder) {
		return this.share.isLive() ? 1.0f + at(this.share) : 1.0f;
	}
}
