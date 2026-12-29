package dev.marston.randomloot.loot.modifiers;

/** Answers what the holder does that involves no hit, block or click: a jump, a meal, putting the gear on. */
public interface HolderModifier {
	/** Called by {@link TraitDispatch#holderEvent}, on the server only. */
	void onHolderEvent(TraitEvent event);
}
