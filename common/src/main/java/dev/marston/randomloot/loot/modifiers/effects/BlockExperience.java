package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierConstants;
import dev.marston.randomloot.loot.modifiers.Stored;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public class BlockExperience extends TraitAction {
	private static final String COUNT = "count";

	private final int blocks;
	/** Blocks broken since the last payout. */
	private final Stored<Integer> count = stored(COUNT, 0);
	/** Experience a payout gives. Stored, so gear keeps the amount it was made with. */
	private final Stored<Integer> points;

	public BlockExperience(Trigger trigger, int blocks, int experience) {
		super(trigger);
		this.blocks = blocks;
		this.points = shownAs("experience", stored(ModifierConstants.POINTS, experience));
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		if (!(subject instanceof Player player)) {
			return false;
		}

		int counted = count.get() + 1;

		while (counted >= this.blocks) {
			counted = counted - this.blocks;
			player.giveExperiencePoints(points.get());
		}

		count.set(counted);
		return true;
	}

	@Override
	public Component writeDetailsToLore(Level level) {
		float amt = ((float) count.get()) / ((float) this.blocks) * 100;
		String perc = String.format("%.0f%% Learned", amt);

		return Modifier.makeComp(perc, ChatFormatting.GRAY);
	}

}
