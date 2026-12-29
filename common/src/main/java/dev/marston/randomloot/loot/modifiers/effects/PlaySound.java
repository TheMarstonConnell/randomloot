package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;

/** A sound at an entity, for everyone near it. */
public class PlaySound extends TraitAction {
	private final Holder<SoundEvent> sound;
	private final LevelValue volume;
	private final LevelValue pitch;

	public PlaySound(Trigger trigger, Holder<SoundEvent> sound, LevelValue volume, LevelValue pitch) {
		super(trigger);
		this.sound = sound;
		this.volume = volume;
		this.pitch = pitch;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		event.serverLevel().playSound(null, subject.getX(), subject.getY(), subject.getZ(), this.sound,
				subject.getSoundSource(), at(this.volume), at(this.pitch));
		return true;
	}
}
