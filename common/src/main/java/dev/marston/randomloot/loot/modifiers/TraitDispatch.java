package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.advancements.ModCriteria;
import dev.marston.randomloot.loot.GearTags;
import dev.marston.randomloot.loot.LootGearItem;
import dev.marston.randomloot.loot.LootItem;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.stats.ModStat;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Trait dispatch: carries a game event to the traits on a piece of gear. What the events
 * have in common is decided here, once:
 * <ul>
 * <li>config-disabled traits, and gear still in its reveal roll, do nothing;
 * <li>an effect runs only when its {@link Conditions} hold;
 * <li>effects run on the server only, but for the placing ones, which the client predicts;
 * <li>a trait whose stored state changed is written back to the gear;
 * <li>the durability an event costs is spent here, with Unbreaking's roll.
 * </ul>
 */
public final class TraitDispatch {

	private TraitDispatch() {
	}

	/** A melee hit with the weapon has landed. Costs the weapon one durability. */
	public static void hit(ItemStack weapon, LivingEntity target, LivingEntity attacker) {
		TraitEvent event = TraitEvent.hit(weapon, target, attacker, damageTaken(target));
		if (event.level().isClientSide() || LootUtils.isRolling(weapon)) {
			return;
		}
		answer(event);
		if (critical.refersTo(target)) {
			critical.clear();
			tell(attacker, gear -> TraitEvent.deed(On.CRITICAL_HIT, gear, attacker, target, null, event.amount(), event.wasUnhurt()));
		}
		spendDurability(weapon, 1, attacker, EquipmentSlot.MAINHAND);
	}

	/**
	 * The tool has broken a block. Costs the tool one durability.
	 *
	 * @param broken the state that was broken: the world may hold air there by now
	 */
	public static void blockBroken(ItemStack tool, BlockState broken, BlockPos pos, LivingEntity breaker) {
		if (!breaker.level().isClientSide()) {
			answer(TraitEvent.blockBreak(tool, broken, pos, breaker));
			spendDurability(tool, 1, breaker, EquipmentSlot.MAINHAND);
		}
	}

	/**
	 * The tool was right-clicked on a block. Returns the first trait result that consumes
	 * the click, or PASS. This one runs on the client too: a placing trait predicts its
	 * block there, like any block item.
	 */
	public static InteractionResult useOn(UseOnContext ctx) {
		if (ctx.getPlayer() == null) {
			return InteractionResult.PASS;
		}
		TraitEvent event = TraitEvent.useOnBlock(ctx);
		for (TraitEffect effect : answering(ctx.getItemInHand(), On.USE_ON_BLOCK)) {
			if (effect.allows(event)) {
				InteractionResult result = ctx.getLevel().isClientSide() ? effect.predict.apply(ctx)
						: saving(event, effect, () -> effect.run(event)) ? InteractionResult.SUCCESS : InteractionResult.PASS;
				if (result.consumesAction()) {
					return result;
				}
			}
		}
		return InteractionResult.PASS;
	}

	/** The tool was right-clicked at nothing in particular. True when a trait acted on it. */
	public static boolean use(ItemStack tool, Player player) {
		if (player.level().isClientSide()) {
			return false;
		}
		TraitEvent event = TraitEvent.use(tool, player);
		return answering(tool, On.USE).stream()
				.anyMatch(effect -> effect.allows(event) && saving(event, effect, () -> effect.run(event)));
	}

	/** Whether a right-click anywhere would reach a trait on this tool. */
	public static boolean usesAnywhere(ItemStack tool) {
		return !answering(tool, On.USE).isEmpty();
	}

	/** One server tick of the gear being held, or worn in its own slot. */
	public static void tick(ItemStack gear, Entity holder) {
		if (holder instanceof LivingEntity living) {
			answer(TraitEvent.hold(gear, living));
		}
	}

	/** The killer's weapon is credited with a kill. */
	public static void kill(ItemStack weapon, LivingEntity victim, LivingEntity killer) {
		if (!victim.level().isClientSide() && !LootUtils.isRolling(weapon)) {
			ModStat.KILLS.award(killer);
			answer(TraitEvent.kill(weapon, victim, killer));
		}
	}

	/** Who had full health when they last took damage. Weak, so it forgets whoever is gone. */
	private static final Set<LivingEntity> UNHURT = Collections.newSetFromMap(new WeakHashMap<>());

