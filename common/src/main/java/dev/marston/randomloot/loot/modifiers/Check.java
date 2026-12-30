package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.loot.modifiers.effects.ItemMatch;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.Holder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.effects.BlockMatch;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/** One entry of {@code when}: the name of a state, or an object that asks or combines more. */
interface Check {

	boolean holds(Moment moment);

	/** Whether a client knows the answer. What it does not know, it takes to hold. */
	default boolean knownToClient() {
		return true;
	}

	/** The objects {@code when} takes, by the field that tells them apart. */
	Set<String> KINDS = Set.of("not", "any_of", "all_of", "from", "chance", "target_type", "block_type", "requirements", "has_trait",
			"biome", "dimension", "item_type");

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
		return check;
	}

	private static Check read(JsonFields f, String kind, Set<On> on) {
		switch (kind) {
		case "not" -> {
			List<Check> checks = readAll(f, kind, on);
			return combined(checks, m -> !all(checks, m));
		}
		case "all_of" -> {
			List<Check> checks = readAll(f, kind, on);
			return combined(checks, m -> all(checks, m));
		}
		case "any_of" -> {
			List<Check> checks = readAll(f, kind, on);
			return combined(checks, m -> {
				for (Check check : checks) {
					if (check.holds(m)) {
						return true;
					}
				}
				return false;
			});
		}
		case "from" -> {
			return compare(f);
		}
		case "chance" -> {
			LevelValue chance = f.chance("chance");
			return serverOnly(m -> m.event().level().getRandom().nextFloat() < chance.at(m));
		}
		case "has_trait" -> {
			String trait = f.trait("has_trait");
			return m -> TraitSets.has(m.event().gear(), trait);
		}
		case "target_type" -> {
			TraitEffectTypes.needsTarget(f, "target_type", on);
			List<TagOrElementLocation> types = f.decode("target_type", TraitEffectTypes.IDS_OR_TAGS);
			return m -> m.event().other() != null && Conditions.isOneOf(types, m.event().other());
		}
		case "block_type" -> {
			BlockMatch blocks = TraitEffectTypes.blocks(f, "block_type");
			return m -> blocks.matches(m.event().stateAt(m.event().holder()));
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
			ItemMatch items = TraitEffectTypes.items(f, "item_type");
			return m -> m.event().item() != null && items.matches(m.event().item());
		}
		default -> {
			LootItemCondition requirements = f.serverOnly("requirements", TraitEffectTypes.REQUIREMENTS);
			return serverOnly(m -> requirements == null || requirements.test(Conditions.contextOf(m.event())));
		}
		}
	}

	/** What a bound asks of a number. */
	@FunctionalInterface
	interface Bound {
		boolean allows(float value, float bound);
	}

	record Limit(LevelValue bound, Bound kind) {
	}

	/** A number of the game against one or more bounds. */
	private static Check compare(JsonFields f) {
		ToDoubleFunction<Moment> source = LiveValue.source(f);
		List<Limit> limits = new ArrayList<>();
		limit(f, "at_least", (value, bound) -> value >= bound, limits);
		limit(f, "at_most", (value, bound) -> value <= bound, limits);
		limit(f, "above", (value, bound) -> value > bound, limits);
		limit(f, "below", (value, bound) -> value < bound, limits);
		if (limits.isEmpty()) {
			throw new JsonParseException(f.at("from") + " needs at_least, at_most, above or below next to it");
		}
		return serverOnly(m -> {
			// Asked once, since random answers differently each time. A float, like the bounds:
			// 0.2 read from the game has to equal 0.2 in a file.
			float value = (float) source.applyAsDouble(m);
			for (Limit limit : limits) {
				if (!limit.kind().allows(value, limit.bound().at(m))) {
					return false;
				}
			}
			return true;
		});
	}

	private static void limit(JsonFields f, String key, Bound kind, List<Limit> into) {
		if (f.has(key)) {
			into.add(new Limit(f.still(key), kind));
		}
	}

	private static boolean all(List<Check> checks, Moment moment) {
		for (Check check : checks) {
			if (!check.holds(moment)) {
				return false;
			}
		}
		return true;
	}

	private static Check combined(List<Check> parts, Check whole) {
		return parts.stream().allMatch(Check::knownToClient) ? whole : serverOnly(whole);
	}

	private static Check serverOnly(Check check) {
		return new Check() {
			@Override
			public boolean holds(Moment moment) {
				return check.holds(moment);
			}

			@Override
			public boolean knownToClient() {
				return false;
			}
		};
	}
}
