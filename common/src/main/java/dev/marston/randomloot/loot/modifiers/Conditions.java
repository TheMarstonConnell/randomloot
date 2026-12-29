package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.effects.BlockMatch;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What has to hold for a trait effect to happen, whichever type it is. {@link TraitDispatch}
 * asks before it runs an effect, so an effect class never checks any of this.
 *
 * <p>Made once for each effect of a definition and shared by every piece of gear with the
 * trait. So the cooldown is the holder's: a second copy of the gear does not get around it.
 * It is not saved with the world.
 */
final class Conditions {

	/** Something about the holder or the world that is cheap enough to ask every tick. */
	enum When {
		ALWAYS, CROUCHING, STANDING, SPRINTING, AIRBORNE, ON_FIRE, IN_WATER, UNDERWATER, IN_RAIN, DAY, NIGHT;

		private boolean holds(LivingEntity holder) {
			Level level = holder.level();
			return switch (this) {
			case ALWAYS -> true;
			case CROUCHING -> holder.isCrouching();
			case STANDING -> !holder.isCrouching();
			case SPRINTING -> holder.isSprinting();
			case AIRBORNE -> !holder.onGround();
			case ON_FIRE -> holder.isOnFire();
			case IN_WATER -> holder.isInWater();
			case UNDERWATER -> holder.isUnderWater();
			case IN_RAIN -> level.isRainingAt(holder.blockPosition());
			case DAY -> level.isBrightOutside();
			case NIGHT -> level.isDarkOutside();
			};
		}
	}

	/** What {@code requirements} may ask about: {@code this} is the holder, {@code target_entity} the other one. */
	static final ContextKeySet REQUIREMENT_KEYS = new ContextKeySet.Builder()
			.required(LootContextParams.THIS_ENTITY).required(LootContextParams.ORIGIN)
			.required(LootContextParams.TOOL).optional(LootContextParams.TARGET_ENTITY)
			.optional(LootContextParams.DAMAGE_SOURCE).optional(LootContextParams.BLOCK_STATE).build();

	/** For an effect that no event sets off. */
	static final Conditions NONE = new Conditions(Set.of(), LevelValue.constant(1), LevelValue.constant(0),
			LevelValue.constant(0), List.of(), null, null);

	private final Set<When> when;
	private final LevelValue chance;
	private final LevelValue interval;
	private final LevelValue cooldown;
	private final List<TagOrElementLocation> targetType;
	@Nullable
	private final BlockMatch blockType;
	@Nullable
	private final LootItemCondition requirements;

	/** The game time each holder's cooldown ends. Server thread only. */
	private final Map<UUID, Long> readyAt = new HashMap<>();

	/**
	 * @param when         all of these have to hold
	 * @param interval     seconds between runs while held; 0 for every tick
	 * @param cooldown     seconds after a run before the next for the same holder
	 * @param targetType   the kinds of entity the other one has to be; empty for any
	 * @param blockType    what the broken or clicked block has to be, or null
	 * @param requirements a vanilla loot condition, or null; never known on a client
	 */
	Conditions(Set<When> when, LevelValue chance, LevelValue interval, LevelValue cooldown,
			List<TagOrElementLocation> targetType, @Nullable BlockMatch blockType,
			@Nullable LootItemCondition requirements) {
		this.when = when;
		this.chance = chance;
		this.interval = interval;
		this.cooldown = cooldown;
		this.targetType = targetType;
		this.blockType = blockType;
		this.requirements = requirements;
	}

	/**
	 * Whether the effect may answer {@code event}. A client, which predicts right-clicks on
	 * blocks, cannot know the chance, cooldown and requirements, and assumes they hold.
	 */
	boolean allow(TraitEvent event, int step) {
		for (When state : this.when) {
			if (!state.holds(event.holder())) {
				return false;
			}
		}
		if (!this.targetType.isEmpty() && (event.other() == null || !isOneOf(this.targetType, event.other()))
				|| this.blockType != null && (event.block() == null || !this.blockType.matches(event.block()))) {
			return false;
		}
		if (event.level().isClientSide()) {
			return true;
		}

		long time = event.level().getGameTime();
		// Paced off the game clock: state stored on held gear resets the block being mined.
		if (event.on() == On.HOLD && time % Math.max(1, ticks(this.interval, step)) != 0) {
			return false;
		}
		if (time < this.readyAt.getOrDefault(event.holder().getUUID(), 0L)) {
			return false;
		}
		float chance = this.chance.at(step);
		if (chance < 1.0f && event.level().getRandom().nextFloat() >= chance) {
			return false;
		}
		return this.requirements == null || this.requirements.test(contextOf(event));
	}

	/** Starts the holder's cooldown, if the effect has one. */
	void ran(TraitEvent event, int step) {
		int ticks = ticks(this.cooldown, step);
		if (ticks > 0 && !event.level().isClientSide()) {
			long time = event.level().getGameTime();
			this.readyAt.values().removeIf(end -> end <= time);
			this.readyAt.put(event.holder().getUUID(), time + ticks);
		}
	}

	private static int ticks(LevelValue seconds, int step) {
		return Math.round(seconds.at(step) * 20);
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

	private static LootContext contextOf(TraitEvent event) {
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
