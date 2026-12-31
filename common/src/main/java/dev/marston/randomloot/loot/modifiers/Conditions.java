package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.jetbrains.annotations.Nullable;

/**
 * What has to hold for a trait effect to happen, whichever type it is. {@link TraitDispatch}
 * asks before it runs an effect, so an effect class never checks any of this.
 *
 * <p>Made once for each effect of a definition and shared by every piece of gear with the
 * trait. So the cooldown is the holder's: a second copy of the gear does not get around it.
 * It is not saved with the world.
 */
public final class Conditions {

	/** Something about the holder or the world that is cheap enough to ask every tick. */
	public enum When implements Check {
		ALWAYS(holder -> true),
		CROUCHING(LivingEntity::isCrouching),
		STANDING(holder -> !holder.isCrouching()),
		SPRINTING(LivingEntity::isSprinting),
		AIRBORNE(holder -> !holder.onGround()),
		FULL_HEALTH(entity -> entity.getHealth() >= entity.getMaxHealth()),
		ON_FIRE(LivingEntity::isOnFire),
		IN_WATER(LivingEntity::isInWater),
		UNDERWATER(LivingEntity::isUnderWater),
		IN_RAIN(holder -> holder.level().isRainingAt(holder.blockPosition())),
		DAY(holder -> holder.level().isBrightOutside()),
		NIGHT(holder -> holder.level().isDarkOutside()),
		CLEAR(holder -> !holder.level().isRaining()),
		RAINING(holder -> holder.level().isRaining()),
		THUNDERING(holder -> holder.level().isThundering()),
		/** Whoever got the gear first. */
		OWNER(null),
		/** The first piece in use with this trait, so that a bonus for a whole set comes once. */
		FIRST_OF_SET(null);

		@Nullable
		private final Predicate<LivingEntity> state;

		When(@Nullable Predicate<LivingEntity> state) {
			this.state = state;
		}

		@Override
		public boolean holds(Moment moment) {
			LivingEntity holder = moment.event().holder();
			return this == FIRST_OF_SET ? TraitSets.isFirst(moment)
					: this == OWNER ? LootUtils.getOwnerUUID(moment.event().gear()).equals(holder.getStringUUID()) : this.state.test(holder);
		}

		/** Whether it is about the holder's gear, and so about nobody else. */
		public boolean isAboutGear() {
			return this.state == null;
		}

		/** Whether it holds for the other entity of the event. */
		boolean holdsForTarget(TraitEvent event) {
			// A hit has landed already, so its event says what the target had before.
			return event.other() != null && (this == FULL_HEALTH && Set.of(On.HIT, On.KILL, On.CRITICAL_HIT).contains(event.on())
					? event.wasUnhurt() : this.state.test(event.other()));
		}
	}

	/** What {@code requirements} may ask about: {@code this} is the holder, {@code target_entity} the other one. */
	static final ContextKeySet REQUIREMENT_KEYS = new ContextKeySet.Builder()
			.required(LootContextParams.THIS_ENTITY).required(LootContextParams.ORIGIN)
			.required(LootContextParams.TOOL).optional(LootContextParams.TARGET_ENTITY)
			.optional(LootContextParams.DAMAGE_SOURCE).optional(LootContextParams.BLOCK_STATE).build();

	/** All of these have to hold. */
	private final List<Check> when;
	/** The same, but only asked on the server and after the pauses are over. */
	private final List<Check> then = new ArrayList<>();
	/** Seconds between runs while held; 0 for every tick. */
	private LevelValue interval = LevelValue.constant(0);
	/** Seconds after a run before the next for the same holder. */
	private LevelValue cooldown = LevelValue.constant(0);
	/** Only every so many times that all the rest holds. */
	LevelValue every = LevelValue.constant(1);
	/** The counter {@link #every} uses. A dot keeps it apart from the ones a definition names. */
	final String everyCounter;

	/** The game time each holder's cooldown ends. Server thread only. */
	private final Map<UUID, Long> readyAt = new HashMap<>();

	/** Only {@code when}, for what no event sets off. */
	static Conditions when(JsonFields f) {
		return new Conditions(f, Set.of(On.HOLD), When.ALWAYS);
	}

	private Conditions(JsonFields f, Set<On> on, When usual) {
		this.when = new ArrayList<>(f.has("when") ? Check.readAll(f, "when", on) : List.of(usual));
		this.everyCounter = "every." + f.path();
	}

