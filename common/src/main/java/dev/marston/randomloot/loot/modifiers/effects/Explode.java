package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.ModifierConstants;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level.ExplosionInteraction;
import net.minecraft.world.phys.Vec3;

public class Explode extends TraitAction {
	/** Blast size. Stored, so gear keeps the size it was made with. */
	/** Past this the blast alone would hold up the server. */
	private static final float MAX_POWER = 128;
	private final LevelValue power;

	public Explode(Trigger trigger, LevelValue power) {
		super(trigger);
		this.power = kept("power", ModifierConstants.POWER, power);
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		Vec3 pos = event.at(subject);
		if (event.block() != null) {
			// The block's corner, which is where this trait has always gone off.
			pos = pos.subtract(0.5, 0, 0.5);
		}
		// The holder caused it, which also keeps them out of its damage.
		LivingEntity holder = event.holder();
		event.level().explode(holder, Explosion.getDefaultDamageSource(event.level(), holder), null, pos.x, pos.y + 0.5,
				pos.z, Math.min(at(this.power), MAX_POWER), false, ExplosionInteraction.TNT);
		return true;
	}
}
