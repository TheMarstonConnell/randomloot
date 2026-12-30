package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;
import dev.marston.randomloot.loot.modifiers.Conditions.When;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.Trigger.Target;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.Validatable;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.Nullable;

/**
 * Trait effect types: every {@code type} a trait definition's effects can have, with the
 * fields each one takes and what a field is when it is left out. TRAITS.md lists the
 * same for pack authors; {@code TraitDefinitionTest} holds the two together.
 */
public final class TraitEffectTypes {

	/** Reads the fields of a type. What comes back gives an effect of a trait what it does. */
	@FunctionalInterface
	interface Reader {
		Consumer<TraitEffect> read(JsonFields fields, Trigger trigger);
	}

	static final Codec<List<TagOrElementLocation>> IDS_OR_TAGS = ExtraCodecs
			.compactListCodec(ExtraCodecs.TAG_OR_ELEMENT_ID);
	static final Codec<Holder<SoundEvent>> SOUND = BuiltInRegistries.SOUND_EVENT.holderByNameCodec();
	static final Codec<Block> BLOCK = BuiltInRegistries.BLOCK.byNameCodec();
	static final Codec<Item> ITEM = BuiltInRegistries.ITEM.byNameCodec();
	/** Vanilla's loot conditions, limited to the ones that can be answered here. */
	static final Codec<LootItemCondition> REQUIREMENTS = LootItemCondition.DIRECT_CODEC
			.validate(condition -> Validatable.<LootItemCondition>validatorForContext(Conditions.REQUIREMENT_KEYS)
					.apply(condition));
	static final List<TagOrElementLocation> LOGS = tag("minecraft", "logs");
	private static final Set<On> WITH_ITEM = Set.of(On.EAT, On.PICKUP, On.FISH, On.TRADE);
	private static final int MAX_WEIGHT = 1_000_000;
	/** Writing to held gear resets the block its holder is mining, so anything that counts there needs a pause, in seconds. */
	private static final float MIN_COUNT_INTERVAL = 0.5f;

	private static final Map<String, Function<JsonFields, EffectDeclaration>> TYPES = new TreeMap<>();
	/** The types that do something on an event, so that a group can have them. */
	private static final Set<String> ACTIONS = new HashSet<>();

	static {
		HitEffects.register();
		DropEffects.register();
		BlockEffects.register();
		HolderEffects.register();
		group("run_all", false);
		group("pick_one", true);
	}

	private TraitEffectTypes() {
	}

	/** The names of every type, sorted. */
	public static Set<String> names() {
		return Collections.unmodifiableSet(TYPES.keySet());
	}

	/** Reads one entry of a definition's {@code effects}. */
	static EffectDeclaration read(JsonFields fields) {
		String name = fields.string("type");
		// Types are the mod's own, so the namespace may be left off or written out.
		Function<JsonFields, EffectDeclaration> type = TYPES.get(ModifierRegistry.tagOf(name));
		if (type == null) {
			throw new JsonParseException(fields.at("type") + ": there is no effect type " + name);
		}
		EffectDeclaration effect = type.apply(fields);
		fields.finish();
		return effect;
	}

	/** Extra damage on a hit, so it needs an enemy. */
	static void bonus(String name, Reader reader) {
		action(name, On.HIT, null, 0, (f, trigger) -> {
			requireOther(f, trigger);
			return reader.read(f, trigger);
		});
	}

	/** On its usual event it needs crouching, unless the definition says otherwise. */
	static void crouching(String name, On on, int cost, Reader reader) {
		action(name, Set.of(on), null, cost, When.CROUCHING, reader);
	}

	/** One that has to name its events. */
	static void action(String name, Reader reader) {
		action(name, null, null, 0, reader);
	}

	static void action(String name, @Nullable On on, @Nullable Target target, int cost, Reader reader) {
		action(name, on == null ? null : Set.of(on), target, cost, When.ALWAYS, reader);
	}

	/** On any event, to anybody. The arguments are what a definition that leaves them out gets. */
	static void action(String name, @Nullable Set<On> on, @Nullable Target target, int cost, When when, Reader reader) {
		ACTIONS.add(name);
		TYPES.put(name, f -> {
			Trigger trigger = trigger(f, on, target, cost);
			// First, so that a reader can use the chance.
			Conditions conditions = Conditions.read(f, trigger.on(), trigger.on().equals(on) ? when : When.ALWAYS);
			return declare(f, trigger, timing(f, trigger, reader.read(f, trigger), conditions), conditions);
		});
	}

