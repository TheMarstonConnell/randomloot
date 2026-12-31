package dev.marston.randomloot.loot.modifiers;

import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * One effect of a definition file, read.
 *
 * @param setup   gives a new {@link TraitEffect} what it does
 * @param numbers what a description can name, by field
 * @param words   the same for text
 */
record EffectDeclaration(Trigger trigger, Consumer<TraitEffect> setup, Conditions conditions,
		Map<String, LevelValue> numbers, Map<String, Supplier<String>> words) {
}
