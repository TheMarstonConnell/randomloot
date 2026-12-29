package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.BlockBreakModifier;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

public class MineArea extends TraitEffect implements BlockBreakModifier {
	private final int radius;

	public MineArea(int radius) {
		this.radius = radius;
	}

	private List<BlockPos> positionsAround(BlockPos center, ServerPlayer player) {
		// The plane perpendicular to the look direction: horizontal when looking up or
		// down, else the vertical plane across the facing.
		boolean flat = Math.abs(player.getXRot()) > 45;
		Direction.Axis outer = !flat && player.getDirection().getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
		Direction.Axis inner = flat ? Direction.Axis.Z : Direction.Axis.Y;

		List<BlockPos> positions = new ArrayList<>();
		for (int a = -this.radius; a <= this.radius; a++) {
			for (int b = -this.radius; b <= this.radius; b++) {
				if (a != 0 || b != 0) {
					positions.add(center.relative(outer, a).relative(inner, b));
				}
			}
		}
		return positions;
	}

	@Override
	public void startBreak(ItemStack itemstack, BlockState broken, BlockPos pos, LivingEntity p) {
		if (!(p instanceof ServerPlayer player) || !player.isCrouching()) {
			return;
		}

		BlockBreakModifier.breakAlso(itemstack, positionsAround(pos, player), player, itemstack::isCorrectToolForDrops);
	}

}
