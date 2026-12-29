package dev.marston.randomloot.loot.modifiers;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** Changes one of the trait's {@link Counters}. */
final class CountEffect extends TraitAction {

	private final String counter;
	private final LevelValue amount;
	private final boolean set;
	private final LevelValue max;
	private final LevelValue expiresAfter;
	@Nullable
	private final String tooltip;

	/**
	 * @param set          whether {@code amount} replaces the count instead of adding to it
	 * @param expiresAfter seconds after the last count that it goes back to 0; 0 for never
	 * @param tooltip      a line for the gear, with {@code {count}} in it, or null
	 */
	CountEffect(Trigger trigger, String counter, LevelValue amount, boolean set, LevelValue max,
			LevelValue expiresAfter, @Nullable String tooltip) {
		super(trigger);
		this.counter = counter;
		this.amount = amount;
		this.set = set;
		this.max = max;
		this.expiresAfter = expiresAfter;
		this.tooltip = tooltip;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		long time = event.level().getGameTime();
		int before = Counters.get(event.gear(), trait().tagName(), this.counter, time);
		int amount = Math.round(at(this.amount));
		int after = Math.clamp((long) (this.set ? amount : before + amount), 0, Math.max(0, Math.round(at(this.max))));
		int lasts = Math.round(at(this.expiresAfter) * 20);
		// Writing to the gear only when there is something to write: see HoldModifier.
		if (after == before && (lasts == 0 || after == 0)) {
			return false;
		}
		Counters.set(event.gear(), trait().tagName(), this.counter, after, lasts == 0 ? 0 : time + lasts);
		return true;
	}

	@Override
	@Nullable
	public Component writeDetailsToLore(@Nullable Level level) {
		if (this.tooltip == null) {
			return null;
		}
		int count = trait().counter(this.counter, level == null ? 0 : level.getGameTime());
		return Modifier.makeComp(this.tooltip.replace("{count}", Integer.toString(count)), ChatFormatting.GRAY);
	}
}
