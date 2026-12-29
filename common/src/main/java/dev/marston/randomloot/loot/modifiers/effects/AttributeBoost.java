package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.modifiers.HoldModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;

/**
 * Changes an attribute of the holder for as long as the gear is in use and the conditions
 * hold. Nothing tells the gear that it was put away, so it renews its modifier every tick,
 * and {@link #onServerTick} removes the ones nobody renewed.
 */
public class AttributeBoost extends TraitEffect implements HoldModifier {

	/** The holder's own attribute, not the holder: a player who respawns equals the one who died. */
	private record Key(AttributeInstance attribute, Identifier id) {
	}

	/** Each modifier in effect, and the {@link #tick} it was last renewed. Server thread only. */
	private static final Map<Key, Integer> ACTIVE = new HashMap<>();
	private static int tick;

	private final Holder<Attribute> attribute;
	private final LevelValue amount;
	private final AttributeModifier.Operation operation;
	private final String path;

	/** @param path tells this effect from the others of its trait */
	public AttributeBoost(Holder<Attribute> attribute, LevelValue amount, AttributeModifier.Operation operation, String path) {
		this.attribute = attribute;
		this.amount = amount;
		this.operation = operation;
		this.path = path;
	}

	@Override
	public void hold(ItemStack gear, ServerLevel level, LivingEntity holder) {
		AttributeInstance instance = holder.getAttribute(this.attribute);
		if (instance == null) {
			return;
		}
		// The slot too, so that two worn pieces with the same trait add up.
		Identifier id = Identifier.fromNamespaceAndPath(RandomLoot.MODID, ("trait/" + trait().tagName().replace(':', '/') + "/"
				+ this.path + "/" + holder.getEquipmentSlotForItem(gear).getName()).toLowerCase(Locale.ROOT));
		// Rounded, so that a number that hardly moves is not sent to clients every tick.
		AttributeModifier modifier = new AttributeModifier(id, Math.round(at(this.amount) * 1000) / 1000.0, this.operation);
		if (!modifier.equals(instance.getModifier(id))) {
			instance.addOrUpdateTransientModifier(modifier);
		}
		ACTIVE.put(new Key(instance, id), tick);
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
