package dev.marston.randomloot.loot.modifiers.effects;

import java.util.Collection;
import dev.marston.randomloot.loot.modifiers.BlockBreakModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/** Breaks the blocks in a shape around the one that was broken or clicked. */
public class BreakBlocks extends TraitAction {

	/** Which blocks around the first one. */
	public enum Shape {
		/** Connected blocks: of the same kind, unless the definition says which. */
		VEIN,
		/** Connected blocks, up and sideways only. */
		TREE,
		/** A square across the way the player looks, one or more layers deep. */
		AREA,
		/** Straight ahead. */
		LINE
	}

	/** The widest square, which with the deepest layers is still quick to look through. */
	public static final int MAX_AREA = 16;
	static final int MAX_REACH = 64;
	/** The most blocks one run may break. */
	public static final int MAX_BLOCKS = 4096;

	private final Shape shape;
	private final LevelValue size;
	private final LevelValue depth;
	@Nullable
	private final BlockMatch blocks;
	private final BlockMatch except;
	private final LevelValue max;

	/**
	 * @param size   an area's radius, else how many blocks far
	 * @param depth  an area's layers
	 * @param blocks what may be broken; null for the same kind, or in an area or line for
	 *               whatever the tool is right for
	 * @param max    most blocks one run breaks, besides one the player broke
	 */
	public BreakBlocks(Trigger trigger, Shape shape, LevelValue size, LevelValue depth, @Nullable BlockMatch blocks,
			BlockMatch except, LevelValue max) {
		super(trigger);
		this.shape = shape;
		this.size = size;
		this.depth = depth;
		this.blocks = blocks;
		this.except = except;
		this.max = max;
	}

	/** Whether the block {@code subject}'s event is about is one the player is breaking already. */
	private static boolean isBreaking(TraitEvent event, LivingEntity subject) {
		return event.on() == TraitEvent.On.BLOCK_BREAK && subject == event.holder();
	}

	/** Breaks {@code positions}, and the event's own block unless that is breaking already. */
	static boolean around(TraitEvent event, LivingEntity subject, Collection<BlockPos> positions, ServerPlayer player,
			Predicate<BlockState> breakable) {
		BlockPos origin = event.blockAt(subject);
		List<BlockPos> all = new ArrayList<>(positions);
		all.remove(origin);
		if (!isBreaking(event, subject)) {
			if (!player.mayBuild()) {
				return false;
			}
			all.addFirst(origin);
		}
		ServerLevel level = event.serverLevel();
		// Below 0 is what cannot be broken, such as bedrock.
		all.removeIf(pos -> level.getBlockState(pos).isAir() || level.getBlockState(pos).getDestroySpeed(level, pos) < 0
				|| !level.mayInteract(player, pos));
		return BlockBreakModifier.breakAlso(event.gear(), all, player, breakable);
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		BlockPos origin = event.blockAt(subject);
		BlockState first = event.stateAt(subject);
		if (!(event.holder() instanceof ServerPlayer player) || !player.mayBuild()) {
			return false;
		}
		ServerLevel level = event.serverLevel();
		boolean connected = this.shape == Shape.VEIN || this.shape == Shape.TREE;
		Predicate<BlockState> wanted = state -> !state.isAir() && !this.except.matches(state)
				&& (this.blocks != null ? this.blocks.matches(state)
						: event.gear().isCorrectToolForDrops(state) && (!connected || state.is(first.getBlock())));
		// The block that was broken may be gone from the world already, so its state is asked instead.
		if (connected && !wanted.test(first)) {
			return false;
		}
		// Below 0 is what cannot be broken, such as bedrock.
		Predicate<BlockPos> breakable = pos -> level.isLoaded(pos) && wanted.test(level.getBlockState(pos))
				&& level.getBlockState(pos).getDestroySpeed(level, pos) >= 0 && level.mayInteract(player, pos);

		List<BlockPos> positions = new ArrayList<>();
		if (!isBreaking(event, subject) && breakable.test(origin)) {
			positions.add(origin);
		}
		int size = Math.clamp(Math.round(at(this.size)), 0, this.shape == Shape.AREA ? MAX_AREA : MAX_REACH);
		int left = Math.min(whole(this.max), MAX_BLOCKS) - positions.size();
		if (connected) {
			positions.addAll(BlockShapes.connected(origin, size, left, this.shape == Shape.TREE, breakable));
		} else {
			// A line of 5 is the first block and 5 more.
			int layers = this.shape == Shape.LINE ? size + 1 : Math.clamp(Math.round(at(this.depth)), 0, MAX_REACH);
			BlockShapes.area(origin, player, this.shape == Shape.LINE ? 0 : size, layers).stream().filter(breakable)
					.limit(left).forEach(positions::add);
		}
		return BlockBreakModifier.breakAlso(event.gear(), positions, player, state -> true);
	}
}
