package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.advancements.ModCriteria;
import dev.marston.randomloot.loot.modifiers.ChargeTracker;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierConstants;
import dev.marston.randomloot.loot.modifiers.Stored;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public class Lightning extends TraitAction {
	/** Seconds to charge. Stored, so gear keeps the time it was made with. */
	private final LevelValue points;
	private final Stored<Long> charged = stored(ModifierConstants.CHARGED, 0L);

	public Lightning(Trigger trigger, LevelValue seconds) {
		super(trigger);
		this.points = keptWhole("seconds", ModifierConstants.POINTS, seconds);
	}

	@Override
	public Component writeDetailsToLore(Level level) {
		if (level != null && !unknown(this.points)) {
			float charge = ChargeTracker.getCharge(level, charged.get(), whole(this.points));

			String perc = String.format("%.0f%% Charged", charge * 100.0f);

			return Modifier.makeComp(perc, ChatFormatting.GREEN);
		}

		return null;
	}

	@Override
	protected boolean ready(TraitEvent event) {
		return ChargeTracker.getCharge(event.level(), charged.get(), whole(this.points)) >= 1.0f;
	}

	/** One charge strikes everybody the run is for. */
	@Override
	protected void ran(TraitEvent event) {
		this.charged.set(event.level().getGameTime());
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity hurtee) {
		LivingEntity hurter = event.holder();
		ServerLevel level = event.serverLevel();

		LightningBolt lb = new LightningBolt(EntityTypes.LIGHTNING_BOLT, level);
		lb.setPos(hurtee.position());
		if (hurter instanceof ServerPlayer) {
			lb.setCause((ServerPlayer) hurter);
		}

		// A real bolt strikes everything within 3 blocks - which, in melee, always
		// includes the wielder. Show the bolt but apply the strike to the target
		// alone. The primary hit has just started the target's damage cooldown, so
		// clear it or the lightning damage would be swallowed.
		lb.setVisualOnly(true);
		level.addFreshEntity(lb);
		hurtee.damageCooldownTime = 0;
		hurtee.thunderHit(level, lb);

		ModCriteria.traitUsed(hurter, trait());
		return true;
	}
}
