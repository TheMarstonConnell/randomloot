package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

/**
 * A number in a trait definition that may grow with the trait's level. Steps count from
 * the level a fresh grant starts at, so step 0 is what a player first gets whatever the
 * definition's minimum level is. Written one of three ways:
 *
 * <pre>
 * 4                                   the same at every level
 * { "base": 0.2, "per_level": 0.05 }  base at first, that much more for each level above
 * [ 0.15, 0.25, 0.4 ]                 one value per level, the last one from there on
 * </pre>
 */
@FunctionalInterface
public interface LevelValue {

	float at(int step);

	static LevelValue constant(float value) {
		return step -> value;
	}

	static LevelValue parse(JsonElement json, String where) {
		if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber()) {
			return constant(json.getAsFloat());
		}

		if (json.isJsonArray() && !json.getAsJsonArray().isEmpty()) {
			float[] values = new float[json.getAsJsonArray().size()];
			for (int i = 0; i < values.length; i++) {
				values[i] = number(json.getAsJsonArray().get(i), where + "[" + i + "]");
			}
			return step -> values[Math.clamp(step, 0, values.length - 1)];
		}

		if (json instanceof JsonObject object && object.has("base") && object.has("per_level") && object.size() == 2) {
			float base = number(object.get("base"), where + ".base");
			float perLevel = number(object.get("per_level"), where + ".per_level");
			return step -> base + step * perLevel;
		}

		throw new JsonParseException(where + " should be a number, a list of numbers (one per level) or"
				+ " {\"base\": x, \"per_level\": y}, not " + json);
	}

	private static float number(JsonElement json, String where) {
		if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber()) {
			return json.getAsFloat();
		}
		throw new JsonParseException(where + " should be a number, not " + json);
	}
}