	/** A living entity is about to take damage, from whatever. Traits ask after the hit has landed. */
	public static void beforeDamage(LivingEntity victim) {
		if (victim.getHealth() >= victim.getMaxHealth()) {
			UNHURT.add(victim);
		} else {
			UNHURT.remove(victim);
		}
	}

	static boolean wasUnhurt(@Nullable LivingEntity victim) {
		return UNHURT.contains(victim);
	}

	/** The wearer of this armor piece is about to take {@code damage}. Returns what they should take after its traits. */
	public static float wearerHurt(ItemStack armor, LivingEntity wearer, DamageSource source, float damage) {
		if (wearer.level().isClientSide()) {
			return damage;
		}
		for (TraitEffect effect : effects(armor, each -> each.trigger.on().contains(On.HURT))) {
			TraitEvent event = TraitEvent.hurt(armor, wearer, source, damage);
			if (effect.act != null) {
				answer(event, effect);
			} else {
				damage = change(event, effect, effect.damage, damage);
			}
		}
		return damage;
	}

	/** What {@code from} becomes, if the effect changes it and may. */
	private static <T> T change(TraitEvent event, TraitEffect effect, TraitEffect.@Nullable Change<T> change, T from) {
		if (change == null || !effect.allows(event)) {
			return from;
		}
		T to = saving(event, effect, () -> change.of(event, from));
		if (!to.equals(from)) {
			effect.startCooldown(event);
			ModCriteria.traitUsed(event.holder(), effect.trait);
		}
		return to;
	}

	/**
	 * Somebody is about to take {@code damage}. Returns what they should take after the traits
	 * of the weapon, if it is a melee hit with one. Bonus damage of a trait is not: it would
	 * be changed a second time, and count as another hit for a chance or a cooldown.
	 */
	static float hitDamage(LivingEntity victim, DamageSource source, float damage) {
		if (TraitEffect.isDealingBonus() || !(source.getEntity() instanceof LivingEntity attacker) || attacker == victim
				|| !(source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
						|| source.is(DamageTypes.MOB_ATTACK_NO_AGGRO))) {
			return damage;
		}
		ItemStack weapon = attacker.getMainHandItem();
		if (weapon.getItem() instanceof LootItem) {
			TraitEvent event = TraitEvent.hit(weapon, victim, attacker, damage);
			for (TraitEffect effect : effects(weapon, each -> each.trigger.on().contains(On.HIT))) {
				damage = change(event, effect, effect.damage, damage);
			}
		}
		return damage;
	}

	/** A block broken with {@code tool} is about to drop {@code drops}. Returns what it should drop. */
	public static List<ItemStack> blockDrops(BlockState broken, BlockPos pos, LivingEntity breaker, ItemInstance tool,
			List<ItemStack> drops) {
		// The game may hand over a copy of the tool, and one that breaks with its last block is gone.
		ItemStack held = breaker.getMainHandItem();
		ItemStack gear = held.getItem() instanceof LootItem ? held : tool instanceof ItemStack stack ? stack : ItemStack.EMPTY;
		return gear.getItem() instanceof LootItem ? drops(TraitEvent.blockBreak(gear, broken, pos, breaker), drops) : drops;
	}

	/** An entity that {@code source} killed is about to drop {@code drops} from its loot table. Returns what it should drop. */
	public static List<ItemStack> killDrops(LivingEntity victim, DamageSource source, List<ItemStack> drops) {
		return source.getEntity() instanceof LivingEntity killer && killer != victim
				&& killer.getMainHandItem().getItem() instanceof LootItem
						? drops(TraitEvent.kill(killer.getMainHandItem(), victim, killer), drops) : drops;
	}

	private static List<ItemStack> drops(TraitEvent event, List<ItemStack> drops) {
		// Each effect works on what the last one made, so a few of them could make millions.
		// One that goes too far is ignored as a whole: cutting its result short could lose
		// something that was there before.
		int most = DropEffects.MAX_STACKS * (drops.size() + 1);
		for (TraitEffect effect : effects(event.gear(), each -> each.trigger.on().contains(event.on()))) {
			List<ItemStack> from = drops;
			drops = change(event, effect, effect.drops == null ? null : (e, stacks) -> {
				List<ItemStack> changed = effect.drops.of(e, stacks);
				// Another mod may add to what comes back.
				return changed.size() <= most ? new ArrayList<>(changed) : stacks;
			}, from);
		}
		return drops;
	}