	/**
	 * What the gear remembers about when the effect happened. With a {@code charge}, it waits
	 * until the gear has filled up again. With {@code within}, it only happens if its event
	 * also did a moment ago. The tooltip shows both, and {@code every} if it has a text for it.
	 */
	private static Consumer<TraitEffect> timing(JsonFields f, Trigger trigger, Consumer<TraitEffect> setup, Conditions conditions) {
		Consumer<TraitEffect> timed = setup;
		boolean charges = f.has("charge");
		if (charges || f.has("within")) {
			String name = charges ? "charge" : "within";
			if (charges && f.has("within")) {
				throw new JsonParseException(f.at("charge") + " and " + f.at("within") + " cannot go together");
			}
			if (!charges) {
				needsPace(f, trigger);
			}
			LevelValue time = f.count(name, 1, 1);
			timed = timed.andThen(fx -> {
				// Some effects keep something of their own under the usual names.
				boolean taken = fx.trait.declaration.storedLevels.key().equals(ModifierConstants.POINTS) || fx.stored.stream()
						.anyMatch(field -> Set.of(ModifierConstants.POINTS, ModifierConstants.CHARGED).contains(field.key()));
				LevelValue seconds = fx.keptWhole(name, taken ? "charge" : ModifierConstants.POINTS, time);
				Stored<Long> last = fx.stored(taken ? "chargedAt" : ModifierConstants.CHARGED, 0L);
				ToDoubleFunction<Level> full = level -> ChargeTracker.getCharge(level, last.get(), fx.whole(seconds));
				// 0 is gear that has not had the event yet, not one at the start of the world.
				Predicate<Level> soon = level -> last.get() != 0 && full.applyAsDouble(level) < 1;
				alsoShow(fx, level -> level == null || fx.unknown(seconds) ? null
						: charges ? Modifier.makeComp(String.format("%.0f%% Charged", full.applyAsDouble(level) * 100), ChatFormatting.GREEN)
						: Modifier.makeComp(soon.test(level) ? "Ready" : "Not Ready", ChatFormatting.RED));
				if (charges) {
					fx.ready = event -> full.applyAsDouble(event.level()) >= 1;
					fx.ran = event -> last.set(event.level().getGameTime());
				} else {
					fx.ready = event -> {
						boolean inTime = soon.test(event.level());
						last.set(event.level().getGameTime());
						return inTime;
					};
				}
			});
		}
		if (f.has("every_tooltip")) {
			String tooltip = f.string("every_tooltip");
			LevelValue every = conditions.every;
			if (!f.has("every")) {
				throw new JsonParseException(f.at("every_tooltip") + " needs every");
			}
			timed = timed.andThen(fx -> alsoShow(fx, level -> {
				if (fx.unknown(every)) {
					return null;
				}
				int count = fx.trait.counter(conditions.everyCounter, 0);
				return Modifier.makeComp(tooltip.replace("{count}", Integer.toString(count))
						.replace("{percent}", String.format("%.0f", 100f * count / Math.max(1, fx.whole(every)))), ChatFormatting.GRAY);
			}));
		}
		return timed;
	}

	/** Adds something to what the effect has to say on the tooltip. */
	private static void alsoShow(TraitEffect fx, Function<Level, Component> more) {
		Function<Level, Component> own = fx.lore;
		fx.lore = level -> TraitText.join(Stream.of(own.apply(level), more.apply(level)));
	}

	/** One that changes what its event does, so only {@code allowed} ones will do. */
	static void choosing(String name, Set<On> allowed, @Nullable Set<On> usual, Reader reader) {
		TYPES.put(name, f -> {
			Trigger trigger = silent(events(f, usual));
			if (!allowed.containsAll(trigger.on())) {
				throw new JsonParseException(f.at("on") + " should be " + namesOf(allowed) + " or one of them");
			}
			return declare(f, trigger, reader.read(f, trigger), Conditions.read(f, trigger.on(), When.ALWAYS));
		});
	}

