package dev.marston.randomloot.loot.modifiers;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Where gear stores a trait's level. {@link ModifierConstants#LEVEL} for any trait, except
 * the ones that shipped under another key. That is a fact about gear players already
 * have and not about the trait, so it is kept here and not in the definition: a datapack
 * that replaces a built-in trait still finds the levels on existing gear.
 *
 * @param key        the key the level is stored under
 * @param mirror     an older key that is also written, and read when {@code key} is absent
 * @param capsOnLoad whether a level above the cap reads back as the cap
 */
record StoredLevels(String key, @Nullable String mirror, boolean capsOnLoad) {

	private static final StoredLevels USUAL = new StoredLevels(ModifierConstants.LEVEL, null, false);
	private static final Map<String, StoredLevels> SHIPPED = new HashMap<>();

	static {
		// The potion effect traits stored their level as the effect's amplifier.
		for (String tag : new String[] { "poison", "wither", "blinding", "filling", "absorption", "regeneration",
				"resistance", "fire_resistance" }) {
			SHIPPED.put(tag, new StoredLevels(ModifierConstants.POWER, null, true));
		}
		SHIPPED.put("flaming", new StoredLevels(ModifierConstants.POINTS, null, false));
		SHIPPED.put("necrotic", new StoredLevels(ModifierConstants.POINTS, null, false));
		SHIPPED.put("hasty", new StoredLevels(ModifierConstants.LEVEL, ModifierConstants.POWER, false));
	}

	static StoredLevels of(String tag) {
		return SHIPPED.getOrDefault(tag, USUAL);
	}
}
