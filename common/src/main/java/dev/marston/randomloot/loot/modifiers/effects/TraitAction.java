package dev.marston.randomloot.loot.modifiers.effects;

import com.google.gson.JsonParseException;
import dev.marston.randomloot.loot.modifiers.BlockBreakModifier;
import dev.marston.randomloot.loot.modifiers.EntityHurtModifier;
import dev.marston.randomloot.loot.modifiers.EntityKillModifier;
import dev.marston.randomloot.loot.modifiers.HoldModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import dev.marston.randomloot.loot.modifiers.WearerHurtModifier;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Base for the general-purpose effects: one thing that happens to an entity, on whichever
 * events the definition names, when its conditions hold. A subclass says what happens in
 * {@link #act}; {@link Trigger} is everything a definition can say about when and to whom.
 */
public abstract class TraitAction extends TraitEffect implements EntityHurtModifier, EntityKillModifier,
		BlockBreakModifier, HoldModifier, WearerHurtModifier {

	/** An event an action can answer, and the hook that carries it. */
	public enum On {
		/** A melee hit with the gear landed. */
		HIT(EntityHurtModifier.class),
		/** The gear got credit for a kill. */
		KILL(EntityKillModifier.class),
		/** The gear broke a block. */
		BLOCK_BREAK(BlockBreakModifier.class),
		/** A tick of the gear being held or worn. */
		HOLD(HoldModifier.class),
		/** The wearer of the armor is about to take damage. */
		HURT(WearerHurtModifier.class);

		private final Class<?> hook;

		On(Class<?> hook) {
			this.hook = hook;
		}
	}

	/** Whom an action happens to. */
	public enum Target {
		/** Whoever holds or wears the gear. */
		HOLDER,
		/** The entity that was hit or killed, or that hurt the wearer. */
		TARGET,
		/** Every hostile mob within {@code radius} of the holder. */
		NEARBY_MONSTERS
	}

	/** A condition cheap enough to ask every tick. */
	public enum When {
		ALWAYS, IN_RAIN, UNDERWATER
	}

	/** What {@code requirements} may ask about: {@code this} is the holder, {@code target_entity} the other one. */
	public static final ContextKeySet REQUIREMENT_KEYS = new ContextKeySet.Builder()
			.required(LootContextParams.THIS_ENTITY).required(LootContextParams.ORIGIN)
			.required(LootContextParams.TOOL).optional(LootContextParams.TARGET_ENTITY)
			.optional(LootContextParams.DAMAGE_SOURCE).optional(LootContextParams.BLOCK_STATE).build();

	/**
	 * When an action happens, and to whom.
	 *
	 * @param radius       how far {@link Target#NEARBY_MONSTERS} reaches, in blocks
	 * @param interval     seconds between runs while held; 0 for every tick
	 * @param targetType   the kinds of entity the target has to be one of; empty for any
	 * @param requirements a vanilla loot condition, or null
	 */
	public record Trigger(Set<On> on, Target target, LevelValue radius, LevelValue chance, LevelValue interval,
			When when, List<TagOrElementLocation> targetType, @Nullable LootItemCondition requirements) {

		private static final Set<On> WITH_TARGET = Set.of(On.HIT, On.KILL, On.HURT);

		public Trigger {
			if (on.isEmpty()) {
				throw new JsonParseException("on should name at least one event");
			}
			if ((target == Target.TARGET || !targetType.isEmpty()) && !WITH_TARGET.containsAll(on)) {
				throw new JsonParseException("only hit, kill and hurt have a target");
			}
		}

		/** For a share of the weapon's damage. */
		void requireWeapon() {
			if (!Set.of(On.HIT, On.KILL).containsAll(this.on)) {
				throw new JsonParseException("share is of the damage a weapon deals, so it needs on: hit or kill");
			}
		}

		private boolean matches(LivingEntity target) {
			if (this.targetType.isEmpty()) {
				return true;
			}
			for (TagOrElementLocation type : this.targetType) {
				if (type.tag() ? target.is(TagKey.create(Registries.ENTITY_TYPE, type.id()))
						: target.typeHolder().is(type.id())) {
					return true;
				}
			}
			return false;
		}
	}

	/**
	 * What just happened.
	 *
	 * @param other the entity on the other end, or null when there is none
	 * @param pos   where it happened: the block that broke, else where the target or holder is
	 */
	protected record Event(On on, ItemStack gear, ServerLevel level, LivingEntity holder, @Nullable LivingEntity other,
			Vec3 pos, @Nullable DamageSource source, @Nullable BlockState broken) {
	}

	/**
	 * The events that actions are answering right now, on the server thread. An action can
	 * cause the event it answers: two players who both hurt whoever hurts them would never
	 * stop. So while one answers an event, that event sets off no more actions.
	 */
	private static final Set<On> ANSWERING = EnumSet.noneOf(On.class);

	protected final Trigger trigger;

	protected TraitAction(Trigger trigger) {
		this.trigger = trigger;
	}

	/** Does the thing to {@code subject}. */
	protected abstract void act(Event event, LivingEntity subject);

	@Override
	public final boolean answers(Class<?> hook) {
		for (On on : this.trigger.on()) {
			if (on.hook == hook) {
				return true;
			}
		}
		return false;
	}

	@Override
	public final void hurtEnemy(ItemStack weapon, LivingEntity target, LivingEntity attacker) {
		run(new Event(On.HIT, weapon, (ServerLevel) target.level(), attacker, target, target.position(), null, null));
	}

	@Override
	public final void onKill(ItemStack weapon, LivingEntity victim, LivingEntity killer) {
		run(new Event(On.KILL, weapon, (ServerLevel) victim.level(), killer, victim, victim.position(), null, null));
	}

	@Override
	public final void startBreak(ItemStack tool, BlockState broken, BlockPos pos, LivingEntity breaker) {
		run(new Event(On.BLOCK_BREAK, tool, (ServerLevel) breaker.level(), breaker, null, Vec3.atBottomCenterOf(pos), null, broken));
	}

	@Override
	public final void hold(ItemStack gear, ServerLevel level, LivingEntity holder) {
		// Paced off the game clock: state stored on held gear resets the block being mined.
		int ticks = Math.max(1, Math.round(at(this.trigger.interval()) * 20));
		if (level.getGameTime() % ticks == 0) {
			run(new Event(On.HOLD, gear, level, holder, null, holder.position(), null, null));
		}
	}

	@Override
	public final float onWearerHurt(ItemStack armor, LivingEntity wearer, DamageSource source, float damage) {
		LivingEntity attacker = source.getEntity() instanceof LivingEntity living && living != wearer ? living : null;
		run(new Event(On.HURT, armor, (ServerLevel) wearer.level(), wearer, attacker, wearer.position(), source, null));
		return damage;
	}

	private void run(Event event) {
		if (ANSWERING.contains(event.on()) || !conditionsHold(event)) {
			return;
		}

		ANSWERING.add(event.on());
		try {
			actOnTargets(event);
		} finally {
			ANSWERING.remove(event.on());
		}
	}

	private void actOnTargets(Event event) {
		switch (this.trigger.target()) {
		case HOLDER -> act(event, event.holder());
		case TARGET -> {
			if (event.other() != null) {
				act(event, event.other());
			}
		}
		case NEARBY_MONSTERS -> {
			double size = 2 * at(this.trigger.radius());
			// Monster covers most hostile mobs.
			for (Monster mob : event.level().getEntitiesOfClass(Monster.class,
					AABB.ofSize(event.holder().position(), size, size, size))) {
				act(event, mob);
			}
		}
		}
	}

	private boolean conditionsHold(Event event) {
		LivingEntity holder = event.holder();
		boolean when = switch (this.trigger.when()) {
		case ALWAYS -> true;
		case IN_RAIN -> event.level().isRainingAt(holder.blockPosition());
		case UNDERWATER -> holder.isUnderWater();
		};
		if (!when || !this.trigger.targetType().isEmpty()
				&& (event.other() == null || !this.trigger.matches(event.other()))) {
			return false;
		}

		float chance = at(this.trigger.chance());
		if (chance < 1.0f && event.level().getRandom().nextFloat() >= chance) {
			return false;
		}
		return this.trigger.requirements() == null || this.trigger.requirements().test(contextOf(event));
	}

	private static LootContext contextOf(Event event) {
		LootParams params = new LootParams.Builder(event.level())
				.withParameter(LootContextParams.THIS_ENTITY, event.holder())
				.withParameter(LootContextParams.ORIGIN, event.pos())
				.withParameter(LootContextParams.TOOL, event.gear())
				.withOptionalParameter(LootContextParams.TARGET_ENTITY, event.other())
				.withOptionalParameter(LootContextParams.DAMAGE_SOURCE, event.source())
				.withOptionalParameter(LootContextParams.BLOCK_STATE, event.broken()).create(REQUIREMENT_KEYS);
		return new LootContext.Builder(params).create(Optional.<Identifier>empty());
	}
}
