package dev.marston.randomloot.loot.modifiers.holders;

import dev.marston.randomloot.Config;
import dev.marston.randomloot.loot.modifiers.HoldModifier;
import dev.marston.randomloot.loot.modifiers.AbstractModifier;
import dev.marston.randomloot.stats.ModStat;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public class Healing extends AbstractModifier implements HoldModifier {
	/** Shared by every Living item, so wearing several doesn't multiply the whispers. */
	private static final WhisperLimiter WHISPERS = new WhisperLimiter();

	/** What a Living item mutters while it mends itself; one is picked at random per whisper. */
	private static final List<String> WHISPER_LINES = List.of(
			"pssst...",
			"hi...",
			"hissss...",
			"shhhh...",
			"hey...",
			"over here...",
			"...hello?",
			"mmm...");

	private float getPower() {
		// Level 1: 0.5%, Level 2: 1%, Level 3: 2%
		return 0.005f * (float) Math.pow(2, traitLevel() - 1);
	}

	@Override
	public String description() {
		return "While held or worn, " + String.format("%.1f", getPower() * 100) + "% chance per tick to repair itself";
	}

	@Override
	public void hold(ItemStack stack, ServerLevel level, LivingEntity holder) {
		float power = getPower();
		float f = level.getRandom().nextFloat();
		if (f >= power || stack.getDamageValue() == 0) {
			return;
		}

		stack.setDamageValue(stack.getDamageValue() - 1);
		ModStat.DURABILITY_MENDED.award(holder);

		if (f < power / 5 && holder instanceof Player p
				&& WHISPERS.tryWhisper(p.getUUID(), Util.getMillis(), Config.LIVING_WHISPERS_PER_MINUTE.get())) {
			p.sendSystemMessage(Component.literal(Util.getRandom(WHISPER_LINES, level.getRandom()))
					.withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		}
	}
}
