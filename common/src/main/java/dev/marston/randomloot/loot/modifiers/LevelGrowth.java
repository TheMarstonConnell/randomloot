package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonArray;
import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;

/**
 * A number that starts at a base and changes with every level, by the game's attribute
 * operations and in their order: what adds to the base, then what adds shares of that sum,
 * then what multiplies the total.
 *
 * <pre>
 * { "base": 4, "per_level": 0.5, "operation": "add_multiplied_total", "max": 20 }
 * { "base": 4, "per_level": [ { "amount": 1 }, { "amount": 0.5, "operation": "add_multiplied_base" } ] }
 * </pre>
 */
record LevelGrowth(float base, List<PerLevel> perLevel, float min, float max) implements LevelValue {

	/** Far beyond anything useful, and small enough that no order of the changes can overflow. */
	private static final float MAX_AMOUNT = 1_000_000;
	private static final int MAX_CHANGES = 16;

	record PerLevel(float amount, Operation operation) {
	}

	static LevelGrowth read(JsonFields f) {
		float base = f.decode("base", Codec.FLOAT);
		List<PerLevel> perLevel = new ArrayList<>();
		if (f.require("per_level") instanceof JsonArray list) {
			if (list.isEmpty() || list.size() > MAX_CHANGES) {
				throw new JsonParseException(f.at("per_level") + " should have 1 to " + MAX_CHANGES + " changes, not " + list.size());
			}
			for (int i = 0; i < list.size(); i++) {
				JsonFields change = f.child(list.get(i), "per_level[" + i + "]");
				perLevel.add(change(change, "amount"));
				change.finish();
			}
		} else {
			perLevel.add(change(f, "per_level"));
		}
		float min = f.decode("min", Codec.FLOAT, -Float.MAX_VALUE);
		float max = f.decode("max", Codec.FLOAT, Float.MAX_VALUE);
		if (!(min <= max)) {
			throw new JsonParseException(f.at("min") + " should not be above max");
		}
		return new LevelGrowth(base, List.copyOf(perLevel), min, max);
	}

	private static PerLevel change(JsonFields f, String amount) {
		float value = f.decode(amount, Codec.FLOAT);
		if (!(Math.abs(value) <= MAX_AMOUNT)) {
			throw new JsonParseException(f.at(amount) + " should be from -1000000 to 1000000, not " + value);
		}
		return new PerLevel(value, f.decode("operation", Operation.CODEC, Operation.ADD_VALUE));
	}

	@Override
	public float at(int step) {
		float sum = this.base;
		double share = 1;
		double factor = 1;
		for (PerLevel change : this.perLevel) {
			switch (change.operation()) {
			case ADD_VALUE -> sum += step * change.amount();
			case ADD_MULTIPLIED_BASE -> share += (double) step * change.amount();
			// One factor for a level, raised once: factors that cancel out do so at any level, in any order.
			case ADD_MULTIPLIED_TOTAL -> factor *= 1.0 + change.amount();
			}
		}
		// Kept finite, so that a number too large to use, times 0, is not NaN.
		double total = Math.clamp(Math.pow(factor, step), -Double.MAX_VALUE, Double.MAX_VALUE);
		return (float) Math.clamp(sum * share * total, this.min, this.max);
	}
}