	/** The last entity to take damage, and how much. Bonus damage from a hit overwrites it, so {@link #hit} reads it first. */
	private static WeakReference<LivingEntity> lastDamaged = new WeakReference<>(null);
	private static float lastDamage;

	/** A living entity has taken {@code damage}, or blocked or dodged all of it. */
	public static void afterDamage(LivingEntity victim, float damage) {
		lastDamaged = new WeakReference<>(victim);
		lastDamage = damage;
	}

	private static float damageTaken(LivingEntity target) {
		return lastDamaged.refersTo(target) ? lastDamage : 0;
	}

	/** Something happened to the holder: every piece of gear they have in use hears of it. */
	public static void holderEvent(LivingEntity holder, On on, @Nullable DamageSource source, float amount) {
		if (holder.level().isClientSide()) {
			return;
		}
		tell(holder, gear -> TraitEvent.holder(on, gear, holder, source, amount));
	}

	/** The holder did something to an item, somebody else, or both. */
	public static void deed(LivingEntity holder, On on, @Nullable LivingEntity other, @Nullable ItemStack item, float amount) {
		if (!holder.level().isClientSide()) {
			boolean unhurt = wasUnhurt(other);
			tell(holder, gear -> TraitEvent.deed(on, gear, holder, other, item, amount, unhurt));
		}
	}

	/** Somebody ran the command for a custom event. True if the holder has gear in use to hear of it. */
	public static boolean custom(LivingEntity holder, Identifier name, float amount) {
		return tell(holder, gear -> TraitEvent.custom(gear, holder, name, amount));
	}

	/** Every piece of gear the holder has in use hears of its own event. True if there is any. */
	static boolean tell(LivingEntity holder, Function<ItemStack, TraitEvent> event) {
		List<ItemStack> using = LootGearItem.inUse(holder);
		for (ItemStack gear : using) {
			answer(event.apply(gear));
		}
		return !using.isEmpty();
	}

	/** Who took a critical hit whose weapon has yet to hear of the hit itself. */
	private static WeakReference<LivingEntity> critical = new WeakReference<>(null);

	/** The holder landed a critical hit. The weapon's own hit effects come first, if it has any. */
	public static void criticalHit(LivingEntity holder, LivingEntity target) {
		if (holder.getMainHandItem().getItem() instanceof LootItem && !LootUtils.isRolling(holder.getMainHandItem())) {
			critical = new WeakReference<>(target);
		} else {
			deed(holder, On.CRITICAL_HIT, target, null, damageTaken(target));
		}
	}

