package dev.marston.randomloot.loot.modifiers.effects;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;

/** The blocks around a block that mining effects reach. None of these lists the block itself. */
final class BlockShapes {

	private BlockShapes() {
	}

	/**
	 * A square of {@code radius} around {@code center} in the plane the miner faces, repeated
	 * for {@code depth} layers away from them. A radius of 0 is a line.
	 */
	static List<BlockPos> area(BlockPos center, LivingEntity miner, int radius, int depth) {
		// The plane perpendicular to the look direction: horizontal when looking up or
		// down, else the vertical plane across the facing.
		boolean flat = Math.abs(miner.getXRot()) > 45;
		Direction.Axis outer = !flat && miner.getDirection().getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
		Direction.Axis inner = flat ? Direction.Axis.Z : Direction.Axis.Y;
		Direction away = !flat ? miner.getDirection() : miner.getXRot() > 0 ? Direction.DOWN : Direction.UP;
		List<BlockPos> positions = new ArrayList<>();
		for (int layer = 0; layer < depth; layer++) {
			for (int a = -radius; a <= radius; a++) {
				for (int b = -radius; b <= radius; b++) {
					if (layer != 0 || a != 0 || b != 0) {
						positions.add(center.relative(away, layer).relative(outer, a).relative(inner, b));
					}
				}
			}
		}
		return positions;
	}

	/**
	 * The blocks {@code part} accepts that connect to {@code origin}, nearest first.
	 *
	 * @param reach most steps from the origin
	 * @param max   most blocks
	 * @param up    follow a tree: up and sideways, also diagonally up, but never down
	 */
	static List<BlockPos> connected(BlockPos origin, int reach, int max, boolean up, Predicate<BlockPos> part) {
		List<BlockPos> found = new ArrayList<>();
		Set<BlockPos> seen = new HashSet<>(Set.of(origin));
		Queue<BlockPos> edge = new ArrayDeque<>(List.of(origin));
		for (int step = 0; step < reach && !edge.isEmpty(); step++) {
			for (int left = edge.size(); left > 0; left--) {
				for (BlockPos next : neighbors(edge.remove(), up)) {
					if (found.size() >= max) {
						return found;
					}
					if (seen.add(next) && part.test(next)) {
						found.add(next);
						edge.add(next);
					}
				}
			}
		}
		return found;
	}

	private static List<BlockPos> neighbors(BlockPos pos, boolean up) {
		List<BlockPos> neighbors = new ArrayList<>();
		for (Direction direction : Direction.values()) {
			if (!up || direction != Direction.DOWN) {
				neighbors.add(pos.relative(direction));
			}
			if (up && direction.getAxis().isHorizontal()) {
				neighbors.add(pos.above().relative(direction));
			}
		}
		return neighbors;
	}
}
