package dev.marston.randomloot.loot.modifiers;

import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.BLOCK;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.LOGS;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.action;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.blocks;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.crouching;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.tag;

import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.Trigger.Target;
import dev.marston.randomloot.loot.modifiers.effects.HighlightBlocks;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level.ExplosionInteraction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

/** Effects that break, place and change blocks. */
final class BlockEffects {
	/** Which blocks go with the first one. */
	enum Shape {
		/** Connected blocks, of the same kind unless the definition names some. */
		VEIN,
		/** The same, but never downwards. */
		TREE,
		/** A square across the holder's view. */
		AREA,
		/** Straight ahead. */
		LINE
	}

	/** Past these, one use would hold up the server. */
	static final int MAX_AREA = 16;
	static final int MAX_BLOCKS = 4096;
	private static final float MAX_POWER = 128;

	private BlockEffects() {
	}

	/** Whether the effect breaks along with a block that is being broken, which is not its own to break. */
	private static boolean isBreaking(TraitEvent event, LivingEntity subject) {
		return event.on() == On.BLOCK_BREAK && subject == event.holder();
	}

	/** Whether the holder may turn the block into another. Mobs may not. */
	private static boolean mayChange(TraitEvent event, BlockPos pos, BlockState state, Block into) {
		Level level = event.level();
		return !state.is(into) && !state.hasBlockEntity() && state.getDestroySpeed(level, pos) >= 0
				&& into.withPropertiesOf(state).canSurvive(level, pos)
				&& event.holder() instanceof Player player && player.mayBuild() && level.mayInteract(player, pos);
	}

	/**
	 * @param keep   whether the gear keeps the size it was made with
	 * @param first  whether the block it starts from counts towards {@code max} even if something else breaks it
	 * @param tool   whether the gear has to be right for the blocks
	 * @param blocks the ones it may break, or null for any
	 */
	private static Consumer<TraitEffect> breaking(Shape shape, boolean keep, boolean first, boolean tool, LevelValue size,
			LevelValue depth, @Nullable Predicate<BlockState> blocks, Predicate<BlockState> except, LevelValue max) {
		return fx -> {
			LevelValue kept = keep ? fx.kept("reach", ModifierConstants.POWER, size) : size;
			fx.act = (event, subject) -> {
				if (!(event.holder() instanceof ServerPlayer player) || !player.mayBuild()) {
					return false;
				}
				ServerLevel level = event.serverLevel();
				ItemStack gear = event.gear();
				BlockPos origin = event.blockAt(subject);
				BlockState start = event.stateAt(subject);
				boolean connected = shape == Shape.VEIN || shape == Shape.TREE;
				Predicate<BlockState> wanted = state -> !state.isAir() && !except.test(state)
						&& (!tool || gear.isCorrectToolForDrops(state))
						&& (blocks != null ? blocks.test(state) : !connected || state.is(start.getBlock()));
				// The block that was broken may be gone from the world already, so its state is asked instead.
				if (connected && !wanted.test(start)) {
					return false;
				}
				Predicate<BlockPos> breakable = pos -> level.isLoaded(pos) && wanted.test(level.getBlockState(pos))
						&& level.getBlockState(pos).getDestroySpeed(level, pos) >= 0 && level.mayInteract(player, pos);
				List<BlockPos> positions = new ArrayList<>();
				if (!isBreaking(event, subject) && breakable.test(origin)) {
					positions.add(origin);
				}
				int reach = Math.clamp(fx.whole(kept), 0, shape == Shape.AREA ? MAX_AREA : JsonFields.MAX_REACH);
				int left = Math.min(fx.whole(max), MAX_BLOCKS) - (first ? 1 : positions.size());
				if (connected) {
					addConnected(positions, origin, reach, left, shape == Shape.TREE, breakable);
				} else {
					// A line of 5 is the first block and 5 more.
					int layers = shape == Shape.LINE ? reach + 1 : Math.clamp(fx.whole(depth), 0, JsonFields.MAX_REACH);
					area(origin, player, shape == Shape.LINE ? 0 : reach, layers).stream().filter(breakable).limit(left)
							.forEach(positions::add);
				}
				boolean broke = false;
				for (BlockPos pos : positions) {
					if (!gear.isEmpty() && LootUtils.breakBlockAsPlayer(gear, pos, player, level, level.getBlockState(pos))) {
						broke = true;
						TraitDispatch.spendDurability(gear, 1, player, EquipmentSlot.MAINHAND);
					}
				}
				return broke;
			};
		};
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

	/** A click that places something. Predicted on the client, and the gear keeps its cost. */
	private static void placing(TraitEffect fx, Function<UseOnContext, InteractionResult> place) {
		fx.cost = fx.keptWhole("cost", "DAMAGE", fx.trigger.cost());
		fx.predict = click -> fx.trigger.target() == Target.HOLDER ? place.apply(click) : InteractionResult.SUCCESS;
		fx.act = (event, subject) -> {
			if (!(event.holder() instanceof Player player) || !player.mayBuild()) {
				return false;
			}
			if (event.click() != null && subject == player) {
				return place.apply(event.click()) == InteractionResult.SUCCESS;
			}
			BlockPos pos = event.blockAt(subject);
			return fx.toBlock(event, subject, () -> event.level().mayInteract(player, pos)
					&& place.apply(new UseOnContext(event.level(), player, InteractionHand.MAIN_HAND, event.gear(),
							new BlockHitResult(Vec3.atBottomCenterOf(pos.above()), Direction.UP, pos, false)) {
					}) == InteractionResult.SUCCESS);
		};
	}

	/** What a block item would do, sounds and all. */
	private static InteractionResult placeBlock(UseOnContext click, Block block, @Nullable Block wallBlock) {
		BlockPlaceContext ctx = new BlockPlaceContext(click);
		BlockPos pos = ctx.getClickedPos();
		Level level = ctx.getLevel();
		Player player = ctx.getPlayer();
		BlockState state = ctx.canPlace() && level.mayInteract(player, pos) ? stateToPlace(ctx, block, wallBlock) : null;
		if (state == null || !level.setBlock(pos, state, 11)) {
			return InteractionResult.FAIL;
		}
		BlockState placed = level.getBlockState(pos);
		if (placed.is(state.getBlock())) {
			placed.getBlock().setPlacedBy(level, pos, placed, player, ctx.getItemInHand());
			if (player instanceof ServerPlayer serverPlayer) {
				CriteriaTriggers.PLACED_BLOCK.trigger(serverPlayer, pos, ctx.getItemInHand());
			}
		}
		BlockSoundSet sounds = placed.getSounds(level);
		sounds.placeSound().ifPresent(sound -> level.playSound(player, pos, sound, SoundSource.BLOCKS,
				(sounds.volume() + 1.0F) / 2.0F, sounds.pitch() * 0.8F));
		level.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(player, placed));
		return InteractionResult.SUCCESS;
	}

