package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.ChargeTracker;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierConstants;
import dev.marston.randomloot.loot.modifiers.Stored;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public class Combo extends TraitAction {
	private final LevelValue share;
	/** Seconds a combo stays open. Stored, so gear keeps the time it was made with. */
	private final LevelValue points;
	private final Stored<Long> charged = stored(ModifierConstants.CHARGED, 0L);

	public Combo(Trigger trigger, LevelValue share, LevelValue seconds) {
		super(trigger);
		this.share = share;
		this.points = keptWhole("seconds", ModifierConstants.POINTS, seconds);
	}

	@Override
	public Component writeDetailsToLore(Level level) {
		if (level != null && !unknown(this.points)) {
			float charge = ChargeTracker.getCharge(level, charged.get(), whole(this.points));

			String s = "Not Ready";
			if (charge < 1.0f) {
				s = "Ready";
			}

			return Modifier.makeComp(s, ChatFormatting.RED);
		}

		return null;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity hurtee) {
		Level level = hurtee.level();

		long time = level.getGameTime();

		boolean ready = false;
		if (ChargeTracker.getCharge(level, charged.get(), whole(this.points)) < 1.0f) {
			ready = dealBonusDamage(hurtee, event.holder(), weaponDamage(event) * at(this.share));

			Modifier.TrackEntityParticle(level, hurtee, ParticleTypes.CRIT);

		}

		this.charged.set(time);
		return ready;
	}
}
