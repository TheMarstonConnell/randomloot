package dev.marston.randomloot.loot.modifiers.effects;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

public class PlaceBlock extends PlacingEffect {

	private final Block block;
	@Nullable
	private final Block wallBlock;

	/** @param wallBlock what goes on the side of a block, for one that hangs there like a torch, or null */
	public PlaceBlock(Trigger trigger, Block block, @Nullable Block wallBlock) {
		super(trigger);
		this.block = block;
		this.wallBlock = wallBlock;
	}

	private BlockState getPlacementState(BlockPlaceContext ctx) {
		if (this.wallBlock != null) {
			return standingOrWallState(ctx);
		}

		BlockState blockstate = this.block.getStateForPlacement(ctx);
		return blockstate != null && blockstate.canSurvive(ctx.getLevel(), ctx.getClickedPos())
				&& ctx.getLevel().isUnobstructed(blockstate, ctx.getClickedPos(), CollisionContext.of(ctx.getPlayer()))
						? blockstate
						: null;
	}

	private BlockState standingOrWallState(BlockPlaceContext ctx) {
		// Try standing torch first, then wall torch based on placement direction
		LevelReader level = ctx.getLevel();
		BlockPos blockpos = ctx.getClickedPos();

		// Check each direction the player is looking at
		for (Direction direction : ctx.getNearestLookingDirections()) {
			BlockState torchState;
			if (direction == Direction.DOWN) {
				// Can't place torch pointing down
				continue;
			} else if (direction == Direction.UP) {
				// Standing torch
				torchState = this.block.getStateForPlacement(ctx);
			} else {
				// Wall torch - placed on the opposite face
				torchState = this.wallBlock.getStateForPlacement(ctx);
			}

			if (torchState != null && torchState.canSurvive(level, blockpos)) {
				// Check if the position is unobstructed
				if (level.isUnobstructed(torchState, blockpos, CollisionContext.empty())) {
					return torchState;
				}
			}
		}

		return null;
	}

	@Override
	protected InteractionResult place(UseOnContext ctx) {
		return placeBlock(ctx, this::getPlacementState);
	}

}