	/** Like a torch, one with a wall block stands or hangs by where the holder looks. */
	@Nullable
	private static BlockState stateToPlace(BlockPlaceContext ctx, Block block, @Nullable Block wallBlock) {
		List<Block> choices = wallBlock == null ? List.of(block) : Arrays.stream(ctx.getNearestLookingDirections())
				.filter(direction -> direction != Direction.DOWN).map(direction -> direction == Direction.UP ? block : wallBlock).toList();
		CollisionContext collision = wallBlock == null ? CollisionContext.of(ctx.getPlayer()) : CollisionContext.empty();
		for (Block choice : choices) {
			BlockState state = choice.getStateForPlacement(ctx);
			if (state != null && state.canSurvive(ctx.getLevel(), ctx.getClickedPos())
					&& ctx.getLevel().isUnobstructed(state, ctx.getClickedPos(), collision)) {
				return state;
			}
		}
		return null;
	}

	/** What flint and steel would do, with {@code fire} in place of its own if there is one. */
	private static InteractionResult lightFire(UseOnContext ctx, @Nullable Block fire) {
		Player player = ctx.getPlayer();
		Level level = ctx.getLevel();
		BlockPos clicked = ctx.getClickedPos();
		BlockState state = level.getBlockState(clicked);
		boolean lights = CampfireBlock.canLight(state) || CandleBlock.canLight(state) || CandleCakeBlock.canLight(state);
		BlockPos pos = lights ? clicked : clicked.relative(ctx.getClickedFace());
		if (!lights && (!level.mayInteract(player, pos)
				|| (fire == null ? !BaseFireBlock.canBePlacedAt(level, pos, ctx.getHorizontalDirection())
						: !level.getBlockState(pos).isAir() || !fire.defaultBlockState().canSurvive(level, pos)))) {
			return InteractionResult.FAIL;
		}
		level.playSound(player, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F,
				level.getRandom().nextFloat() * 0.4F + 0.8F);
		level.setBlock(pos, lights ? state.setValue(BlockStateProperties.LIT, true)
				: fire == null ? BaseFireBlock.getState(level, pos) : fire.defaultBlockState(), 11);
		level.gameEvent(player, lights ? GameEvent.BLOCK_CHANGE : GameEvent.BLOCK_PLACE, clicked);
		if (!lights && player instanceof ServerPlayer serverPlayer) {
			CriteriaTriggers.PLACED_BLOCK.trigger(serverPlayer, pos, ctx.getItemInHand());
		}
		return InteractionResult.SUCCESS;
	}

