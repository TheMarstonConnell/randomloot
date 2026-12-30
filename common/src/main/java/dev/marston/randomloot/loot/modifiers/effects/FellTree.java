package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class FellTree extends TraitAction {
	private final BlockMatch logs;
	private final LevelValue max;

	/** @param max most blocks one break fells, the broken one included */
	public FellTree(Trigger trigger, BlockMatch logs, LevelValue max) {
		super(trigger);
		this.logs = logs;
		this.max = max;
	}

	private void findConnectedLogs(Level level, BlockPos origin, BlockPos pos, Set<BlockPos> found, int max) {
		if (found.size() >= max || found.contains(pos) || origin.distChessboard(pos) > BreakBlocks.MAX_REACH) {
			return;
		}

		BlockState state = level.getBlockState(pos);
		if (!this.logs.matches(state)) {
			return;
		}

		found.add(pos);

		for (BlockPos neighbor : treeNeighbors(pos)) {
			findConnectedLogs(level, origin, neighbor, found, max);
		}
	}

	/** Upward and sideways neighbours, to follow a tree's structure without digging down. */
	private static BlockPos[] treeNeighbors(BlockPos pos) {
		return new BlockPos[] {
			pos.above(),
			pos.above().north(),
			pos.above().south(),
			pos.above().east(),
			pos.above().west(),
			pos.north(),
			pos.south(),
			pos.east(),
			pos.west(),
		};
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		if (!(event.holder() instanceof ServerPlayer player) || !this.logs.matches(event.stateAt(subject))) {
			return false;
		}
		// Seed the search with the event's block instead of re-reading it: one the player
		// broke is still in the world on NeoForge but already gone on Fabric. It counts
		// toward the maximum either way.
		BlockPos pos = event.blockAt(subject);
		int max = Math.min(whole(this.max), BreakBlocks.MAX_BLOCKS);
		Set<BlockPos> logsToBreak = new HashSet<>();
		logsToBreak.add(pos);
		for (BlockPos neighbor : treeNeighbors(pos)) {
			findConnectedLogs(player.level(), pos, neighbor, logsToBreak, max);
		}
		return BreakBlocks.around(event, subject, logsToBreak, player, this.logs::matches);
	}
}
