package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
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

	private final LevelValue blocks;
	/** Blocks broken since the last payout. */
	private final Stored<Integer> count = stored(COUNT, 0);
	/** Experience a payout gives. Stored, so gear keeps the amount it was made with. */
	private final LevelValue points;

	public BlockExperience(Trigger trigger, LevelValue blocks, LevelValue experience) {
		super(trigger);
		this.blocks = blocks;
		this.points = keptWhole("experience", ModifierConstants.POINTS, experience);
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		if (!(subject instanceof Player player)) {
			return false;
		}

		int blocks = Math.max(1, whole(this.blocks));
		int counted = count.get() + 1;
		player.giveExperiencePoints(counted / blocks * whole(this.points));
		count.set(counted % blocks);
		return true;
	}

	@Override
	public Component writeDetailsToLore(Level level) {
		if (unknown(this.blocks)) {
			return null;
		}
		float amt = ((float) count.get()) / whole(this.blocks) * 100;
		String perc = String.format("%.0f%% Learned", amt);

		return Modifier.makeComp(perc, ChatFormatting.GRAY);
	}

}
