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

	record PerLevel(float amount, Operation operation) {
	}

	static LevelGrowth read(JsonFields f) {
		float base = f.decode("base", Codec.FLOAT);
		List<PerLevel> perLevel = new ArrayList<>();
		if (f.require("per_level") instanceof JsonArray list) {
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
		return new PerLevel(f.decode(amount, Codec.FLOAT), f.decode("operation", Operation.CODEC, Operation.ADD_VALUE));
	}

	@Override
	public float at(int step) {
		float sum = this.base;
		double share = 1;
		double total = 1;
		for (PerLevel change : this.perLevel) {
			switch (change.operation()) {
			case ADD_VALUE -> sum += step * change.amount();
			case ADD_MULTIPLIED_BASE -> share += (double) step * change.amount();
			// Kept finite, so that a number too large to use is never NaN.
			case ADD_MULTIPLIED_TOTAL -> total = Math.clamp(total * Math.pow(1.0 + change.amount(), step), -Float.MAX_VALUE, Float.MAX_VALUE);
			}
		}
		return (float) Math.clamp(sum * share * total, this.min, this.max);
	}
}