	/** One that works for as long as the gear is in use. */
	static void passive(String name, Function<JsonFields, Consumer<TraitEffect>> reader,
			Function<JsonFields, Conditions> conditions) {
		TYPES.put(name, f -> {
			Trigger trigger = silent(Set.of(On.HOLD));
			return declare(f, trigger, reader.apply(f), conditions.apply(f));
		});
	}

	private static Trigger silent(Set<On> on) {
		return new Trigger(on, Target.HOLDER, LevelValue.constant(0), List.of(), LevelValue.constant(0));
	}

	/** A type that holds actions, and does {@code one} or all of them. */
	private static void group(String name, boolean one) {
		ACTIONS.add(name);
		TYPES.put(name, f -> {
			LevelValue cost = f.notNegative("cost", f.optionalLevel("cost", 0));
			Trigger trigger = new Trigger(events(f, null), Target.HOLDER, LevelValue.constant(0), List.of(), cost);
			Conditions conditions = Conditions.read(f, trigger.on(), When.ALWAYS);
			if (!(f.require("effects") instanceof JsonArray list) || list.isEmpty()) {
				throw new JsonParseException(f.at("effects") + " should be a list with at least one effect");
			}
			List<EffectDeclaration> effects = new ArrayList<>();
			LevelValue[] weights = one ? new LevelValue[list.size()] : null;
			for (JsonElement json : list) {
				JsonFields effect = f.effect(json, "effects[" + effects.size() + "]");
				effect.group = trigger.on();
				if (one) {
					weights[effects.size()] = effect.atMost("weight", effect.count("weight", 1, 0), MAX_WEIGHT);
				}
				String type = effect.string("type");
				if (TYPES.containsKey(ModifierRegistry.tagOf(type)) && !ACTIONS.contains(ModifierRegistry.tagOf(type))) {
					throw new JsonParseException(effect.at("type") + ": " + type + " cannot be in a group");
				}
				effects.add(read(effect));
			}
			if (one && Arrays.stream(weights).allMatch(weight -> !weight.isLive()
					&& IntStream.rangeClosed(0, f.steps).allMatch(step -> Math.round(weight.at(step)) == 0))) {
				throw new JsonParseException(f.at("effects") + " should have at least one weight above 0");
			}
			List<EffectDeclaration> declared = List.copyOf(effects);
			return declare(f, trigger, timing(f, trigger, fx -> EffectGroup.setUp(fx, declared, weights), conditions), conditions);
		});
	}

	/** @param on what the effect happens on, which has to have whatever its numbers follow */
	private static EffectDeclaration declare(JsonFields f, Trigger trigger, Consumer<TraitEffect> setup, Conditions conditions) {
		for (LiveValue.Source source : f.live) {
			if (!source.needs.isEmpty() && !source.needs.containsAll(trigger.on())) {
				throw new JsonParseException(f.at("type") + ": " + source.name().toLowerCase(Locale.ROOT) + " only works for "
						+ namesOf(source.needs));
			}
		}
		return new EffectDeclaration(trigger, setup, conditions, Map.copyOf(f.numbers), Map.copyOf(f.words));
	}

	static String namesOf(Set<On> events) {
		return String.join(", ", events.stream().map(event -> event.name().toLowerCase(Locale.ROOT)).sorted().toList());
	}

	/** What an action happens on: what its group does, or else what it says. */
	private static Set<On> events(JsonFields f, @Nullable Set<On> fallback) {
		if (f.group != null) {
			if (f.has("on")) {
				throw new JsonParseException(f.at("on") + " belongs on the group, not on an effect inside it");
			}
			return f.group;
		}
		if (fallback != null && !f.has("on")) {
			return fallback;
		}
		List<On> on = f.choices("on", On.class);
		if (on.isEmpty()) {
			throw new JsonParseException(f.at("on") + " should name at least one event");
		}
		return EnumSet.copyOf(on);
	}


	/** Refuses an effect that writes to held gear too often. */
	static void needsPace(JsonFields f, Trigger trigger) {
		if (!trigger.on().contains(On.HOLD)) {
			return;
		}
		LevelValue interval = f.still("interval", 0);
		for (int step = 0; step <= f.steps; step++) {
			if (interval.at(step) < MIN_COUNT_INTERVAL) {
				throw new JsonParseException(f.at("interval") + " should be at least " + MIN_COUNT_INTERVAL + " on hold");
			}
		}
	}

