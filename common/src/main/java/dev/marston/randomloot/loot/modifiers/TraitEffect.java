package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.advancements.ModCriteria;
import dev.marston.randomloot.loot.GearTags;
import dev.marston.randomloot.loot.LootItem;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * One effect of a trait on one piece of gear. What it does is in the functions below, which
 * its type sets ({@link TraitEffectTypes}): most only set {@link #act}. {@link TraitDispatch}
 * asks them.
 */
public final class TraitEffect {

	/** Does it to {@code subject}. True if there was something to do: only then does it cost anything. */
	@FunctionalInterface
	interface Act {
		boolean on(TraitEvent event, LivingEntity subject);
	}

	/** What a hit's damage, or an event's drops, become. The same object for no change. */
	@FunctionalInterface
	interface Change<T> {
		T of(TraitEvent event, T from);
	}

	/** The events being answered. An effect that sets off its own event would never stop. */
	private static final Set<On> ANSWERING = EnumSet.noneOf(On.class);
	private static boolean dealingBonus;

	final Trait trait;
	final EffectDeclaration declaration;
	/** The group it is in. */
	@Nullable
	private final TraitEffect group;
	/** The effects in it, for a group. */
	List<TraitEffect> children = List.of();
	/** What it keeps on the gear, and for a group what those in it keep. */
	final List<Stored<?>> stored = new ArrayList<>();
	private final Map<String, Stored<? extends Number>> shown = new HashMap<>();

	final Trigger trigger;
	@Nullable
	Act act;
	/** Asked once per event, before any subject. */
	Predicate<TraitEvent> ready = event -> true;
	/** Told once per event that did something. */
	Consumer<TraitEvent> ran = event -> {
	};
	LevelValue cost;
	/** What a click does on the client, which most cannot tell. */
	Function<UseOnContext, InteractionResult> predict = click -> InteractionResult.SUCCESS;
	@Nullable
	Change<Float> damage;
	@Nullable
	Change<List<ItemStack>> drops;
	/** A share added to the gear's stats. */
	@Nullable
	LevelValue speed;
	/** Whether {@link #speed} depends on the holder, so that only mining can ask for it. */
	boolean heldSpeed;
	/** What the durability the gear is about to lose becomes. */
	@Nullable
	Change<Float> wear;
	/** A line for the tooltip, or null. */
	Function<@Nullable Level, @Nullable Component> lore = level -> null;
	Consumer<RandomSource> granted = random -> {
	};

	@Nullable
	private Moment moment;
	/** The event it has paid for. */
	@Nullable
	private TraitEvent paid;

	TraitEffect(Trait trait, EffectDeclaration declaration, @Nullable TraitEffect group) {
		this.trait = trait;
		this.declaration = declaration;
		this.group = group;
		this.trigger = declaration.trigger();
		this.cost = this.trigger.cost();
		declaration.setup().accept(this);
	}

	static boolean isDealingBonus() {
		return dealingBonus;
	}

	/** Whether it does something on this event. */
	public boolean answers(On on) {
		return this.act != null && this.trigger.on().contains(on);
	}

	/** Whether the definition's conditions let it happen this time. */
	boolean allows(TraitEvent event) {
		during(event);
		return this.declaration.conditions().allow(this.moment);
	}

	/** From here on, numbers that follow the game follow this event. */
	void during(TraitEvent event) {
		this.moment = new Moment(this.trait, event);
	}

	void startCooldown(TraitEvent event) {
		this.declaration.conditions().ran(new Moment(this.trait, event));
	}

	// ---- numbers and what the gear keeps ----

	/** The number at the trait's level, and during the event if it follows the game. */
	float at(LevelValue value) {
		return this.moment == null ? value.at(this.trait.step()) : value.at(this.moment);
	}

	int whole(LevelValue value) {
		return Math.round(at(value));
	}

	/** Whether the number cannot be told outside an event, so a tooltip has to leave it out. */
	boolean unknown(LevelValue value) {
		return this.moment == null && value.isLive();
	}

	Stored<Integer> stored(String key, int initial) {
		return stored(key, initial, CompoundTag::getIntOr, CompoundTag::putInt);
	}

	Stored<Long> stored(String key, long initial) {
		return stored(key, initial, CompoundTag::getLongOr, CompoundTag::putLong);
	}

	<T> Stored<T> stored(String key, T initial, Stored.Reader<T> reader, Stored.Writer<T> writer) {
		Stored<T> field = new Stored<>(key, initial, reader, writer);
		for (TraitEffect effect = this; effect != null; effect = effect.group) {
			effect.stored.add(field);
		}
		return field;
	}

	/** A number the gear keeps, so that it stays as made when the definition changes. Only a fixed one can be. */
	LevelValue kept(String name, String key, LevelValue value) {
		return value.isFixed() ? shown(name, stored(key, value.at(0), CompoundTag::getFloatOr, CompoundTag::putFloat)) : value;
	}

	LevelValue keptWhole(String name, String key, LevelValue value) {
		return value.isFixed() ? shown(name, stored(key, Math.round(value.at(0)))) : value;
	}

	private LevelValue shown(String name, Stored<? extends Number> field) {
		this.shown.put(name, field);
		return step -> field.get().floatValue();
	}

	/** What a description calls {@code name}, or null. */
	@Nullable
	Object described(String name) {
		if (this.shown.containsKey(name)) {
			return this.shown.get(name).get();
		}
		LevelValue number = this.declaration.numbers().get(name);
		return number != null ? (Object) at(number)
				: this.declaration.words().containsKey(name) ? this.declaration.words().get(name).get() : null;
	}

	@Nullable
	public Component writeDetailsToLore(@Nullable Level level) {
		return this.lore.apply(level);
	}

	// ---- doing it ----

	/** Does it, unless this kind of event is being answered already. */
	boolean run(TraitEvent event) {
		if (!ANSWERING.add(event.on())) {
			return false;
		}
		try {
			return perform(event);
		} finally {
			ANSWERING.remove(event.on());
		}
	}

	boolean perform(TraitEvent event) {
		if (!this.ready.test(event)) {
			return false;
		}
		boolean acted = false;
		for (LivingEntity subject : subjects(event)) {
			acted |= this.act.on(event, subject);
		}
		if (acted) {
			finish(event);
		}
		return acted;
	}

	/** Pays for the event, once. */
	private void finish(TraitEvent event) {
		if (this.paid != event) {
			this.paid = event;
			this.ran.accept(event);
			ModCriteria.traitUsed(event.holder(), this.trait);
			TraitDispatch.spendDurability(event.gear(), whole(this.cost), event.holder(),
					event.holder().getEquipmentSlotForItem(event.gear()));
			startCooldown(event);
		}
	}

	/** Changes a block at {@code subject}. The one being broken is still there, so that waits for the next tick. */
	boolean toBlock(TraitEvent event, LivingEntity subject, BooleanSupplier change) {
		if (event.on() != On.BLOCK_BREAK || subject != event.holder()) {
			return change.getAsBoolean();
		}
		Later.run(() -> afterwards(event, change));
		return false;
	}

	/** Something the effect only gets to once the event is over. It pays if that did something. */
	void afterwards(TraitEvent event, BooleanSupplier act) {
		// The same event may have happened again since, and used the charge or started the cooldown.
		this.trait.load(GearTags.read(event.gear(), Modifier.MODTAG).getCompoundOrEmpty(this.trait.tagName()));
		TraitEffect outer = this;
		for (TraitEffect effect = this; effect != null; effect = effect.group) {
			if (effect.paid != event && (!effect.ready.test(event) || effect.declaration.conditions().isCoolingDown(event))) {
				return;
			}
			outer = effect;
		}
		if (act.getAsBoolean()) {
			// The event has been saved without this.
			TraitDispatch.saving(event, outer, () -> {
				for (TraitEffect effect = this; effect != null; effect = effect.group) {
					effect.finish(event);
				}
				return true;
			});
		}
	}

	private List<? extends LivingEntity> subjects(TraitEvent event) {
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
				entity -> entity != event.holder() && entity.isAlive() && !entity.isSpectator()
						&& (this.trigger.nearbyType().isEmpty() || Conditions.isOneOf(this.trigger.nearbyType(), entity)));
	}

	// ---- damage ----

	/** The attack damage a share is a share of: the gear's, or for armor what its wearer hits with. */
	static float weaponDamage(TraitEvent event) {
		ItemStack weapon = event.gear().getItem() instanceof LootItem ? event.gear() : event.holder().getMainHandItem();
		if (weapon.getItem() instanceof LootItem) {
			return LootItem.getAttackDamage(weapon, LootUtils.getToolType(weapon));
		}
		return event.holder().getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
				? (float) event.holder().getAttributeValue(Attributes.ATTACK_DAMAGE) : 1;
	}

	/**
	 * Hurts somebody on top of the hit that just landed, whose damage cooldown would swallow
	 * it. False for no damage, or somebody who cannot be hurt or is already dead.
	 */
	static boolean dealBonusDamage(TraitEvent event, LivingEntity hurtee, float amount) {
		if (amount <= 0.0f || !(hurtee.level() instanceof ServerLevel level)) {
			return false;
		}
		LivingEntity hurter = event.holder();
		// Hitting back is no attack, and no hit of the holder's has started a damage cooldown.
		boolean back = event.on() == On.HURT || event.on() == On.SHIELD_BLOCK;
		if (!back) {
			hurtee.damageCooldownTime = 0;
		}
		DamageSource source = back ? hurter.damageSources().thorns(hurter)
				: hurter instanceof Player player ? hurter.damageSources().playerAttack(player)
				: hurter.damageSources().mobAttack(hurter);
		boolean outer = dealingBonus;
		dealingBonus = true;
		try {
			return hurtee.hurtServer(level, source, amount);
		} finally {
			dealingBonus = outer;
		}
	}
}
