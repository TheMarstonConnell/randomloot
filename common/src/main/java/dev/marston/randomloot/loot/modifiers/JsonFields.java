package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.ExtraCodecs;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Reads one object of a trait definition, field by field, and names the field in every
 * complaint. {@link #finish} refuses fields nobody asked for, so a misspelt one is an
 * error in the log and not a setting that silently does nothing.
 *
 * <p>Each number read is also remembered under its field name, which is where a
 * description's {@code {seconds}} gets its value ({@link TraitText}).
 */
final class JsonFields {

	private final JsonObject json;
	private final DynamicOps<JsonElement> ops;
	private final String where;
	private final boolean client;
	/** How many levels the trait has above its first, once that is known. */
	int steps;
	private final Set<String> read = new LinkedHashSet<>();

	/** What a description may refer to: numbers by level, and words such as an effect's name. */
	final Map<String, LevelValue> numbers = new HashMap<>();
	final Map<String, Supplier<String>> words = new HashMap<>();

	JsonFields(JsonElement json, DynamicOps<JsonElement> ops, String where, boolean client) {
		if (!(json instanceof JsonObject object)) {
			throw new JsonParseException(where + " should be an object, not " + json);
		}
		this.json = object;
		this.ops = ops;
		this.where = where;
		this.client = client;
	}

	JsonFields child(JsonElement json, String name) {
		JsonFields child = new JsonFields(json, this.ops, at(name), this.client);
		child.steps = this.steps;
		return child;
	}

	String at(String key) {
		return this.where.isEmpty() ? key : this.where + "." + key;
	}

	boolean has(String key) {
		return this.json.has(key);
	}

	JsonElement require(String key) {
		this.read.add(key);
		JsonElement value = this.json.get(key);
		if (value == null) {
			throw new JsonParseException(at(key) + " is missing");
		}
		return value;
	}

	LevelValue level(String key) {
		LevelValue value = LevelValue.parse(require(key), at(key));
		this.numbers.put(key, value);
		return value;
	}

	LevelValue level(String key, float fallback) {
		if (has(key)) {
			return level(key);
		}
		this.read.add(key);
		LevelValue value = LevelValue.constant(fallback);
		this.numbers.put(key, value);
		return value;
	}

	/** A number from 0 to 1 at every level the trait has. */
	LevelValue chance(String key) {
		LevelValue chance = level(key);
		for (int step = 0; step <= this.steps; step++) {
			float value = chance.at(step);
			// A little over 1 is what base + step * per_level can make of a sum of exactly 1.
			if (!(value >= 0 && value <= 1.0001f)) {
				throw new JsonParseException(at(key) + " should be from 0 to 1, not " + value
						+ (this.steps == 0 ? "" : " at level " + (step + 1) + " of " + (this.steps + 1)));
			}
		}
		return chance;
	}

	/** A number that is not for descriptions when it is left out, so that {@code {share}} finds one that is set. */
	LevelValue optionalLevel(String key, float fallback) {
		if (has(key)) {
			return level(key);
		}
		this.read.add(key);
		return LevelValue.constant(fallback);
	}

	/** Like {@link #optionalLevel}, for a number that cannot be below 0 at any level the trait has. */
	LevelValue amount(String key, float fallback) {
		LevelValue value = optionalLevel(key, fallback);
		for (int step = 0; step <= this.steps; step++) {
			if (!(value.at(step) >= 0)) {
				throw new JsonParseException(at(key) + " should be at least 0, not " + value.at(step));
			}
		}
		return value;
	}

	float number(String key, float fallback) {
		float value = has(key) ? decode(key, Codec.FLOAT) : fallback;
		this.read.add(key);
		this.numbers.put(key, LevelValue.constant(value));
		return value;
	}

	int whole(String key, int fallback, int min) {
		int value = has(key) ? decode(key, Codec.INT) : fallback;
		this.read.add(key);
		if (value < min) {
			throw new JsonParseException(at(key) + " should be at least " + min + ", not " + value);
		}
		this.numbers.put(key, LevelValue.constant(value));
		return value;
	}

	boolean flag(String key, boolean fallback) {
		return decode(key, Codec.BOOL, fallback);
	}

	String string(String key) {
		return decode(key, Codec.STRING);
	}

	<E extends Enum<E>> E choice(String key, Class<E> type) {
		return option(key, type, string(key));
	}

	/** One option, or a list of them. */
	<E extends Enum<E>> List<E> choices(String key, Class<E> type) {
		return decode(key, ExtraCodecs.compactListCodec(Codec.STRING)).stream().map(name -> option(key, type, name)).toList();
	}

	private <E extends Enum<E>> E option(String key, Class<E> type, String name) {
		for (E option : type.getEnumConstants()) {
			if (option.name().equalsIgnoreCase(name)) {
				return option;
			}
		}
		throw new JsonParseException(at(key) + " should be one of "
				+ Arrays.toString(type.getEnumConstants()).toLowerCase(Locale.ROOT) + ", not " + name);
	}

	<E extends Enum<E>> E choice(String key, Class<E> type, E fallback) {
		this.read.add(key);
		return has(key) ? choice(key, type) : fallback;
	}

	<T> ResourceKey<T> key(String key, ResourceKey<? extends Registry<T>> registry) {
		return ResourceKey.create(registry, decode(key, Identifier.CODEC));
	}

	<T> T decode(String key, Codec<T> codec) {
		return codec.parse(this.ops, require(key)).getOrThrow(problem -> new JsonParseException(at(key) + ": " + problem));
	}

	<T> T decode(String key, Codec<T> codec, T fallback) {
		this.read.add(key);
		return has(key) ? decode(key, codec) : fallback;
	}

	/**
	 * A field only the server acts on, which may name data a client never receives. Null
	 * when it is absent, and always on a client.
	 */
	@Nullable
	<T> T serverOnly(String key, Codec<T> codec) {
		this.read.add(key);
		return this.client || !has(key) ? null : decode(key, codec);
	}

	/** Call once everything has been read. */
	void finish() {
		for (String key : this.json.keySet()) {
			if (!this.read.contains(key)) {
				throw new JsonParseException(at(key) + " is not a known field; expected " + this.read);
			}
		}
	}
}