	private static Trigger trigger(JsonFields f, @Nullable Set<On> defaultOn, @Nullable Target defaultTarget, int defaultCost) {
		Set<On> on = events(f, defaultOn);

		// An attack is about the enemy; everything else is about the holder.
		boolean attack = Set.of(On.HIT, On.KILL, On.CRITICAL_HIT).containsAll(on);
		Target target = f.choice("target", Target.class,
				defaultTarget != null ? defaultTarget : attack ? Target.TARGET : Target.HOLDER);
		boolean nearby = target.isNearby();
		if (!nearby && f.has("nearby_type")) {
			throw new JsonParseException(f.at("nearby_type") + " only means something with one of the nearby targets");
		}
		if (!nearby && f.has("target_radius")) {
			throw new JsonParseException(f.at("target_radius") + " only means something with one of the nearby targets");
		}
		// Its own name is for effects that have another radius.
		String reach = f.has("target_radius") ? "target_radius" : "radius";
		LevelValue radius = nearby ? f.notNegative(reach, f.reach(reach)) : LevelValue.constant(0);
		List<TagOrElementLocation> nearbyType = nearby ? f.decode("nearby_type", IDS_OR_TAGS, List.of()) : List.of();
		LevelValue cost = f.notNegative("cost",
				defaultCost == 0 ? f.optionalLevel("cost", 0) : f.level("cost", defaultCost));
		try {
			return new Trigger(on, target, radius, nearbyType, cost);
		} catch (JsonParseException e) {
			throw new JsonParseException(f.at("on") + ": " + e.getMessage());
		}
	}

	/** Refuses {@code key} for an event that has nobody on the other end. */
	static void needsTarget(JsonFields f, String key, Set<On> on) {
		only(f, key, Trigger.WITH_TARGET.containsAll(on), namesOf(Trigger.WITH_TARGET));
	}

	/** Refuses {@code key} for an event that is not about an item. */
	static void needsItem(JsonFields f, String key, Set<On> on) {
		only(f, key, WITH_ITEM.containsAll(on), namesOf(WITH_ITEM));
	}



	static void only(JsonFields f, String key, boolean allowed, String events) {
		if (f.has(key) && !allowed) {
			throw new JsonParseException(f.at(key) + " only works for " + events);
		}
	}


	/** The blocks the field lists, or null without it. */
	@Nullable
	static Predicate<BlockState> blocks(JsonFields f, String key) {
		return f.has(key) ? blocks(f, key, List.of()) : null;
	}

	static Predicate<BlockState> blocks(JsonFields f, String key, List<TagOrElementLocation> fallback) {
		RegistryMatch<Block> match = match(f, key, BuiltInRegistries.BLOCK, "block", fallback);
		return state -> match.matches(state.typeHolder());
	}

	/** The items the field lists, or without it {@code otherwise} for all of them. */
	static Predicate<ItemStack> items(JsonFields f, String key, boolean otherwise) {
		RegistryMatch<Item> match = match(f, key, BuiltInRegistries.ITEM, "item", List.of());
		return f.has(key) ? stack -> match.matches(stack.typeHolder()) : stack -> otherwise;
	}

	private static <T> RegistryMatch<T> match(JsonFields f, String key, Registry<T> registry, String kind,
			List<TagOrElementLocation> fallback) {
		try {
			return new RegistryMatch<>(registry, kind, f.decode(key, IDS_OR_TAGS, fallback));
		} catch (JsonParseException e) {
			throw new JsonParseException(f.at(key) + ": " + e.getMessage());
		}
	}

	static List<TagOrElementLocation> tag(String namespace, String path) {
		return List.of(new TagOrElementLocation(Identifier.fromNamespaceAndPath(namespace, path), true));
	}

	/** The {@code share} of the weapon's damage, for a type that takes one, an {@code amount} or both. */
	static LevelValue shareOrAmount(JsonFields f) {
		if (!f.has("share") && !f.has("amount")) {
			throw new JsonParseException(f.at("share") + " or " + f.at("amount") + " is missing");
		}
		return f.notNegative("share", f.optionalLevel("share", 0));
	}

	/** For something nobody would do to themselves. */
	static void requireOther(JsonFields f, Trigger trigger) {
		if (trigger.target() == Target.HOLDER) {
			throw new JsonParseException(f.at("target") + " cannot be the holder here");
		}
	}
}