	/** The fields every type shares, for one that happens on {@code on}. */
	static Conditions read(JsonFields f, Set<On> on, When usual) {
		Conditions read = new Conditions(f, on, usual);
		TraitEffectTypes.only(f, "interval", on.contains(On.HOLD), "hold");
		TraitEffectTypes.only(f, "every", !on.contains(On.HOLD), "events other than hold, which has interval");
		TraitEffectTypes.only(f, "health_below", on.contains(On.LOW_HEALTH), "low_health");
		TraitEffectTypes.only(f, "custom_event", on.contains(On.CUSTOM), "custom");
		// Inside a group, the group has asked already.
		if (f.has("health_below") || on.contains(On.LOW_HEALTH) && f.group == null) {
			LevelValue below = f.has("health_below") ? f.chance("health_below") : LevelValue.constant(0.3f);
			// Only as it drops past the line, not with every hit below it.
			read.when.add(m -> m.event().on() != On.LOW_HEALTH
					|| m.event().before() > below.at(m) && m.event().amount() <= below.at(m));
		}
		if (on.contains(On.CUSTOM) && (f.group == null || f.has("custom_event"))) {
			Identifier name = f.decode("custom_event", Identifier.CODEC);
			read.when.add(m -> m.event().on() != On.CUSTOM || name.equals(m.event().name()));
		}
		for (String key : List.of("target_type", "block_type", "chance", "requirements")) {
			if (f.has(key)) {
				Check check = Check.read(f, key, on);
				(check.knownToClient() ? read.when : read.then).add(check);
			}
		}
		read.interval = f.notNegative("interval", f.optionalLevel("interval", 0));
		read.cooldown = f.notNegative("cooldown", f.optionalLevel("cooldown", 0));
		read.every = f.has("every") ? f.count("every", 1, 1) : read.every;
		return read;
	}

	boolean knownToClient() {
		return this.when.stream().allMatch(Check::knownToClient);
	}

	/** Whether the effect may happen. On a client, as far as it knows. */
	boolean allow(Moment moment) {
		TraitEvent event = moment.event();
		boolean client = event.level().isClientSide();
		if (!this.when.stream().allMatch(check -> client && !check.knownToClient() || check.holds(moment))) {
			return false;
		}
		if (client) {
			return true;
		}
		long time = event.level().getGameTime();
		// Paced off the game clock: state stored on held gear resets the block being mined.
		if (event.on() == On.HOLD && time % Math.max(1, ticks(this.interval, moment)) != 0
				|| isCoolingDown(event)
				|| !this.then.stream().allMatch(check -> check.holds(moment))) {
			return false;
		}
		int every = Math.round(this.every.at(moment));
		if (every <= 1) {
			return true;
		}
		// Last, so that it counts the times everything else held.
		String trait = moment.trait().tagName();
		int count = Counters.get(event.gear(), trait, this.everyCounter, time) + 1;
		Counters.set(event.gear(), trait, this.everyCounter, count >= every ? 0 : count, 0);
		return count >= every;
	}

	boolean isCoolingDown(TraitEvent event) {
		return event.level().getGameTime() < this.readyAt.getOrDefault(event.holder().getUUID(), 0L);
	}

	/** Starts the holder's cooldown, if the effect has one. */
	void ran(Moment moment) {
		TraitEvent event = moment.event();
		int ticks = ticks(this.cooldown, moment);
		if (ticks > 0 && !event.level().isClientSide()) {
			long time = event.level().getGameTime();
			this.readyAt.values().removeIf(end -> end <= time);
			this.readyAt.put(event.holder().getUUID(), time + ticks);
		}
	}

	private static int ticks(LevelValue seconds, Moment moment) {
		return Math.round(seconds.at(moment) * 20);
	}

	/** Whether {@code entity} is one of {@code types}, which are ids and #tags. */
	static boolean isOneOf(List<TagOrElementLocation> types, LivingEntity entity) {
		for (TagOrElementLocation type : types) {
			if (type.tag() ? entity.is(TagKey.create(Registries.ENTITY_TYPE, type.id()))
					: entity.typeHolder().is(type.id())) {
				return true;
			}
		}
		return false;
	}

	static LootContext contextOf(TraitEvent event) {
		LootParams params = new LootParams.Builder(event.serverLevel())
				.withParameter(LootContextParams.THIS_ENTITY, event.holder())
				.withParameter(LootContextParams.ORIGIN, event.pos())
				.withParameter(LootContextParams.TOOL, event.gear())
				.withOptionalParameter(LootContextParams.TARGET_ENTITY, event.other())
				.withOptionalParameter(LootContextParams.DAMAGE_SOURCE, event.source())
				.withOptionalParameter(LootContextParams.BLOCK_STATE, event.block()).create(REQUIREMENT_KEYS);
		return new LootContext.Builder(params).create(Optional.<Identifier>empty());
	}
}
