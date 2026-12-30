package dev.marston.randomloot.loot.modifiers;

import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.LOGS;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Which blocks an effect is about, read from the fields that every such effect shares:
 * {@code shape} with its size, {@code center}, {@code blocks}, {@code except} and {@code max}.
 */
final class BlockSelection {
	/** Where the blocks are, seen from the first one. */
	enum Shape {
		/** Connected blocks, of the same kind unless the definition names some. */
		VEIN,
		/** The same, but never downwards. */
		TREE,
		/** A square across the holder's view. */
		AREA,
		/** Straight ahead. */
		LINE,
		/** All around. */
		BOX,
		/** A flat, round layer. */
		DISC
	}

	/** Which block is the first. */
	enum Center {
		/** The one the event is about, or else the one somebody stands on. */
		BLOCK,
		/** Where their feet are. */
		FEET,
		/** Under their feet, also in the air. */
		BELOW
	}

	/** Past these, one use would hold up the server. */
	static final int MAX_AREA = 16;
	static final int MAX_BLOCKS = 4096;

	private final Shape shape;
	private final Center center;
	private final String sizeName;
	private final LevelValue size;
	private final LevelValue depth;
	@Nullable
	private final Predicate<BlockState> blocks;
	private final Predicate<BlockState> except;
	private final LevelValue max;
	private final boolean keepsSize;

	private BlockSelection(JsonFields f, float radius, Center center, int max, List<TagOrElementLocation> blocks) {
		this.shape = f.choice("shape", Shape.class, Shape.BOX);
		this.center = f.choice("center", Center.class, center);
		boolean connected = isConnected();
		this.sizeName = connected ? "reach" : this.shape == Shape.LINE ? "length" : "radius";
		float usual = this.shape == Shape.TREE ? 32 : connected || this.shape == Shape.LINE ? 5 : radius;
		this.size = f.atMost(this.sizeName, f.notNegative(this.sizeName, f.level(this.sizeName, usual)), maxSize());
		this.depth = this.shape == Shape.AREA ? f.notNegative("depth", f.reach("depth", 1)) : LevelValue.constant(1);
		List<TagOrElementLocation> named = this.shape == Shape.TREE && blocks.isEmpty() ? LOGS : blocks;
		this.blocks = named.isEmpty() ? TraitEffectTypes.blocks(f, "blocks") : TraitEffectTypes.blocks(f, "blocks", named);
		this.except = TraitEffectTypes.blocks(f, "except", List.of());
		this.max = f.atMost("max", f.count("max", max, 1), MAX_BLOCKS);
		this.keepsSize = f.flag("keep_size", false);
	}

	/** The arguments are what a definition that leaves them out gets. */
	static BlockSelection read(JsonFields f, float radius, Center center, int max) {
		return read(f, radius, center, max, List.of());
	}

	static BlockSelection read(JsonFields f, float radius, Center center, int max, List<TagOrElementLocation> blocks) {
		return new BlockSelection(f, radius, center, max, blocks);
	}

	private boolean isConnected() {
		return this.shape == Shape.VEIN || this.shape == Shape.TREE;
	}

	private int maxSize() {
		return isConnected() || this.shape == Shape.LINE ? JsonFields.MAX_REACH : MAX_AREA;
	}

	/** The size for one piece of gear, which may keep its own. */
	LevelValue size(TraitEffect fx) {
		return this.keepsSize ? fx.kept(this.sizeName, ModifierConstants.POWER, this.size) : this.size;
	}

	/**
	 * Looks where to start, and returns what finds the blocks from there, nearest first. Those
	 * can be two moments: a block being broken is still there, and only known now.
	 *
	 * @param first     whether the first block can be one of them
	 * @param otherwise which blocks will do if the definition names none
	 * @param usable    what else the effect asks of a block
	 */
	Supplier<List<BlockPos>> find(TraitEffect fx, LevelValue size, TraitEvent event, LivingEntity subject, boolean first,
			Predicate<BlockState> otherwise, BiPredicate<BlockPos, BlockState> usable) {
		Level level = event.level();
		BlockPos origin = switch (this.center) {
		case BLOCK -> event.blockAt(subject);
		case FEET -> subject.blockPosition();
		case BELOW -> subject.blockPosition().below();
		};
		BlockState start = this.center == Center.BLOCK ? event.stateAt(subject) : level.getBlockState(origin);
		Predicate<BlockState> wanted = state -> !this.except.test(state) && (this.blocks != null ? this.blocks.test(state)
				: otherwise.test(state) && (!isConnected() || state.is(start.getBlock())));
		Predicate<BlockPos> part = pos -> {
			if (!level.isLoaded(pos)) {
				return false;
			}
			BlockState state = pos.equals(origin) ? start : level.getBlockState(pos);
			return wanted.test(state) && usable.test(pos, state);
		};
		int reach = Math.clamp(fx.whole(size), 0, maxSize());
		int layers = this.shape == Shape.LINE ? reach + 1 : Math.clamp(fx.whole(this.depth), 0, JsonFields.MAX_REACH);
		int most = Math.min(fx.whole(this.max), MAX_BLOCKS);
		return () -> {
			List<BlockPos> found = new ArrayList<>();
			if (isConnected() && !wanted.test(start)) {
				return found;
			}
			if (first && part.test(origin)) {
				found.add(origin.immutable());
			}
			int left = most - found.size();
			if (isConnected()) {
				addConnected(found, origin, reach, left, this.shape == Shape.TREE, part);
				return found;
			}
			// A line of 5 is the first block and 5 more.
			Stream<BlockPos> others = switch (this.shape) {
			case AREA -> area(origin, event.holder(), reach, layers).stream();
			case LINE -> area(origin, event.holder(), 0, layers).stream();
			case DISC -> around(origin, reach, 0).filter(pos -> Mth.square(pos.getX() - origin.getX())
					+ Mth.square(pos.getZ() - origin.getZ()) <= reach * reach);
			default -> around(origin, reach, reach);
			};
			others.filter(pos -> !pos.equals(origin)).filter(part).limit(left).map(BlockPos::immutable).forEach(found::add);
			return found;
		};
	}

	private static Stream<BlockPos> around(BlockPos center, int radius, int height) {
		return StreamSupport.stream(BlockPos.withinBoxByManhattanDistance(center, radius, height, radius).spliterator(), false);
	}

	/** The layers of blocks around and behind {@code center} as the miner looks at it, without itself. */
	private static List<BlockPos> area(BlockPos center, LivingEntity miner, int radius, int depth) {
		// Across the look direction: horizontal when looking up or down, else upright.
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

	/** Adds up to {@code max} blocks that connect to {@code origin} in {@code reach} steps, nearest first. */
	private static void addConnected(List<BlockPos> found, BlockPos origin, int reach, int max, boolean up,
			Predicate<BlockPos> part) {
		Set<BlockPos> seen = new HashSet<>(Set.of(origin));
		List<BlockPos> edge = List.of(origin);
		for (int step = 0; step < reach && !edge.isEmpty(); step++) {
			List<BlockPos> next = new ArrayList<>();
			for (BlockPos pos : edge) {
				for (BlockPos neighbor : neighbors(pos, up)) {
					if (max <= 0) {
						return;
					}
					if (seen.add(neighbor) && part.test(neighbor)) {
						found.add(neighbor);
						next.add(neighbor);
						max--;
					}
				}
			}
			edge = next;
		}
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