	static void register() {
		Predicate<BlockState> none = state -> false;
		action("break_blocks", On.BLOCK_BREAK, Target.HOLDER, 0, (f, trigger) -> {
			Shape shape = f.choice("shape", Shape.class);
			String name = shape == Shape.AREA ? "radius" : shape == Shape.LINE ? "length" : "reach";
			LevelValue size = f.atMost(name, f.notNegative(name, f.level(name, shape == Shape.AREA ? 1 : shape == Shape.TREE ? 32 : 5)),
					shape == Shape.AREA ? MAX_AREA : JsonFields.MAX_REACH);
			LevelValue depth = shape == Shape.AREA ? f.notNegative("depth", f.reach("depth", 1)) : LevelValue.constant(1);
			Predicate<BlockState> blocks = shape == Shape.TREE ? blocks(f, "blocks", LOGS) : blocks(f, "blocks");
			return breaking(shape, false, false, blocks == null, size, depth, blocks, blocks(f, "except", List.of()),
					f.atMost("max", f.count("max", 64, 1), MAX_BLOCKS));
		});
		// The three below are shapes of the one above, with the names and defaults their traits have always had.
		LevelValue one = LevelValue.constant(1);
		LevelValue all = LevelValue.constant(MAX_BLOCKS);
		action("fell_tree", On.BLOCK_BREAK, null, 0, (f, trigger) -> breaking(Shape.TREE, false, true, false,
				LevelValue.constant(JsonFields.MAX_REACH), one, blocks(f, "blocks", LOGS), none, f.atMost("max", f.count("max", 64, 1), MAX_BLOCKS)));
		crouching("mine_area", On.BLOCK_BREAK, 0, (f, trigger) -> breaking(Shape.AREA, false, false, true,
				f.atMost("radius", f.count("radius", 1, 1), MAX_AREA), one, blocks(f, "blocks"), none, all));
		crouching("mine_vein", On.BLOCK_BREAK, 0, (f, trigger) -> breaking(Shape.VEIN, true, false, true,
				f.notNegative("reach", f.reach("reach", 5)), one, null, none, all));
		action("change_blocks", (f, trigger) -> {
			Predicate<BlockState> blocks = f.has("blocks") ? blocks(f, "blocks") : state -> !state.isAir();
			Predicate<BlockState> except = blocks(f, "except", List.of());
			Block into = f.decode("into", BLOCK);
			LevelValue radius = f.atMost("radius", f.notNegative("radius", f.level("radius", 0)), MAX_AREA);
			LevelValue max = f.atMost("max", f.count("max", 64, 1), MAX_BLOCKS);
			return fx -> fx.act = (event, subject) -> {
				BlockPos center = event.blockAt(subject);
				BlockState first = event.stateAt(subject);
				return fx.toBlock(event, subject, () -> {
					Level level = event.level();
					int reach = Math.min(fx.whole(radius), MAX_AREA);
					int left = Math.min(fx.whole(max), MAX_BLOCKS);
					boolean changed = false;
					// Nearest first, for when there are more than the most.
					for (BlockPos pos : BlockPos.withinBoxByManhattanDistance(center, reach, reach, reach)) {
						if (left <= 0) {
							break;
						}
						if (!level.isLoaded(pos)) {
							continue;
						}
						BlockState state = pos.equals(center) ? first : level.getBlockState(pos);
						if (blocks.test(state) && !except.test(state) && mayChange(event, pos, state, into)
								// Not over something that took the broken block's place, nor for one with contents.
								&& (level.getBlockState(pos) == state || level.getBlockState(pos).canBeReplaced())) {
							level.setBlockAndUpdate(pos.immutable(), into.withPropertiesOf(state));
							changed = true;
							left--;
						}
					}
					return changed;
				});
			};
		});
		action("freeze_water", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue radius = f.atMost("radius", f.notNegative("radius", f.level("radius")), MAX_AREA);
			Predicate<BlockState> blocks = blocks(f, "blocks");
			Block into = f.decode("into", BLOCK, Blocks.FROSTED_ICE);
			return fx -> fx.act = (event, subject) -> {
				Level level = event.level();
				if (!(event.holder() instanceof Player player) || event.on() == On.HOLD && level.getGameTime() % 2 != 0) {
					return false;
				}
				boolean froze = false;
				int reach = Math.min(fx.whole(radius), MAX_AREA);
				BlockPos center = subject.blockPosition().below();
				for (BlockPos pos : BlockPos.betweenClosed(center.offset(-reach, 0, -reach), center.offset(reach, 0, reach))) {
					BlockState state = level.getBlockState(pos);
					// A disc, not a square.
					if (Mth.square(pos.getX() - center.getX()) + Mth.square(pos.getZ() - center.getZ()) <= reach * reach
							&& (blocks != null ? blocks.test(state) && mayChange(event, pos, state, into)
									: state.is(Blocks.WATER) && state.getValue(LiquidBlock.LEVEL) == 0 && level.mayInteract(player, pos))) {
						level.setBlockAndUpdate(pos.immutable(), into.withPropertiesOf(state));
						froze = true;
					}
				}
				return froze;
			};
		});
		crouching("light_fire", On.USE_ON_BLOCK, 2, (f, trigger) -> {
			Block fire = f.decode("block", BLOCK, null);
			return fx -> placing(fx, click -> lightFire(click, fire));
		});
		crouching("place_block", On.USE_ON_BLOCK, 1, (f, trigger) -> {
			Block block = f.decode("block", BLOCK);
			Block wallBlock = f.decode("wall_block", BLOCK, null);
			return fx -> placing(fx, click -> placeBlock(click, block, wallBlock));
		});
		action("explode", On.BLOCK_BREAK, null, 0, (f, trigger) -> {
			LevelValue size = f.notNegative("power", f.level("power", 4));
			return fx -> {
				LevelValue power = fx.kept("power", ModifierConstants.POWER, size);
				fx.act = (event, subject) -> {
					Vec3 at = event.at(subject);
					// The block's corner, which is where this has always gone off.
					Vec3 pos = event.block() != null ? at.subtract(0.5, 0, 0.5) : at;
					// The holder caused it, which also keeps them out of its damage.
					event.level().explode(event.holder(), Explosion.getDefaultDamageSource(event.level(), event.holder()), null,
							pos.x, pos.y + 0.5, pos.z, Math.min(fx.at(power), MAX_POWER), false, ExplosionInteraction.TNT);
					return true;
				};
			};
		});
		action("bone_meal", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			LevelValue seconds = f.level("seconds", 10);
			LevelValue radius = f.atMost("radius", f.count("radius", 5, 1), MAX_AREA);
			Predicate<BlockState> blocks = blocks(f, "blocks", tag(RandomLoot.MODID, "naturalist_targets"));
			return fx -> fx.act = (event, subject) -> {
				ServerLevel level = event.serverLevel();
				// Paced off the game clock: writing to held gear resets the block its holder is mining.
				if (event.on() == On.HOLD && level.getGameTime() % Math.max(1, Math.round(fx.at(seconds) * 20)) != 0) {
					return false;
				}
				int reach = Math.min(fx.whole(radius), MAX_AREA);
				List<BlockPos> targets = BlockPos.betweenClosedStream(subject.blockPosition().offset(-reach, -reach, -reach),
						subject.blockPosition().offset(reach, reach, reach)).filter(pos -> {
							BlockState state = level.getBlockState(pos);
							return blocks.test(state) && state.getBlock() instanceof BonemealableBlock plant
									&& plant.isValidBonemealTarget(level, pos, state, BonemealSource.INTERACTION)
									&& level.mayInteract(event.holder(), pos);
						}).map(BlockPos::immutable).toList();
				if (targets.isEmpty()) {
					return false;
				}
				BlockPos pos = targets.get(level.getRandom().nextInt(targets.size()));
				BlockState state = level.getBlockState(pos);
				BonemealableBlock plant = (BonemealableBlock) state.getBlock();
				if (plant.isBonemealSuccess(level, level.getRandom(), pos, state, BonemealSource.INTERACTION)) {
					plant.performBonemeal(level, level.getRandom(), pos, state, BonemealSource.INTERACTION);
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 10, 0.5,
							0.5, 0.5, 0.0);
				}
				return true;
			};
		});
		action("highlight_blocks", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			f.require("blocks");
			Predicate<BlockState> blocks = blocks(f, "blocks");
			Predicate<BlockState> except = blocks(f, "except", List.of());
			LevelValue radius = f.atMost("radius", f.notNegative("radius", f.level("radius", 10)), MAX_AREA);
			LevelValue seconds = f.notNegative("seconds", f.level("seconds", 5));
			return fx -> fx.act = (event, subject) -> HighlightBlocks.around(event, subject, blocks.and(except.negate()),
					Math.min(fx.whole(radius), MAX_AREA), fx.at(seconds));
		});
	}
}
