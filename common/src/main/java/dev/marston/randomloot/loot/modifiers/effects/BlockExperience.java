package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.BlockBreakModifier;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierConstants;
import dev.marston.randomloot.loot.modifiers.Stored;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class BlockExperience extends TraitEffect implements BlockBreakModifier {
	private static final String COUNT = "count";

	private final int blocks;
	/** Blocks broken since the last payout. */
	private final Stored<Integer> count = stored(COUNT, 0);
	/** Experience a payout gives. Stored, so gear keeps the amount it was made with. */
	private final Stored<Integer> points;

	public BlockExperience(int blocks, int experience) {
		this.blocks = blocks;
		this.points = shownAs("experience", stored(ModifierConstants.POINTS, experience));
	}

	@Override
	public void startBreak(ItemStack itemstack, BlockState broken, BlockPos pos, LivingEntity entity) {
		if (!(entity instanceof Player player)) {
			return;
		}

		int counted = count.get() + 1;

		while (counted >= this.blocks) {
			counted = counted - this.blocks;
			player.giveExperiencePoints(points.get());
		}

		count.set(counted);
	}

	@Override
	public Component writeDetailsToLore(Level level) {
		float amt = ((float) count.get()) / ((float) this.blocks) * 100;
		String perc = String.format("%.0f%% Learned", amt);

		return Modifier.makeComp(perc, ChatFormatting.GRAY);
	}

}
