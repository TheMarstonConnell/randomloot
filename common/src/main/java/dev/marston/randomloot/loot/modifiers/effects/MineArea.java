package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.BlockBreakModifier;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;


public class MineArea extends TraitEffect implements BlockBreakModifier {
	private final int radius;

	public MineArea(int radius) {
		this.radius = radius;
	}

	@Override
	public void startBreak(ItemStack itemstack, BlockState broken, BlockPos pos, LivingEntity p) {
		if (!(p instanceof ServerPlayer player)) {
			return;
		}

		if (BlockBreakModifier.breakAlso(itemstack, BlockShapes.area(pos, player, this.radius, 1), player, itemstack::isCorrectToolForDrops)) {
			acted();
		}
	}

}
