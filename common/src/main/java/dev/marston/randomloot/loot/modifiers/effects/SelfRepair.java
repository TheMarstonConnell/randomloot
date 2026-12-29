package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.Config;
import dev.marston.randomloot.loot.modifiers.HoldModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public class SelfRepair extends TraitEffect implements HoldModifier {
	private final LevelValue chance;
	private final boolean whispers;

	/** @param whispers whether the holder is sometimes muttered at while the gear mends */
	public SelfRepair(LevelValue chance, boolean whispers) {
		this.chance = chance;
		this.whispers = whispers;
	}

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

	@Override
	public void hold(ItemStack stack, ServerLevel level, LivingEntity holder) {
		float power = at(this.chance);
		float f = level.getRandom().nextFloat();
		if (f >= power || stack.getDamageValue() == 0) {
			return;
		}

		stack.setDamageValue(stack.getDamageValue() - 1);

		if (this.whispers && f < power / 5 && holder instanceof Player p
				&& WHISPERS.tryWhisper(p.getUUID(), Util.getMillis(), Config.LIVING_WHISPERS_PER_MINUTE.get())) {
			p.sendSystemMessage(Component.literal(Util.getRandom(WHISPER_LINES, level.getRandom()))
					.withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		}
	}
}
