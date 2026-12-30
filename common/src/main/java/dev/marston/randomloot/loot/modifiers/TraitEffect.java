package dev.marston.randomloot.loot.modifiers;

import net.minecraft.world.entity.ai.attributes.Attributes;
import java.util.function.Consumer;
import dev.marston.randomloot.loot.LootItem;
import dev.marston.randomloot.loot.LootUtils;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Trait effect: one thing a trait does. A trait definition lists its effects by type
 * ({@link TraitEffectTypes}) with the numbers each should use; a subclass holds the code.
 *
 * <p>A subclass implements the hook interface of each event it reacts to
 * ({@link EntityHurtModifier}, {@link HoldModifier}, ...). It takes its numbers in its
 * constructor, turns one that grows with the trait into a value with {@link #at}, and
 * declares a field the gear must keep with {@link #stored}. {@link Trait} makes a fresh
 * instance for every trait it makes, so a stored field belongs to one piece of gear.
 */
public abstract class TraitEffect {

	/** Set while bonus damage lands, which looks like one more hit with the weapon. Server thread only. */
	private static boolean dealingBonus;

	private Trait trait;
	private EffectDeclaration declaration;
	/** The event being answered, or null outside of one. */
	@Nullable
	private Moment moment;
	/** Gear loads its traits anew for each event, so this is about the current one. */
	private boolean acted;

	final List<Stored<?>> stored = new ArrayList<>();
	private Map<String, Stored<? extends Number>> shown = Map.of();

	void bind(Trait trait, EffectDeclaration declaration) {
		this.trait = trait;
		this.declaration = declaration;
	}

	static boolean isDealingBonus() {
		return dealingBonus;
	}

	/** The trait this effect belongs to. */
	protected final Trait trait() {
		return this.trait;
	}

	/** Whether this effect wants the event {@code hook} carries. */
	public boolean answers(Class<?> hook) {
		return hook.isInstance(this);
	}

	/** Whether the definition's conditions let this effect answer {@code event} now. Rolls its chance. */
	final boolean allows(TraitEvent event) {
		this.moment = new Moment(this.trait, event);
		return wants(event.on()) && this.declaration.conditions().allow(this.moment);
	}

	/** Whether this effect happens on {@code on}. Several events can share a hook. */
	protected boolean wants(TraitEvent.On on) {
		return true;
	}

	/** The event being answered. */
	final TraitEvent event() {
		return this.moment.event();
	}

	/** The effects inside this one. */
	List<? extends TraitEffect> children() {
		return List.of();
	}

	/**
	 * An effect with an event of its own calls this when it does something. That starts its
	 * cooldown; an event it had no use for does not.
	 */
	protected final void acted() {
		this.acted = true;
	}

	final boolean hasActed() {
		return this.acted;
	}

	/** Called once the effect has happened. */
	final void startCooldown(TraitEvent event) {
		this.declaration.conditions().ran(new Moment(this.trait, event));
	}

	/** What {@code value} is at the trait's level, during the event being answered. */
	protected final float at(LevelValue value) {
		return this.moment == null ? value.at(this.trait.step()) : value.at(this.moment);
	}

	/** {@link #at} for a number that counts something. */
	protected final int whole(LevelValue value) {
		return Math.round(at(value));
	}

	/** Whether {@code value} follows the game and no event is there to ask it about, as in a tooltip. */
	protected final boolean unknown(LevelValue value) {
		return this.moment == null && value.isLive();
	}

	/** Answers questions about its numbers as of {@code event}, without having been set off by it. */
	final void during(TraitEvent event) {
		this.moment = new Moment(this.trait, event);
	}

	/** Runs {@code action} on this effect and every one inside it. */
	final void forEach(Consumer<TraitEffect> action) {
		action.accept(this);
		children().forEach(child -> child.forEach(action));
	}

	/** Declares an int this effect keeps on gear under {@code key}, starting at {@code initial}. */
	protected final Stored<Integer> stored(String key, int initial) {
		return stored(key, initial, CompoundTag::getIntOr, CompoundTag::putInt);
	}

	/** Declares a long this effect keeps on gear under {@code key}, starting at {@code initial}. */
	protected final Stored<Long> stored(String key, long initial) {
		return stored(key, initial, CompoundTag::getLongOr, CompoundTag::putLong);
	}

	/** Declares a float this effect keeps on gear under {@code key}, starting at {@code initial}. */
	protected final Stored<Float> stored(String key, float initial) {
		return stored(key, initial, CompoundTag::getFloatOr, CompoundTag::putFloat);
	}

	/** Declares a field of any other shape, with how to read and write it. */
	protected final <T> Stored<T> stored(String key, T initial, Stored.Reader<T> reader, Stored.Writer<T> writer) {
		Stored<T> field = new Stored<>(key, initial, reader, writer);
		this.stored.add(field);
		return field;
	}

	/**
	 * Makes a description's {@code {name}} show what the gear stores. For a setting that
	 * gear keeps as it was made with, whatever the definition says since.
	 */
	protected final <T extends Number> Stored<T> shownAs(String name, Stored<T> field) {
		if (this.shown.isEmpty()) {
			this.shown = new HashMap<>();
		}
		this.shown.put(name, field);
		return field;
	}

	/**
	 * A number that gear keeps as it was made with, under {@code key}. One that grows with the
	 * level or follows the game has nothing to keep, and is read from the definition.
	 */
	protected final LevelValue kept(String name, String key, LevelValue value) {
		if (!value.isFixed()) {
			return value;
		}
		Stored<Float> field = shownAs(name, stored(key, value.at(0)));
		return step -> field.get();
	}

	/** The same for a whole number. */
	protected final LevelValue keptWhole(String name, String key, LevelValue value) {
		if (!value.isFixed()) {
			return value;
		}
		Stored<Integer> field = shownAs(name, stored(key, Math.round(value.at(0))));
		return step -> field.get();
	}

	/** The value of a description's {@code {name}}: a Number, a String, or null when this effect has none. */
	@Nullable
	final Object described(String name) {
		Stored<? extends Number> field = this.shown.get(name);
		if (field != null) {
			return field.get();
		}
		LevelValue number = this.declaration.numbers().get(name);
		if (number != null) {
			return at(number);
		}
		return this.declaration.words().containsKey(name) ? this.declaration.words().get(name).get() : null;
	}

	/** An extra tooltip line for what the gear has stored, or null. The level is null when the tooltip has none. */
	@Nullable
	public Component writeDetailsToLore(@Nullable Level level) {
		return null;
	}

	/** Called once on a trait newly put on gear, to draw anything the effect rolls per grant. */
	protected void granted(RandomSource random) {
	}

	/** The weapon's attack damage, which most bonus-damage effects take a share of. */
	public static float attackDamage(ItemStack weapon) {
		return LootItem.getAttackDamage(weapon, LootUtils.getToolType(weapon));
	}

	/**
	 * The damage of a hit with the gear. For gear that is not a weapon, such as armor that
	 * strikes back, the damage of whatever the holder has in hand.
	 */
	protected static float weaponDamage(TraitEvent event) {
		if (event.gear().getItem() instanceof LootItem) {
			return attackDamage(event.gear());
		}
		ItemStack held = event.holder().getMainHandItem();
		if (held.getItem() instanceof LootItem) {
			return attackDamage(held);
		}
		return event.holder().getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
				? (float) event.holder().getAttributeValue(Attributes.ATTACK_DAMAGE) : 1;
	}

	/**
	 * Applies follow-up bonus damage after a hit.
	 *
	 * <p>The primary melee hit has already set the target's invulnerability frames and
	 * {@code lastHurt} to the full attack damage; vanilla only lets a second hit land
	 * during i-frames if it exceeds {@code lastHurt}, so any smaller bonus is silently
	 * swallowed unless the i-frames are reset first. The damage source mirrors the
	 * attacker (player vs. mob) so kill credit, knockback and death messages stay correct.
	 * Non-positive amounts are ignored (a negative {@code hurt} would heal the target), and
	 * the result is whether the target was hurt.
	 */
	protected final boolean dealBonusDamage(LivingEntity hurtee, LivingEntity hurter, float amount) {
		if (amount <= 0.0f || !(hurtee.level() instanceof ServerLevel level)) {
			return false;
		}
		hurtee.damageCooldownTime = 0;
		DamageSource source = hurter instanceof Player player ? hurter.damageSources().playerAttack(player)
				: hurter.damageSources().mobAttack(hurter);
		// False for somebody who cannot be hurt, or is already dead.
		boolean outer = dealingBonus;
		dealingBonus = true;
		boolean hurt;
		try {
			hurt = hurtee.hurtServer(level, source, amount);
		} finally {
			dealingBonus = outer;
		}
		if (hurt) {
			acted();
		}
		return hurt;
	}
}