	/** The holder is about to die. True if the traits of their gear kept them alive. */
	public static boolean death(LivingEntity holder, DamageSource source) {
		holderEvent(holder, On.DEATH, source, 0);
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			// Nobody gets out of /kill or the void, whatever the traits healed.
			holder.setHealth(0);
			return false;
		}
		return holder.getHealth() > 0;
	}

	/** The gear gained a level, and is at {@code level} now. */
	public static void levelUp(ItemStack gear, LivingEntity holder, int level) {
		if (!holder.level().isClientSide()) {
			answer(TraitEvent.holder(On.LEVEL_UP, gear, holder, null, level));
		}
	}

	/** The gear whose last effects are happening. It cannot break a second time meanwhile. */
	@Nullable
	private static ItemStack breaking;

	/** The gear is about to have {@code damage} and break. Returns the damage it should have after its traits. */
	public static int itemBreak(ItemStack gear, LivingEntity holder, int damage) {
		if (breaking != null) {
			return damage;
		}
		int before = gear.getDamageValue();
		breaking = gear;
		try {
			answer(TraitEvent.holder(On.ITEM_BREAK, gear, holder, null, 0));
		} finally {
			breaking = null;
		}
		return gear.getDamageValue() + damage - before;
	}

	/** The combined multiplier the gear's stat traits apply to dig speed and defense. Either side. */
	public static float statMultiplier(ItemStack gear) {
		float multiplier = 1.0f;
		for (TraitEffect effect : effects(gear, each -> each.speed != null && !each.heldSpeed)) {
			effect.during(TraitEvent.gear(gear));
			multiplier *= 1.0f + effect.at(effect.speed);
		}
		return multiplier;
	}

	/** What the holder's mining speed with this tool is multiplied by for what depends on them. Either side. */
	public static float heldSpeedMultiplier(ItemStack tool, LivingEntity holder) {
		float multiplier = 1.0f;
		// This runs on every destroy-speed query while mining, so ask for the keys first
		// instead of deserializing the whole trait list.
		if (ModifierRegistry.hasHeldSpeed(tool)) {
			for (TraitEffect effect : effects(tool, each -> each.heldSpeed)) {
				if (effect.allows(TraitEvent.hold(tool, holder))) {
					multiplier *= 1.0f + effect.at(effect.speed);
				}
			}
		}
		return multiplier;
	}

	/** More than any gear has, and far from what an int holds. */
	private static final float MAX_WEAR = 1_000_000;

	/**
	 * Spends durability on gear, after its effects have changed how much (Unbreaking). Every
	 * cost goes through here, so that a maxed "Unbreakable" tool really is. Never call
	 * {@code hurtAndBreak} on loot gear directly.
	 */
	public static void spendDurability(ItemStack tool, int points, @Nullable LivingEntity holder,
			EquipmentSlot slot) {
		if (holder != null && points > 0 && tool != breaking && !tool.isEmpty() && !LootUtils.isRolling(tool)) {
			points = remaining(tool, points, holder, wearing(tool));
			if (points > 0) {
				tool.hurtAndBreak(points, holder, slot);
			}
		}
	}

	/**
	 * Worn armor is damaged inside vanilla, which asks here how much of
	 * {@code durabilityDamage} the piece should really take. Its effects change that,
	 * as they do for a tool. Both loaders charge the whole points of what comes back, so
	 * those are what is changed. For a piece still in its reveal roll nothing changes: it is
	 * charged what vanilla asked for.
	 */
	public static float armorDurability(ItemStack armor, LivingEntity wearer, float durabilityDamage) {
		List<TraitEffect> wearing = wearing(armor);
		return wearing.isEmpty() ? durabilityDamage : remaining(armor, (int) durabilityDamage, wearer, wearing);
	}

	private static List<TraitEffect> wearing(ItemStack gear) {
		return effects(gear, each -> each.wear != null);
	}

	/** What the effects make of {@code points}. A part of a point is the chance of a whole one. */
	private static int remaining(ItemStack gear, int points, LivingEntity holder, List<TraitEffect> wearing) {
		if (points <= 0) {
			return points;
		}
		TraitEvent event = TraitEvent.hold(gear, holder);
		float left = points;
		for (TraitEffect effect : wearing) {
			if (effect.allows(event)) {
				float changed = effect.wear.of(event, left);
				if (changed != left) {
					ModCriteria.traitUsed(holder, effect.trait);
				}
				left = changed;
			}
		}
		int owed = (int) Math.floor(Math.min(left, MAX_WEAR) + holder.getRandom().nextDouble());
		ModStat.DURABILITY_SAVED.award(holder, Math.max(0, points - owed));
		return owed;
	}

	/** The gear's effects that match, in the order it carries them. None while it is in its reveal roll. */
	private static List<TraitEffect> effects(ItemStack gear, Predicate<TraitEffect> which) {
		// The key check skips deserializing anything for gear with no traits, which is
		// most of what the tick sees.
		return !GearTags.has(gear, Modifier.MODTAG) || LootUtils.isRolling(gear) ? List.of()
				: LootUtils.getModifiers(gear).stream().flatMap(trait -> trait.effects().stream()).filter(which).toList();
	}

	private static List<TraitEffect> answering(ItemStack gear, On on) {
		return effects(gear, effect -> effect.answers(on));
	}

	/** Every effect of the event's gear that answers it gets its turn. Server only. */
	static void answer(TraitEvent event) {
		if (!event.level().isClientSide()) {
			answering(event.gear(), event.on()).forEach(effect -> answer(event, effect));
		}
	}

	private static void answer(TraitEvent event, TraitEffect effect) {
		if (effect.allows(event)) {
			saving(event, effect, () -> effect.run(event));
		}
	}

	/**
	 * Runs the effect and writes its trait back to the gear if that changed what it stores.
	 * An untouched trait must not write: a write to a held stack resets the block its holder
	 * is mining, and would rewrite legacy keys the trait still reads.
	 */
	static <R> R saving(TraitEvent event, TraitEffect effect, Supplier<R> action) {
		if (effect.stored.isEmpty()) {
			return action.get();
		}
		CompoundTag before = effect.trait.toNBT();
		R result = action.get();
		LootUtils.updateModifier(event.gear(), effect.trait.tagName(), before, effect.trait.toNBT());
		return result;
	}
}
