package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.ModifierConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.Set;

public class MineVein extends TraitAction {
	/** How far the vein is followed. Stored, so gear keeps the reach it was made with. */
	private final LevelValue power;

	public MineVein(Trigger trigger, LevelValue reach) {
		super(trigger);
		this.power = kept("reach", ModifierConstants.POWER, reach);
	}

	private static final Direction[] SPREAD = {Direction.UP, Direction.DOWN, Direction.EAST, Direction.WEST,
			Direction.NORTH, Direction.SOUTH};

	private void checkAndBreak(BlockPos pos, Level level, int index, Block blockType, Set<BlockPos> tobreak,
			Set<BlockPos> visited, float reach) {
		if (index > reach || tobreak.size() >= BreakBlocks.MAX_BLOCKS) {
			return;
		}

		// Guard against revisiting positions: without it the 6-way recursion
		// re-expands the same cells exponentially. The origin is tracked here even
		// though it is deliberately never added to tobreak.
		if (!visited.add(pos.immutable())) {
			return;
		}

		// The origin (index 0) is the block the player broke: it is still in the world
		// on NeoForge but already gone on Fabric, so only the spread is checked.
		if (index > 0) {
			if (!level.getBlockState(pos).is(blockType)) {
				return;
			}

			tobreak.add(pos.immutable());
		}

		int dex = index + 1;

		for (Direction d : SPREAD) {
			checkAndBreak(pos.relative(d), level, dex, blockType, tobreak, visited, reach);
		}
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		BlockState first = event.stateAt(subject);
		if (!(event.holder() instanceof ServerPlayer player) || !event.gear().isCorrectToolForDrops(first)) {
			return false;
		}
		Set<BlockPos> toBreak = new HashSet<BlockPos>();
		checkAndBreak(event.blockAt(subject), player.level(), 0, first.getBlock(), toBreak, new HashSet<BlockPos>(),
				Math.min(at(this.power), BreakBlocks.MAX_REACH));
		return BreakBlocks.around(event, subject, toBreak, player, s -> true);
	}
}
