package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.stats.ModStat;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.BLOCK;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.action;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.crouching;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.needsPace;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.tag;

import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.Trigger.Target;
import dev.marston.randomloot.loot.modifiers.effects.HighlightBlocks;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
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
	private static final float MAX_POWER = 128;

	private BlockEffects() {
	}

	/** Whether the holder may turn the block into another. Mobs may not. */
	private static boolean mayChange(TraitEvent event, BlockPos pos, BlockState state, Block into) {
		Level level = event.level();
		// Flowing water and lava would only come back.
		return !state.is(into) && !state.hasBlockEntity()
				&& (!(state.getBlock() instanceof LiquidBlock) || state.getFluidState().isSource()) && state.getDestroySpeed(level, pos) >= 0
				&& into.withPropertiesOf(state).canSurvive(level, pos)
				&& event.holder() instanceof Player player && player.mayBuild() && level.mayInteract(player, pos);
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
				return placed(player, place.apply(event.click()));
			}
			BlockPos pos = event.blockAt(subject);
			return fx.toBlock(event, subject, () -> event.level().mayInteract(player, pos)
					&& placed(player, place.apply(new UseOnContext(event.level(), player, InteractionHand.MAIN_HAND, event.gear(),
							new BlockHitResult(Vec3.atBottomCenterOf(pos.above()), Direction.UP, pos, false)) {
					})));
		};
	}
	private static boolean placed(Player player, InteractionResult result) {
		if (result == InteractionResult.SUCCESS) {
			ModStat.BLOCKS_PLACED.award(player);
		}
		return result == InteractionResult.SUCCESS;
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
			f.require("shape");
			BlockSelection selection = new BlockSelection(f, 1, BlockSelection.Center.BLOCK, 64, List.of());
			return fx -> {
				LevelValue size = selection.size(fx);
				fx.act = (event, subject) -> {
					if (!(event.holder() instanceof ServerPlayer player) || !player.mayBuild()) {
						return false;
					}
					ServerLevel level = event.serverLevel();
					ItemStack gear = event.gear();
					boolean broke = false;
					for (BlockPos pos : selection.find(fx, size, event, subject, gear::isCorrectToolForDrops,
							// The block that is being broken is not the effect's own to break.
							(pos, state) -> !(event.on() == On.BLOCK_BREAK && pos.equals(event.blockPos()))
									&& !level.getBlockState(pos).isAir() && state.getDestroySpeed(level, pos) >= 0
									&& level.mayInteract(player, pos)).get()) {
						if (!gear.isEmpty() && LootUtils.breakBlockAsPlayer(gear, pos, player, level, level.getBlockState(pos))) {
							broke = true;
							ModStat.EXTRA_BLOCKS.award(player);
							TraitDispatch.spendDurability(gear, 1, player, EquipmentSlot.MAINHAND);
						}
					}
					return broke;
				};
			};
		});
		action("change_blocks", (f, trigger) -> {
			Block into = f.decode("into", BLOCK);
			BlockSelection selection = new BlockSelection(f, 0, BlockSelection.Center.BLOCK, 64, List.of());
			return fx -> {
				LevelValue size = selection.size(fx);
				fx.act = (event, subject) -> {
					Level level = event.level();
					Supplier<List<BlockPos>> found = selection.find(fx, size, event, subject, state -> !state.isAir(),
							(pos, state) -> mayChange(event, pos, state, into)
									// Not over something that took the broken block's place, nor for one with contents.
									&& (level.getBlockState(pos) == state || level.getBlockState(pos).canBeReplaced()));
					BlockPos origin = event.blockAt(subject);
					BlockState first = event.stateAt(subject);
					return fx.toBlock(event, subject, () -> {
						List<BlockPos> positions = found.get();
						positions.forEach(pos -> level.setBlockAndUpdate(pos,
								into.withPropertiesOf(pos.equals(origin) ? first : level.getBlockState(pos))));
						return !positions.isEmpty();
					});
				};
			};
		});
		crouching("place_block", On.USE_ON_BLOCK, 1, (f, trigger) -> {
			Block block = f.decode("block", BLOCK);
			Block wallBlock = f.decode("wall_block", BLOCK, null);
			return fx -> placing(fx, click -> block instanceof BaseFireBlock ? lightFire(click, block == Blocks.FIRE ? null : block)
					: placeBlock(click, block, wallBlock));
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
			needsPace(f, trigger);
			BlockSelection selection = new BlockSelection(f, 5, BlockSelection.Center.FEET, BlockSelection.MAX_BLOCKS,
					tag(RandomLoot.MODID, "naturalist_targets"));
			return fx -> {
				LevelValue size = selection.size(fx);
				fx.act = (event, subject) -> fx.toBlock(event, subject, () -> {
					ServerLevel level = event.serverLevel();
					List<BlockPos> targets = selection.find(fx, size, event, subject, none,
							(pos, state) -> level.getBlockState(pos) == state && state.getBlock() instanceof BonemealableBlock plant
									&& plant.isValidBonemealTarget(level, pos, state, BonemealSource.INTERACTION)
									&& level.mayInteract(event.holder(), pos)).get();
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
				});
			};
		});
		action("highlight_blocks", On.HOLD, Target.HOLDER, 0, (f, trigger) -> {
			f.require("blocks");
			BlockSelection selection = new BlockSelection(f, 10, BlockSelection.Center.FEET, BlockSelection.MAX_BLOCKS, List.of());
			LevelValue seconds = f.notNegative("seconds", f.level("seconds", 5));
			return fx -> {
				LevelValue size = selection.size(fx);
				fx.act = (event, subject) -> HighlightBlocks.isDue(event) && HighlightBlocks.mark(event.serverLevel(),
						selection.find(fx, size, event, subject, none,
								(pos, state) -> HighlightBlocks.isUnmarked(event.serverLevel(), pos)).get(), fx.at(seconds));
			};
		});
	}
}
