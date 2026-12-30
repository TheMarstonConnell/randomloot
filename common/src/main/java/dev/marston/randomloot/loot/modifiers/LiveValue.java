package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.loot.LootUtils;
import com.google.gson.JsonParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntBiFunction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;

/**
 * A number in a trait definition that follows something in the game:
 *
 * <pre>
 * { "from": "missing_health", "times": 0.25, "plus": 1, "min": 0, "max": 5 }
 * </pre>
 *
 * <p>Only {@code from} is required. The rest may grow with the trait's level.
 */
final class LiveValue implements LevelValue {

	/** What a number can follow. */
	enum Source {
		HEALTH(m -> holder(m).getHealth()),
		MAX_HEALTH(m -> holder(m).getMaxHealth()),
		MISSING_HEALTH(m -> missingHealth(holder(m))),
		HEALTH_SHARE(m -> healthShare(holder(m))),
		HUNGER(m -> holder(m) instanceof Player player ? player.getFoodData().getFoodLevel() : 20),
		ARMOR(m -> holder(m).getArmorValue()),
		EXPERIENCE_LEVEL(m -> holder(m) instanceof Player player ? player.experienceLevel : 0),
		HEIGHT(m -> holder(m).getY()),
		LIGHT(m -> m.event().level().getMaxLocalRawBrightness(holder(m).blockPosition())),
		FALL_DISTANCE(m -> m.event().on() == On.LAND ? m.event().amount() : holder(m).fallDistance),
		DURABILITY(m -> m.event().gear().getMaxDamage() - m.event().gear().getDamageValue()),
		DURABILITY_USED(m -> wornShare(m.event().gear())),
		TRAIT_LEVEL(m -> m.trait().step() + 1),
		RANDOM(m -> m.event().level().getRandom().nextFloat()),
		/** The hit's damage, as it was taken; for a hurt wearer, as it is about to be; for a block, what it stopped. */
		DAMAGE(m -> m.event().amount(), On.HIT, On.HURT, On.SHIELD_BLOCK, On.CRITICAL_HIT),
		/** How much of the event there was, whatever that is for each. */
		AMOUNT(m -> m.event().amount()),
		GEAR_LEVEL(m -> LootUtils.getLevel(m.event().gear())),
		TARGET_HEALTH(m -> m.event().other() == null ? 0 : m.event().other().getHealth(), TraitAction.Trigger.WITH_TARGET),
		TARGET_MAX_HEALTH(m -> m.event().other() == null ? 0 : m.event().other().getMaxHealth(),
				TraitAction.Trigger.WITH_TARGET),
		TARGET_MISSING_HEALTH(m -> m.event().other() == null ? 0 : missingHealth(m.event().other()),
				TraitAction.Trigger.WITH_TARGET),
		TARGET_HEALTH_SHARE(m -> m.event().other() == null ? 0 : healthShare(m.event().other()),
				TraitAction.Trigger.WITH_TARGET),
		TARGET_ARMOR(m -> m.event().other() == null ? 0 : m.event().other().getArmorValue(),
				TraitAction.Trigger.WITH_TARGET),
		TARGET_DISTANCE(m -> m.event().other() == null ? 0 : m.event().other().distanceTo(holder(m)),
				TraitAction.Trigger.WITH_TARGET),
		// These take a field of their own.
		NEARBY_MONSTERS(null),
		NEARBY_PLAYERS(null),
		NEARBY_ENTITIES(null),
		COUNTER(null),
		TRAIT_PIECES(null),
		TRAIT_LEVELS(null);

		private final ToDoubleFunction<Moment> reader;
		/** The events that have it; empty for all. */
		final Set<On> needs;

		Source(ToDoubleFunction<Moment> reader, On... needs) {
			this(reader, Set.of(needs));
		}

		Source(ToDoubleFunction<Moment> reader, Set<On> needs) {
			this.reader = reader;
			this.needs = needs;
		}
	}

	/** Far beyond anything useful, and small enough that arithmetic on it stays sane. */
	private static final double LIMIT = 1_000_000;

	private final ToDoubleFunction<Moment> source;
	private final LevelValue times;
	private final LevelValue plus;
	private final LevelValue min;
	private final LevelValue max;

	private LiveValue(ToDoubleFunction<Moment> source, LevelValue times, LevelValue plus, LevelValue min, LevelValue max) {
		this.source = source;
		this.times = times;
		this.plus = plus;
		this.min = min;
		this.max = max;
	}

	/** Reads {@code from} with everything that scales it. */
	static LiveValue read(JsonFields f) {
		return new LiveValue(source(f), f.still("times", 1), f.still("plus", 0),
				f.has("min") ? f.still("min", 0) : LevelValue.constant((float) -LIMIT),
				f.has("max") ? f.still("max", 0) : LevelValue.constant((float) LIMIT));
	}

