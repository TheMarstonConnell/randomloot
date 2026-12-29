package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.HoldModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

public class FreezeWater extends TraitEffect implements HoldModifier {
	private final LevelValue radius;

	public FreezeWater(LevelValue radius) {
		this.radius = radius;
	}

	@Override
	public void hold(ItemStack stack, ServerLevel level, LivingEntity holder) {
		if (!(holder instanceof Player player)) return;

		// Check every 2 ticks for smoother ice generation
		if (level.getGameTime() % 2 != 0) return;

		BlockPos centerPos = player.blockPosition().below();

		int radius = Math.round(at(this.radius));

		// Create circular pattern of frosted ice (like Frost Walker but wider)
		for (int xOffset = -radius; xOffset <= radius; xOffset++) {
			for (int zOffset = -radius; zOffset <= radius; zOffset++) {
				if (xOffset * xOffset + zOffset * zOffset > radius * radius) {
					continue; // Skip blocks outside the circle
				}

				BlockPos pos = centerPos.offset(xOffset, 0, zOffset);
				BlockState below = level.getBlockState(pos);

				// Create frosted ice on water surface (mimic Frost Walker)
				if (below.is(Blocks.WATER) && below.getValue(LiquidBlock.LEVEL) == 0) {
					level.setBlockAndUpdate(pos, Blocks.FROSTED_ICE.defaultBlockState());
				}
			}
		}
	}

}
