package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.ChargeTracker;
import dev.marston.randomloot.loot.modifiers.EntityHurtModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierConstants;
import dev.marston.randomloot.loot.modifiers.Stored;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public class Combo extends TraitEffect implements EntityHurtModifier {
	private final LevelValue share;
	/** Seconds a combo stays open. Stored, so gear keeps the time it was made with. */
	private final Stored<Integer> points;
	private final Stored<Long> charged = stored(ModifierConstants.CHARGED, 0L);

	public Combo(LevelValue share, int seconds) {
		this.share = share;
		this.points = shownAs("seconds", stored(ModifierConstants.POINTS, seconds));
	}

	@Override
	public Component writeDetailsToLore(Level level) {
		if (level != null) {
			float charge = ChargeTracker.getCharge(level, charged.get(), points.get());

			String s = "Not Ready";
			if (charge < 1.0f) {
				s = "Ready";
			}

			return Modifier.makeComp(s, ChatFormatting.RED);
		}

		return null;
	}

	@Override
	public void hurtEnemy(ItemStack itemstack, LivingEntity hurtee, LivingEntity hurter) {
		Level level = hurtee.level();

		long time = level.getGameTime();

		if (ChargeTracker.getCharge(level, charged.get(), points.get()) < 1.0f) {
			dealBonusDamage(hurtee, hurter, attackDamage(itemstack) * at(this.share));

			Modifier.TrackEntityParticle(level, hurtee, ParticleTypes.CRIT);

		}

		this.charged.set(time);
	}
}
