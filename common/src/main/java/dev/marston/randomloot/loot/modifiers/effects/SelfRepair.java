package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.Config;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public class SelfRepair extends TraitAction {
	private final LevelValue points;
	private final boolean whispers;
	/** The share of repairs that whisper. */
	private final LevelValue whisperChance;

	/** @param whispers whether the holder is sometimes muttered at while the gear mends */
	public SelfRepair(Trigger trigger, LevelValue points, boolean whispers, LevelValue whisperChance) {
		super(trigger);
		this.points = points;
		this.whispers = whispers;
		this.whisperChance = whisperChance;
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
	protected boolean act(TraitEvent event, LivingEntity subject) {
		ItemStack gear = event.gear();
		if (gear.getDamageValue() == 0) {
			return false;
		}
		gear.setDamageValue(gear.getDamageValue() - Math.round(at(this.points)));

		RandomSource random = event.level().getRandom();
		if (this.whispers && random.nextFloat() < at(this.whisperChance) && event.holder() instanceof Player player
				&& WHISPERS.tryWhisper(player.getUUID(), Util.getMillis(), Config.LIVING_WHISPERS_PER_MINUTE.get())) {
			player.sendSystemMessage(Component.literal(Util.getRandom(WHISPER_LINES, random))
					.withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		}
		return true;
	}
}
