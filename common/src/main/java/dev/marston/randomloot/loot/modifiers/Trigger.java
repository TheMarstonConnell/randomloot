package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonParseException;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.List;
import java.util.Set;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import org.jspecify.annotations.Nullable;

/**
 * When an effect happens, and to whom.
 *
 * @param target     null for the other side of the event if there is one, else the holder
 * @param radius     how far the nearby targets reach
 * @param nearbyType what they are narrowed to; empty for all of them
 * @param cost       the durability one event costs, if the effect does something
 */
public record Trigger(Set<On> on, @Nullable Target target, LevelValue radius, List<TagOrElementLocation> nearbyType,
		LevelValue cost) {
	/** Who an effect happens to. */
	public enum Target {
		HOLDER, TARGET, NEARBY_MONSTERS, NEARBY_PLAYERS, NEARBY_ENTITIES;

		boolean isNearby() {
			return this != HOLDER && this != TARGET;
		}
	}

	/** The events that can have somebody else in them. */
	static final Set<On> WITH_TARGET = Set.of(On.HIT, On.KILL, On.HURT, On.SHIELD_BLOCK, On.CRITICAL_HIT, On.DEATH,
			On.BREED, On.TRADE);

	public Trigger {
		if (on.isEmpty()) {
			throw new JsonParseException("it should name at least one event");
		}
		if (target == Target.TARGET && !WITH_TARGET.containsAll(on)) {
			throw new JsonParseException("only " + TraitEffectTypes.namesOf(WITH_TARGET) + " have a target");
		}
	}
}
