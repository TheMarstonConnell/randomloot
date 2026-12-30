package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import org.jetbrains.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Turns the event's block, or the one somebody stands on, and those around it into another block. */
public class ChangeBlocks extends TraitAction {
	@Nullable
	private final BlockMatch blocks;
	private final BlockMatch except;
	private final Block into;
	private final LevelValue radius;
	private final LevelValue max;

	/**
	 * @param blocks what it changes, or null for anything but air
	 * @param radius how many blocks around the first one, 0 for that one alone
	 * @param max    most blocks one run changes
	 */
	public ChangeBlocks(Trigger trigger, @Nullable BlockMatch blocks, BlockMatch except, Block into, LevelValue radius,
			LevelValue max) {
		super(trigger);
		this.blocks = blocks;
		this.except = except;
		this.into = into;
		this.radius = radius;
		this.max = max;
	}

	/** Whether the holder may turn {@code state} into {@code into}. Never something with contents, or what cannot be broken. */
	static boolean mayChange(TraitEvent event, BlockPos pos, BlockState state, Block into) {
		ServerLevel level = event.serverLevel();
		return !state.is(into) && !state.hasBlockEntity() && state.getDestroySpeed(level, pos) >= 0
				&& into.withPropertiesOf(state).canSurvive(level, pos)
				&& (!(event.holder() instanceof Player player) || player.mayBuild() && level.mayInteract(player, pos));
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		BlockPos center = event.blockAt(subject);
		BlockState first = event.stateAt(subject);
		return toBlock(event, subject, () -> change(event, center, first));
	}

	/** @param first what is at {@code center}, or was before the player broke it */
	private boolean change(TraitEvent event, BlockPos center, BlockState first) {
		ServerLevel level = event.serverLevel();
		int radius = Math.min(whole(this.radius), BreakBlocks.MAX_AREA);
		int left = Math.min(whole(this.max), BreakBlocks.MAX_BLOCKS);
		boolean changed = false;
		// Nearest first, for when there are more than the most.
		for (BlockPos pos : BlockPos.withinBoxByManhattanDistance(center, radius, radius, radius)) {
			if (left <= 0) {
				break;
			}
			if (!level.isLoaded(pos)) {
				continue;
			}
			BlockState state = pos.equals(center) ? first : level.getBlockState(pos);
			if ((this.blocks == null ? !state.isAir() : this.blocks.matches(state)) && !this.except.matches(state)
					&& mayChange(event, pos, state, this.into)
					// Not over something that took the broken block's place, nor for one with contents.
					&& (level.getBlockState(pos) == state || level.getBlockState(pos).canBeReplaced())) {
				level.setBlockAndUpdate(pos.immutable(), this.into.withPropertiesOf(state));
				changed = true;
				left--;
			}
		}
		return changed;
	}
}
