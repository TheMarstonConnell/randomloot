package dev.marston.randomloot.loot.modifiers.effects;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import java.util.function.Function;

import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * Base for effects that place or ignite a block ({@link PlaceBlock}, {@link LightFire}).
 * Owns the durability cost and its {@code DAMAGE} NBT field; subclasses implement
 * {@link #place(UseOnContext)}.
 */
public abstract class PlacingEffect extends TraitAction {
	protected static final String DAMAGE = "DAMAGE";

	/** Durability a placement costs. Stored, so gear keeps the cost it was made with. */
	private final LevelValue damage;

	protected PlacingEffect(Trigger trigger) {
		super(trigger);
		this.damage = keptWhole("cost", DAMAGE, trigger.cost());
	}

	/** Attempts the placement; durability is only charged on SUCCESS. */
	protected abstract InteractionResult place(UseOnContext ctx);

	/**
	 * Places a block the way a block item does: the state {@code stateFor} picks for the
	 * placement (null when it cannot go there), then the placed-by call, the
	 * {@code placed_block} criterion, the sound and the game event.
	 */
	protected static InteractionResult placeBlock(UseOnContext useCtx, Function<BlockPlaceContext, BlockState> stateFor) {
		BlockPlaceContext ctx = new BlockPlaceContext(useCtx);
		BlockPos blockpos = ctx.getClickedPos();
		Level level = ctx.getLevel();
		BlockState blockstate = ctx.canPlace() && level.mayInteract(ctx.getPlayer(), blockpos) ? stateFor.apply(ctx) : null;
		if (blockstate == null || !level.setBlock(blockpos, blockstate, 11)) {
			return InteractionResult.FAIL;
		}

		Player player = ctx.getPlayer();
		ItemStack itemstack = ctx.getItemInHand();
		BlockState placedState = level.getBlockState(blockpos);

		if (placedState.is(blockstate.getBlock())) {
			placedState.getBlock().setPlacedBy(level, blockpos, placedState, player, itemstack);
			if (player instanceof ServerPlayer serverPlayer) {
				CriteriaTriggers.PLACED_BLOCK.trigger(serverPlayer, blockpos, itemstack);
			}
		}

		BlockSoundSet sounds = placedState.getSounds(level);
		sounds.placeSound().ifPresent(sound -> level.playSound(player, blockpos, sound, SoundSource.BLOCKS,
				(sounds.volume() + 1.0F) / 2.0F, sounds.pitch() * 0.8F));
		level.gameEvent(GameEvent.BLOCK_PLACE, blockpos, GameEvent.Context.of(player, placedState));

		return InteractionResult.SUCCESS;
	}

	@Override
	protected int cost() {
		return whole(this.damage);
	}

	/** Shows the block at once, like any block item. */
	@Override
	protected InteractionResult predict(UseOnContext ctx) {
		return this.trigger.target() == Target.HOLDER ? place(ctx) : InteractionResult.SUCCESS;
	}

	/** Places at the click, and for any other event on top of the block it is about, or in its place if there is none. */
	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		if (!(event.holder() instanceof Player player) || !player.mayBuild()) {
			return false;
		}
		if (event.click() != null && subject == player) {
			return place(event.click()) == InteractionResult.SUCCESS;
		}
		BlockPos pos = event.blockAt(subject);
		return toBlock(event, subject, () -> event.level().mayInteract(player, pos) && place(new UseOnContext(event.level(), player,
				InteractionHand.MAIN_HAND, event.gear(),
				new BlockHitResult(Vec3.atBottomCenterOf(pos.above()), Direction.UP, pos, false)) {
		}) == InteractionResult.SUCCESS);
	}
}
