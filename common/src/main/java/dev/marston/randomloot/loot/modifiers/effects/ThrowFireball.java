package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.phys.Vec3;

public class ThrowFireball extends TraitAction {
	/** How far in front of the holder it starts, in blocks. */
	private static final double REACH = 2.5;
	private static final int MAX_POWER = 64;
	private static final String DAMAGE = "DAMAGE";

	private final LevelValue power;
	/** Durability a fire ball costs. Stored, so gear keeps the cost it was made with. */
	private final LevelValue damage;

	/** @param power the explosion's size, 1 for a ghast's */
	public ThrowFireball(Trigger trigger, LevelValue power) {
		super(trigger);
		this.power = power;
		this.damage = keptWhole("cost", DAMAGE, trigger.cost());
	}

	/** Gear keeps paying what it was made with. */
	@Override
	protected int cost() {
		return whole(this.damage);
	}

	/** From the holder, where they look or at the subject. */
	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		LivingEntity holder = event.holder();
		Vec3 aim = subject == holder ? holder.getLookAngle()
				: subject.getBoundingBox().getCenter().subtract(holder.getEyePosition()).normalize();
		LargeFireball fireball = new LargeFireball(event.level(), holder, aim, Math.min(whole(this.power), MAX_POWER));
		fireball.setPos(holder.getX() + aim.x * REACH, holder.getY(0.5D) + 0.5D, holder.getZ() + aim.z * REACH);
		event.level().addFreshEntity(fireball);
		return true;
	}
}
