package dev.marston.randomloot.loot.modifiers.effects;

import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.gameevent.GameEvent;

public class LightFire extends PlacingEffect {

	@Nullable
	private final Block fire;

	/** @param fire what it puts down, or null for whichever fire burns there */
	public LightFire(Trigger trigger, @Nullable Block fire) {
		super(trigger);
		this.fire = fire;
	}

	@Override
	protected InteractionResult place(UseOnContext ctx) {
		Player player = ctx.getPlayer();
		Level level = ctx.getLevel();
		BlockPos blockpos = ctx.getClickedPos();
		BlockState blockstate = level.getBlockState(blockpos);

		if (CampfireBlock.canLight(blockstate) || CandleBlock.canLight(blockstate)
				|| CandleCakeBlock.canLight(blockstate)) {
			level.playSound(player, blockpos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F,
					level.getRandom().nextFloat() * 0.4F + 0.8F);
			level.setBlock(blockpos, blockstate.setValue(BlockStateProperties.LIT, Boolean.valueOf(true)), 11);
			level.gameEvent(player, GameEvent.BLOCK_CHANGE, blockpos);
			return InteractionResult.SUCCESS;
		}

		BlockPos firePos = blockpos.relative(ctx.getClickedFace());
		if (!level.mayInteract(player, firePos)) {
			return InteractionResult.FAIL;
		}
		if (this.fire == null ? !BaseFireBlock.canBePlacedAt(level, firePos, ctx.getHorizontalDirection())
				: !level.getBlockState(firePos).isAir() || !this.fire.defaultBlockState().canSurvive(level, firePos)) {
			return InteractionResult.FAIL;
		}

		level.playSound(player, firePos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F,
				level.getRandom().nextFloat() * 0.4F + 0.8F);
		level.setBlock(firePos, this.fire == null ? BaseFireBlock.getState(level, firePos) : this.fire.defaultBlockState(), 11);
		level.gameEvent(player, GameEvent.BLOCK_PLACE, blockpos);
		if (player instanceof ServerPlayer serverPlayer) {
			CriteriaTriggers.PLACED_BLOCK.trigger(serverPlayer, firePos, ctx.getItemInHand());
		}

		return InteractionResult.SUCCESS;
	}

}
