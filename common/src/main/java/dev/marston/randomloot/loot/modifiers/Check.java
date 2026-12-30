package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/** One entry of {@code when}: the name of a state, or an object that asks or combines more. */
interface Check {

	boolean holds(Moment moment);

	/** Whether a client knows the answer. What it does not know, it takes to hold. */
	default boolean knownToClient() {
		return true;
	}

	/** The objects {@code when} takes, by the field that tells them apart. */
	Set<String> KINDS = Set.of("not", "any_of", "all_of", "from", "chance", "target_type", "block_type", "requirements", "has_trait", "most_counted",
			"biome", "dimension", "item_type", "holder", "target");

	/** Reads {@code key}: one check, or a list that must all hold. */
	static List<Check> readAll(JsonFields f, String key, Set<On> on) {
		JsonElement json = f.require(key);
		if (!(json instanceof JsonArray list)) {
			return List.of(read(f, key, json, on));
		}
		if (list.isEmpty()) {
			throw new JsonParseException(f.at(key) + " should not be empty");
		}
		List<Check> checks = new ArrayList<>();
		for (JsonElement entry : list) {
			checks.add(read(f, key + "[" + checks.size() + "]", entry, on));
		}
		return List.copyOf(checks);
	}

	private static Check read(JsonFields owner, String key, JsonElement json, Set<On> on) {
		if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
			return owner.option(key, Conditions.When.class, json.getAsString());
		}
		if (!json.isJsonObject()) {
			throw new JsonParseException(owner.at(key) + " should be a state such as \"crouching\", or an object, not " + json);
		}
		JsonFields f = owner.child(json, key);
		List<String> kinds = KINDS.stream().filter(f::has).sorted().toList();
		if (kinds.size() != 1) {
			throw new JsonParseException(owner.at(key) + " should have exactly one of " + KINDS.stream().sorted().toList());
		}
		Check check = read(f, kinds.getFirst(), on);
		f.finish();
		// So that a description can show them: {when_below}, or {when_0_below} in a list.
		f.numbers.forEach((name, number) -> owner.numbers.put(key.replace("[", "_").replace("]", "") + "_" + name, number));
		return check;
	}

	static Check read(JsonFields f, String kind, Set<On> on) {
		switch (kind) {
		case "not", "all_of", "any_of" -> {
			List<Check> checks = readAll(f, kind, on);
			Check whole = kind.equals("any_of") ? m -> checks.stream().anyMatch(check -> check.holds(m))
					: m -> checks.stream().allMatch(check -> check.holds(m)) != kind.equals("not");
			return checks.stream().allMatch(Check::knownToClient) ? whole : new ServerOnly(whole);
		}
		case "from" -> {
			return compare(f);
		}
		case "chance" -> {
			LevelValue chance = f.chance("chance");
			return new ServerOnly(m -> m.event().level().getRandom().nextFloat() < chance.at(m));
		}
		case "has_trait" -> {
			String trait = f.trait("has_trait");
			return m -> TraitSets.has(m.event().gear(), trait);
		}
		case "most_counted" -> {
			TraitEffectTypes.needsTarget(f, "most_counted", on);
			String counter = f.counter("most_counted");
			f.countersRead.putIfAbsent(counter + Counters.PER_TYPE, f.at("most_counted"));
			return new ServerOnly(m -> m.event().other() != null && EntityType.getKey(m.event().other().getType()).toString()
					.equals(Counters.most(Counters.on(m.event().gear(), m.trait().tagName()), counter, m.event().level().getGameTime())));
		}
		case "holder" -> {
			return f.choice("holder", Conditions.When.class, null);
		}
		case "target" -> {
			TraitEffectTypes.needsTarget(f, "target", on);
			Conditions.When state = f.choice("target", Conditions.When.class, null);
			if (state.isAboutGear()) {
				throw new JsonParseException(f.at("target") + " cannot be owner or first_of_set, which are about the holder's gear");
			}
			return m -> state.holdsForTarget(m.event());
		}
		case "target_type" -> {
			TraitEffectTypes.needsTarget(f, "target_type", on);
			List<TagOrElementLocation> types = f.decode("target_type", TraitEffectTypes.IDS_OR_TAGS);
			return m -> m.event().other() != null && Conditions.isOneOf(types, m.event().other());
		}
		case "block_type" -> {
			Predicate<BlockState> blocks = TraitEffectTypes.blocks(f, "block_type");
			return m -> blocks.test(m.event().stateAt(m.event().holder()));
		}
		case "biome" -> {
			List<TagOrElementLocation> biomes = f.decode("biome", TraitEffectTypes.IDS_OR_TAGS);
			return m -> {
				Holder<Biome> biome = m.event().level().getBiome(m.event().holder().blockPosition());
				return biomes.stream().anyMatch(entry -> entry.tag() ? biome.is(TagKey.create(Registries.BIOME, entry.id())) : biome.is(entry.id()));
			};
		}
		case "dimension" -> {
			List<Identifier> dimensions = f.decode("dimension", ExtraCodecs.compactListCodec(Identifier.CODEC));
			return m -> dimensions.contains(m.event().level().dimension().identifier());
		}
		case "item_type" -> {
			TraitEffectTypes.needsItem(f, "item_type", on);
			Predicate<ItemStack> items = TraitEffectTypes.items(f, "item_type", false);
			return m -> m.event().item() != null && items.test(m.event().item());
		}
		default -> {
			LootItemCondition requirements = f.serverOnly("requirements", TraitEffectTypes.REQUIREMENTS);
			return new ServerOnly(m -> requirements == null || requirements.test(Conditions.contextOf(m.event())));
		}
		}
	}

	/** A number of the game against one or more bounds. */
	private static Check compare(JsonFields f) {
		ToDoubleFunction<Moment> source = LiveValue.source(f);
		LevelValue atLeast = bound(f, "at_least", Float.NEGATIVE_INFINITY);
		LevelValue atMost = bound(f, "at_most", Float.POSITIVE_INFINITY);
		LevelValue above = bound(f, "above", Float.NEGATIVE_INFINITY);
		LevelValue below = bound(f, "below", Float.POSITIVE_INFINITY);
		if (Stream.of("at_least", "at_most", "above", "below").noneMatch(f::has)) {
			throw new JsonParseException(f.at("from") + " needs at_least, at_most, above or below next to it");
		}
		return new ServerOnly(m -> {
			// Asked once, since random answers differently each time. A float, like the bounds:
			// 0.2 read from the game has to equal 0.2 in a file.
			float value = (float) source.applyAsDouble(m);
			return value >= atLeast.at(m) && value <= atMost.at(m) && value > above.at(m) && value < below.at(m);
		});
	}

	private static LevelValue bound(JsonFields f, String key, float none) {
		return f.has(key) ? f.still(key) : LevelValue.constant(none);
	}

	/** A check whose answer only the server knows. */
	record ServerOnly(Check check) implements Check {
		@Override
		public boolean holds(Moment moment) {
			return this.check.holds(moment);
		}

		@Override
		public boolean knownToClient() {
			return false;
		}
	}
}
