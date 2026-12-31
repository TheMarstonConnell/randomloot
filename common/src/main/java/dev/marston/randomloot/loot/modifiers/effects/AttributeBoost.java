package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * Changes an attribute of the holder for as long as the gear is in use and the conditions
 * hold. Nothing tells the gear that it was put away, so it renews its modifier every tick,
 * and {@link #onServerTick} removes the ones nobody renewed.
 */
public final class AttributeBoost {

	/** The holder's own attribute, not the holder: a player who respawns equals the one who died. */
	private record Key(AttributeInstance attribute, Identifier id) {
	}

	/** Each modifier in effect, and the {@link #tick} it was last renewed. Server thread only. */
	private static final Map<Key, Integer> ACTIVE = new HashMap<>();
	private static int tick;

	/** Gives the holder the modifier, or keeps it alive for another tick. */
	public static boolean renew(TraitEvent event, Modifier trait, String path, Holder<Attribute> attribute, float amount,
			AttributeModifier.Operation operation) {
		AttributeInstance instance = event.holder().getAttribute(attribute);
		if (instance != null) {
			// The slot too, so that two worn pieces with the same trait add up.
			Identifier id = Identifier.fromNamespaceAndPath(RandomLoot.MODID, ("trait/" + trait.tagName().replace(':', '/') + "/"
					+ path + "/" + event.holder().getEquipmentSlotForItem(event.gear()).getName()).toLowerCase(Locale.ROOT));
			// Rounded, so that a number that hardly moves is not sent to clients every tick.
			AttributeModifier modifier = new AttributeModifier(id, Math.round(amount * 1000) / 1000.0, operation);
			if (!modifier.equals(instance.getModifier(id))) {
				instance.addOrUpdateTransientModifier(modifier);
			}
			ACTIVE.put(new Key(instance, id), tick);
		}
		return false;
	}

	public static void onServerTick() {
		for (Iterator<Map.Entry<Key, Integer>> active = ACTIVE.entrySet().iterator(); active.hasNext();) {
			Map.Entry<Key, Integer> entry = active.next();
			if (entry.getValue() != tick) {
				entry.getKey().attribute().removeModifier(entry.getKey().id());
				active.remove();
			}
		}
		tick++;
	}

	public static void onServerStopping() {
		ACTIVE.clear();
	}
}
