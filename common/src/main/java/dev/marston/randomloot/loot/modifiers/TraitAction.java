package dev.marston.randomloot.loot.modifiers;

import org.jetbrains.annotations.Nullable;
import java.util.stream.Collectors;
import java.util.function.BooleanSupplier;
import java.util.Arrays;
import com.google.gson.JsonParseException;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * An effect that can happen on any event: the definition says when, and to whom. A
 * subclass only says what it does to one entity.
 */
public abstract class TraitAction extends TraitEffect implements EntityHurtModifier, EntityKillModifier,
		BlockBreakModifier, HoldModifier, WearerHurtModifier, UseModifier, HolderModifier {

	/** Whom an action happens to. */
	public enum Target {
		/** Whoever holds or wears the gear. */
		HOLDER,
		/** The entity that was hit or killed, or that hurt the wearer or struck their shield. */
		TARGET,
		/** Every hostile mob within {@code radius} of the holder. */
		NEARBY_MONSTERS,
		/** Every other player within {@code radius} of the holder. */
		NEARBY_PLAYERS,
		/** Every other living thing within {@code radius} of the holder. */
		NEARBY_ENTITIES;

		boolean isNearby() {
			return this != HOLDER && this != TARGET;
		}
	}

	/**
	 * When an action happens, and to whom.
	 *
	 * @param target     null for whoever is on the other end of the event, or else the holder
	 * @param radius     how far a nearby target reaches, in blocks
	 * @param nearbyType the kinds of entity a nearby target has to be; empty for any
	 * @param cost       the durability the gear pays each time the action does something
	 */
	public record Trigger(Set<On> on, @Nullable Target target, LevelValue radius, List<TagOrElementLocation> nearbyType,
			LevelValue cost) {

		static final Set<On> WITH_TARGET = Set.of(On.HIT, On.KILL, On.HURT, On.SHIELD_BLOCK, On.CRITICAL_HIT,
				On.DEATH, On.BREED, On.TRADE);

		public Trigger {
			if (on.isEmpty()) {
				throw new JsonParseException("it should name at least one event");
			}
			if (target == Target.TARGET && !WITH_TARGET.containsAll(on)) {
				throw new JsonParseException("only " + TraitEffectTypes.namesOf(WITH_TARGET) + " have a target");
			}
		}
	}

	/**
	 * The events that actions are answering right now, on the server thread. An action can
	 * cause the event it answers: two players who both hurt whoever hurts them would never
	 * stop. So while one answers an event, that event sets off no more actions.
	 */
	private static final Set<On> ANSWERING = EnumSet.noneOf(On.class);

	/** The hooks that carry events. */
	private static final Set<Class<?>> EVENTS = Arrays.stream(On.values()).map(on -> on.hook).collect(Collectors.toUnmodifiableSet());

	protected final Trigger trigger;

	/** The group this is in, if any. */
	@Nullable
	TraitAction group;

	/** The last event this did something on. Each is paid for once, whether done at once or put off. */
	@Nullable
	private TraitEvent paid;

	protected TraitAction(Trigger trigger) {
		this.trigger = trigger;
	}

	/** Does the thing to {@code subject}, on the server. False when there was nothing to do. */
	protected abstract boolean act(TraitEvent event, LivingEntity subject);

	/** Whether the action may run at all, asked once however many subjects there are. */
	protected boolean ready(TraitEvent event) {
		return true;
	}

	/** Called once after a run that did something. */
	protected void ran(TraitEvent event) {
	}

	@Override
	protected boolean wants(On on) {
		return this.trigger.on().contains(on);
	}

	/** The durability a run costs. */
	protected int cost() {
		return Math.round(at(this.trigger.cost()));
	}

	@Override
	public final boolean answers(Class<?> hook) {
		for (On on : this.trigger.on()) {
			if (on.hook == hook) {
				return true;
			}
		}
		// Anything else is not an event: a stat, or the note a hit effect takes.
		return !EVENTS.contains(hook) && hook.isInstance(this);
	}

	@Override
	public final void hurtEnemy(ItemStack weapon, LivingEntity target, LivingEntity attacker) {
		run(event());
	}

	@Override
	public final void onKill(ItemStack weapon, LivingEntity victim, LivingEntity killer) {
		run(event());
	}

	@Override
	public final void startBreak(ItemStack tool, BlockState broken, BlockPos pos, LivingEntity breaker) {
		run(event());
	}

	@Override
	public final void hold(ItemStack gear, ServerLevel level, LivingEntity holder) {
		run(event());
	}

	@Override
	public final float onWearerHurt(ItemStack armor, LivingEntity wearer, DamageSource source, float damage) {
		run(event());
		return damage;
	}

	@Override
	public final boolean useAnywhere() {
		return wants(On.USE);
	}

	@Override
	public final boolean use(Level level, Player player, InteractionHand hand) {
		return run(event());
	}

	@Override
	public final InteractionResult use(UseOnContext ctx) {
		return wants(On.USE_ON_BLOCK) && run(event()) ? InteractionResult.SUCCESS
				: InteractionResult.PASS;
	}

	/** What a client shows of a click on a block before the server has answered. PASS to show nothing. */
	protected InteractionResult predict(UseOnContext ctx) {
		return InteractionResult.SUCCESS;
	}

	@Override
	public final void onHolderEvent(TraitEvent event) {
		run(event);
	}

	/** Answers {@code event}, unless this happens inside another action's answer to one of its kind. */
	private boolean run(TraitEvent event) {
		if (!ANSWERING.add(event.on())) {
			return false;
		}
		try {
			return perform(event);
		} finally {
			ANSWERING.remove(event.on());
		}
	}

	/** Runs the action, and pays and starts the cooldown if it did something. */
	final boolean perform(TraitEvent event) {
		if (!ready(event)) {
			return false;
		}
		boolean acted = false;
		for (LivingEntity subject : subjects(event)) {
			acted |= act(event, subject);
		}
		if (acted) {
			finish(event);
		}
		return acted;
	}

	/** Pays for a run that did something, and starts the cooldown. */
	private void finish(TraitEvent event) {
		if (this.paid == event) {
			return;
		}
		this.paid = event;
		ran(event);
		TraitDispatch.spendDurability(event.gear(), cost(), event.holder(), event.holder().getEquipmentSlotForItem(event.gear()));
		startCooldown(event);
	}

	/**
	 * Lets {@code change} do something to the event's block. One that is breaking is still
	 * there on one loader and gone on the other, so that waits for the end of the tick.
	 */
	protected final boolean toBlock(TraitEvent event, LivingEntity subject, BooleanSupplier change) {
		if (event.on() != On.BLOCK_BREAK || subject != event.holder()) {
			return change.getAsBoolean();
		}
		Later.run(() -> {
			if (change.getAsBoolean()) {
				for (TraitAction action = this; action != null; action = action.group) {
					action.finish(event);
				}
			}
		});
		return false;
	}

	private List<? extends LivingEntity> subjects(TraitEvent event) {
		if (this.trigger.target() == null) {
			return List.of(event.other() != null ? event.other() : event.holder());
		}
		return switch (this.trigger.target()) {
		case HOLDER -> List.of(event.holder());
		case TARGET -> event.other() == null ? List.of() : List.of(event.other());
		// Monster covers most hostile mobs.
		case NEARBY_MONSTERS -> nearby(event, Monster.class);
		case NEARBY_PLAYERS -> nearby(event, Player.class);
		case NEARBY_ENTITIES -> nearby(event, LivingEntity.class);
		};
	}

	private <T extends LivingEntity> List<T> nearby(TraitEvent event, Class<T> kind) {
		double size = 2 * at(this.trigger.radius());
		return event.level().getEntitiesOfClass(kind, AABB.ofSize(event.holder().position(), size, size, size),
				entity -> entity != event.holder() && entity.isAlive() && !entity.isSpectator() && (this.trigger.nearbyType().isEmpty()
						|| Conditions.isOneOf(this.trigger.nearbyType(), entity)));
	}
}