	/** Reads {@code from} and the fields its source takes. */
	static ToDoubleFunction<Moment> source(JsonFields f) {
		Source source = f.choice("from", Source.class);
		f.live.add(source);
		return switch (source) {
		case NEARBY_MONSTERS -> nearby(f, source, Monster.class);
		case NEARBY_PLAYERS -> nearby(f, source, Player.class);
		case NEARBY_ENTITIES -> nearby(f, source, LivingEntity.class);
		case COUNTER -> {
			String name = f.counter("counter");
			f.countersRead.putIfAbsent(name, f.at("counter"));
			yield m -> Counters.get(m.event().gear(), m.trait().tagName(), name, m.event().level().getGameTime());
		}
		case TRAIT_LEVEL -> {
			if (!f.has("trait")) {
				yield source.reader;
			}
			String trait = f.trait("trait");
			yield m -> TraitSets.level(m.event().gear(), trait);
		}
		case TRAIT_PIECES -> ofSet(f, TraitSets::pieces);
		case TRAIT_LEVELS -> ofSet(f, TraitSets::levels);
		default -> source.reader;
		};
	}

	/** A number about everything the holder has in use with {@code trait}, or with this trait. */
	private static ToDoubleFunction<Moment> ofSet(JsonFields f, ToIntBiFunction<LivingEntity, String> reader) {
		String trait = f.has("trait") ? f.trait("trait") : null;
		return m -> reader.applyAsInt(holder(m), trait == null ? m.trait().tagName() : trait);
	}

	@Override
	public boolean isLive() {
		return true;
	}

	@Override
	public float at(int step) {
		throw new IllegalStateException("this number depends on more than the level");
	}

	@Override
	public float at(Moment moment) {
		int step = moment.trait().step();
		double from = Math.clamp(this.source.applyAsDouble(moment), -LIMIT, LIMIT);
		double value = Math.min(Math.max(from * this.times.at(step) + this.plus.at(step), this.min.at(step)), this.max.at(step));
		return Double.isNaN(value) ? 0 : (float) Math.clamp(value, -LIMIT, LIMIT);
	}

	private static LivingEntity holder(Moment moment) {
		return moment.event().holder();
	}

	private static double missingHealth(LivingEntity entity) {
		return Math.max(0, entity.getMaxHealth() - entity.getHealth());
	}

	private static double healthShare(LivingEntity entity) {
		return entity.getMaxHealth() <= 0 ? 0 : entity.getHealth() / entity.getMaxHealth();
	}

	private static double wornShare(ItemStack gear) {
		return gear.getMaxDamage() <= 0 ? 0 : (double) gear.getDamageValue() / gear.getMaxDamage();
	}

	// ---- counting who is near ----

	private record Count(UUID holder, Source kind, int radius) {
	}

	private record Counted(long time, int found) {
		/** A time before the count is another world's. */
		boolean expired(long now) {
			return now < this.time || now >= this.time + COUNT_LASTS;
		}
	}

	/** Ticks a count stands for held gear, which would otherwise search the world every tick. */
	private static final int COUNT_LASTS = 10;
	private static final Map<Count, Counted> COUNTS = new HashMap<>();
	private static long lastSweep;

	private static ToDoubleFunction<Moment> nearby(JsonFields f, Source kind, Class<? extends LivingEntity> type) {
		f.refuseLive("radius");
		LevelValue reach = f.count("radius", 8, 1);
		for (int step = 0; step <= f.steps; step++) {
			if (reach.at(step) > JsonFields.MAX_REACH) {
				throw new JsonParseException(f.at("radius") + " should be at most " + JsonFields.MAX_REACH + ", not " + reach.at(step));
			}
		}
		return m -> {
			int radius = Math.round(reach.at(m));
			// The counts are the server's.
			if (m.event().on() != On.HOLD || m.event().level().isClientSide()) {
				return count(m, type, radius);
			}
			long time = m.event().level().getGameTime();
			Count key = new Count(holder(m).getUUID(), kind, radius);
			Counted counted = COUNTS.get(key);
			if (counted == null || counted.expired(time)) {
				counted = new Counted(time, count(m, type, radius));
				if (time < lastSweep || time >= lastSweep + COUNT_LASTS) {
					COUNTS.values().removeIf(old -> old.expired(time));
					lastSweep = time;
				}
				COUNTS.put(key, counted);
			}
			return counted.found();
		};
	}

	private static int count(Moment moment, Class<? extends LivingEntity> type, int radius) {
		LivingEntity holder = holder(moment);
		return moment.event().level().getEntitiesOfClass(type,
				AABB.ofSize(holder.position(), 2 * radius, 2 * radius, 2 * radius),
				entity -> entity != holder && entity.isAlive() && !entity.isSpectator()).size();
	}
}
