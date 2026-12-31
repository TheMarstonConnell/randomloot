package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;

import java.util.ArrayList;
import java.util.List;

/**
 * Where gear has to come from to take a trait: a definition's {@code found_in}. Gear
 * qualifies when any one of the places matches it, and a place matches when everything it
 * says does.
 *
 * @param description plain-English statement of the restriction, for BIOMES.md
 */
public record Habitat(String description, List<Place> places) {

	/** Every field is optional; an absent one asks for nothing. */
	record Place(String biomeContains, float minTemperature, float maxTemperature, String dimension) {

		boolean matches(String biomeKey, float temperature, String dimension) {
			return (this.biomeContains.isEmpty() || biomeKey != null && biomeKey.contains(this.biomeContains))
					&& temperature >= this.minTemperature && temperature <= this.maxTemperature
					&& (this.dimension.isEmpty() || this.dimension.equals(dimension));
		}
	}

	/**
	 * Whether gear made here may take the trait.
	 *
	 * @param biomeKey    the biome's registry key ("minecraft:ocean")
	 * @param temperature the biome's base temperature (0.0 to 2.0+)
	 * @param dimension   the dimension's key ("minecraft:the_end")
	 */
	public boolean includes(String biomeKey, float temperature, String dimension) {
		for (Place place : this.places) {
			if (place.matches(biomeKey, temperature, dimension)) {
				return true;
			}
		}
		return false;
	}

	static Habitat read(JsonFields fields) {
		String description = fields.string("description");
		JsonElement anyOf = fields.require("any_of");
		if (!anyOf.isJsonArray() || anyOf.getAsJsonArray().isEmpty()) {
			throw new JsonParseException(fields.at("any_of") + " should be a list of places");
		}

		List<Place> places = new ArrayList<>();
		for (JsonElement json : anyOf.getAsJsonArray()) {
			JsonFields place = fields.child(json, "any_of[" + places.size() + "]");
			places.add(new Place(place.decode("biome_contains", Codec.STRING, ""),
					place.number("min_temperature", Float.NEGATIVE_INFINITY),
					place.number("max_temperature", Float.POSITIVE_INFINITY),
					place.decode("dimension", Codec.STRING, "")));
			place.finish();
		}
		fields.finish();
		return new Habitat(description, List.copyOf(places));
	}
}
