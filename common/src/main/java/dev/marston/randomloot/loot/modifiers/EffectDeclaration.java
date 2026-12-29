package dev.marston.randomloot.loot.modifiers;

import java.util.Map;
import java.util.function.Supplier;

/**
 * One entry of a trait definition's {@code effects}, read and ready to make instances.
 *
 * @param conditions what has to hold for the effect to happen, shared by all its instances
 * @param numbers what the description can refer to by field name
 * @param words   the same, for text such as a potion effect's name
 */
record EffectDeclaration(Supplier<? extends TraitEffect> factory, Conditions conditions, Map<String, LevelValue> numbers,
		Map<String, Supplier<String>> words) {
}
