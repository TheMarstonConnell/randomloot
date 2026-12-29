package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.advancements.ModCriteria;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class Teleport extends TraitAction {
	private final LevelValue distance;

	public Teleport(Trigger trigger, LevelValue distance) {
		super(trigger);
		this.distance = distance;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		ServerLevel level = event.serverLevel();
		Vec3 destination = subject.position().add(subject.getLookAngle().scale(at(this.distance)));

		BlockPos targetPos = BlockPos.containing(destination);
		BlockPos safePos = findSafeTeleportLocation(level, targetPos);

		// No safe landing spot: don't consume the use or award the use stat.
		if (safePos == null) {
			return false;
		}

		subject.teleportTo(safePos.getX() + 0.5, safePos.getY(), safePos.getZ() + 0.5);

		level.sendParticles(ParticleTypes.PORTAL,
			subject.getX(), subject.getY() + 1, subject.getZ(),
			32, 0.5, 0.5, 0.5, 0.1);

		subject.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.0f, 1.0f);

		ModCriteria.traitUsed(event.holder(), trait());

		return true;
	}

	private BlockPos findSafeTeleportLocation(Level level, BlockPos target) {
		for (int yOffset = 0; yOffset >= -5; yOffset--) {
			BlockPos checkPos = target.offset(0, yOffset, 0);
			BlockState below = level.getBlockState(checkPos);
			BlockState at = level.getBlockState(checkPos.above());
			BlockState above = level.getBlockState(checkPos.above(2));

			if (below.isSolid() && at.isAir() && above.isAir()) {
				return checkPos.above();
			}
		}
		return null;
	}

}
