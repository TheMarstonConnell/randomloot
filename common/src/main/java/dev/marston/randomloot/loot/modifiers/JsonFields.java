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
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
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
	/** Whether the trait can be on armor. */
	boolean onArmor;
	private final Set<String> read = new LinkedHashSet<>();
	private int depth;

	/** How deep a definition's objects may nest. */
	private static final int MAX_DEPTH = 16;
	/** The farthest a number that follows the game may reach, in blocks. */
	static final int MAX_REACH = 64;

	/** What the effect's numbers and conditions follow. Shared with the objects inside the effect. */
	Set<LiveValue.Source> live = EnumSet.noneOf(LiveValue.Source.class);
	/** The trait's counters: the ones an effect counts, and where each one is read. */
	Set<String> counted = new HashSet<>();
	Map<String, String> countersRead = new HashMap<>();
	/** Every other trait the definition asks about, by tag. */
	Set<String> mentioned = new HashSet<>();
	/** The events of the group this effect is in, or null. */
	@Nullable
	Set<TraitEvent.On> group;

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
		child.onArmor = this.onArmor;
		child.live = this.live;
		child.counted = this.counted;
		child.countersRead = this.countersRead;
		child.mentioned = this.mentioned;
		child.depth = this.depth + 1;
		if (child.depth > MAX_DEPTH) {
			throw new JsonParseException(at(name) + " is nested too deeply");
		}
		return child;
	}

	/** The object of an effect, which answers for its own numbers. */
	JsonFields effect(JsonElement json, String name) {
		JsonFields effect = child(json, name);
		effect.live = EnumSet.noneOf(LiveValue.Source.class);
		return effect;
	}

	/** Where the effect is in its trait: {@code 0} for the first, {@code 0_1} for the second of a group. */
	String path() {
		return this.where.replaceAll("\\D+", " ").trim().replace(' ', '_');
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
		if (isLive(key)) {
			JsonFields fields = child(require(key), key);
			LevelValue value = LiveValue.read(fields);
			fields.finish();
			// A description cannot show a number that keeps changing, but can show {amount_max}.
			fields.numbers.forEach((part, number) -> this.numbers.put(key + "_" + part, number));
			return value;
		}
		LevelValue value;
		if (require(key) instanceof JsonObject object) {
			JsonFields fields = child(object, key);
			value = LevelGrowth.read(fields);
			fields.finish();
		} else {
			value = LevelValue.parse(require(key), at(key));
		}
		this.numbers.put(key, value);
		return value;
	}

	/** Whether the number at {@code key} follows something in the game. */
	boolean isLive(String key) {
		return this.json.get(key) instanceof JsonObject object && object.has("from");
	}

	/** A number that depends on the level alone, for where nothing else is known. */
	LevelValue still(String key) {
		refuseLive(key);
		return level(key);
	}

	LevelValue still(String key, float fallback) {
		refuseLive(key);
		return level(key, fallback);
	}

	void refuseLive(String key) {
		if (isLive(key)) {
			throw new JsonParseException(at(key) + " cannot follow something in the game here");
		}
	}

	/** A number of blocks, at most {@link #MAX_REACH} either way. */
	LevelValue reach(String key) {
		return atMost(key, level(key), MAX_REACH);
	}

	LevelValue reach(String key, float fallback) {
		return atMost(key, level(key, fallback), MAX_REACH);
	}

	/**
	 * Refuses {@code value}, read from {@code key}, if it is out of bounds at any level the
	 * trait has. One that follows the game stops at the bounds.
	 *
	 * @param lowest  what still passes for {@code min}, which rounding can miss by a little
	 * @param highest the same for {@code max}
	 */
	private LevelValue bounded(String key, LevelValue value, float min, float max, float lowest, float highest) {
		if (value instanceof LiveValue live) {
			return live.within(min, max);
		}
		for (int step = 0; step <= this.steps; step++) {
			float at = value.at(step);
			if (!(at >= lowest && at <= highest)) {
				throw new JsonParseException(at(key) + " should be " + (min == 0 && max == 1 ? "from 0 to 1"
						: at > max ? "at most " + (long) max : "at least " + (long) min) + ", not " + at
						+ (this.steps == 0 ? "" : " at level " + (step + 1) + " of " + (this.steps + 1)));
			}
		}
		return value;
	}


	LevelValue atMost(String key, LevelValue value, int max) {
		return bounded(key, value, -max, max, -max, max);
	}


	/** The tag of another trait. It may come from a pack that is not there. */
	String trait(String key) {
		String tag = ModifierRegistry.tagOf(decode(key, Codec.STRING));
		if (Identifier.tryParse(tag) == null) {
			throw new JsonParseException(at(key) + " should be a trait such as veiny or mypack:frostbite, not " + tag);
		}
		this.mentioned.add(tag);
		return tag;
	}

	/** The name of a counter. */
	String counter(String key) {
		String name = string(key);
		if (!name.matches("[a-z0-9_]+")) {
			throw new JsonParseException(at(key) + " should be made of a-z, 0-9 and _, not " + name);
		}
		return name;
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

	/** A number from 0 to 1. A sum of exactly 1 can come out a little over it. */
	LevelValue chance(String key) {
		return bounded(key, level(key), 0, 1, 0, 1.0001f);
	}


	/** A number that is not for descriptions when it is left out, so that {@code {share}} finds one that is set. */
	LevelValue optionalLevel(String key, float fallback) {
		if (has(key)) {
			return level(key);
		}
		this.read.add(key);
		return LevelValue.constant(fallback);
	}

	LevelValue notNegative(String key, LevelValue value) {
		return bounded(key, value, 0, Float.MAX_VALUE, 0, Float.MAX_VALUE);
	}


	/** A number that counts something, and is at least {@code min} once rounded. */
	LevelValue count(String key, int fallback, int min) {
		return bounded(key, level(key, fallback), min, Float.MAX_VALUE, min - 0.5f, Float.MAX_VALUE);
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

	<E extends Enum<E>> E option(String key, Class<E> type, String name) {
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
