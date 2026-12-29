package dev.marston.randomloot.loot.modifiers;

import java.util.Map;
import java.util.function.Supplier;

/**
 * One entry of a trait definition's {@code effects}, read and ready to make instances.
 *
 * @param numbers what the description can refer to by field name
 * @param words   the same, for text such as a potion effect's name
 */
record EffectDeclaration(Supplier<? extends TraitEffect> factory, Map<String, LevelValue> numbers,
		Map<String, Supplier<String>> words) {
}
