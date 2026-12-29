package dev.marston.randomloot.loot.modifiers.effects;

import java.util.HashSet;
import java.util.Set;

import dev.marston.randomloot.loot.modifiers.BlockBreakModifier;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class FellTree extends TraitEffect implements BlockBreakModifier {
	private final BlockMatch logs;
	private final int max;

	/** @param max most blocks one break fells, the broken one included */
	public FellTree(BlockMatch logs, int max) {
		this.logs = logs;
		this.max = max;
	}

	private void findConnectedLogs(Level level, BlockPos pos, Set<BlockPos> found) {
		if (found.size() >= this.max || found.contains(pos)) {
			return;
		}

		BlockState state = level.getBlockState(pos);
		if (!this.logs.matches(state)) {
			return;
		}

		found.add(pos);

		for (BlockPos neighbor : treeNeighbors(pos)) {
			findConnectedLogs(level, neighbor, found);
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
	public void startBreak(ItemStack itemstack, BlockState broken, BlockPos pos, LivingEntity p) {
		if (!(p instanceof ServerPlayer player)) {
			return;
		}

		Level level = player.level();

		if (!this.logs.matches(broken)) {
			return;
		}

		// Seed the search with the block the player broke instead of re-reading it:
		// it is still in the world on NeoForge but already gone on Fabric. It counts
		// toward the maximum either way and is broken by the normal path, not here.
		Set<BlockPos> logsToBreak = new HashSet<>();
		logsToBreak.add(pos);
		for (BlockPos neighbor : treeNeighbors(pos)) {
			findConnectedLogs(level, neighbor, logsToBreak);
		}
		logsToBreak.remove(pos);

		if (BlockBreakModifier.breakAlso(itemstack, logsToBreak, player, this.logs::matches)) {
			acted();
		}
	}
}
