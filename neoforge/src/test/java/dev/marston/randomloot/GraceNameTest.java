package dev.marston.randomloot;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import org.junit.jupiter.api.Test;

/**
 * The registry's own Grace is named plain "Grace". It used to be named after a forger
 * rolled at launch, and whatever shows the registry's instance changed with it from one
 * launch to the next. Gear is another matter: a grant that knows its world still names
 * that world's forger ({@code TraitGrantTest}, {@code trait_grant_stamps_world_forger}).
 */
class GraceNameTest {

	@Test
	void theRegistrysGraceNamesNoForger() {
		assertEquals("Grace", ModifierRegistry.getModifier("dirt_place").name());
	}
}
