package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.advancements.ModCriteria;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import dev.marston.randomloot.loot.modifiers.UseModifier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class Teleport extends TraitEffect implements UseModifier {
	private final LevelValue distance;
	private final int cost;

	public Teleport(LevelValue distance, int cost) {
		this.distance = distance;
		this.cost = cost;
	}

	@Override
	public boolean use(Level level, Player player, InteractionHand hand) {
		Vec3 destination = player.position().add(player.getLookAngle().scale(at(this.distance)));

		BlockPos targetPos = BlockPos.containing(destination);
		BlockPos safePos = findSafeTeleportLocation(level, targetPos);

		// No safe landing spot: don't consume the use or award the use stat.
		if (safePos == null) {
			return false;
		}

		player.teleportTo(safePos.getX() + 0.5, safePos.getY(), safePos.getZ() + 0.5);

		((ServerLevel) level).sendParticles(ParticleTypes.PORTAL,
			player.getX(), player.getY() + 1, player.getZ(),
			32, 0.5, 0.5, 0.5, 0.1);

		TraitDispatch.spendDurability(player.getItemInHand(hand), this.cost, player, EquipmentSlot.MAINHAND);
		player.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.0f, 1.0f);

		ModCriteria.traitUsed(player, trait());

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

	@Override
	public boolean useAnywhere() {
		return true;
	}

}
