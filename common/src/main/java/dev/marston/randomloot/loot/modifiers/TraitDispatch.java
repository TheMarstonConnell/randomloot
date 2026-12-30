package dev.marston.randomloot.loot.modifiers;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.resources.Identifier;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import dev.marston.randomloot.loot.GearTags;
import dev.marston.randomloot.loot.LootGearItem;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.effects.Unbreaking;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import dev.marston.randomloot.loot.LootItem;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Trait dispatch: carries a game event to the traits on a piece of gear.
 *
 * <p>A caller names the event and hands over its arguments. What the events have in
 * common is decided here, once, so an effect class states only its own rule:
 * <ul>
 * <li>the gear's traits are loaded once for an event's hooks and the durability the event
 * itself costs, without the config-disabled ones;
 * <li>gear still in its reveal roll is inert, worn or held;
 * <li>an effect whose definition sets {@link Conditions} runs only when they hold;
 * <li>a hit effect that reads pre-hit state ({@link PreHitModifier}) runs before the rest;
 * <li>hooks that change the world run on the server only;
 * <li>a trait whose stored state changed in its hook is written back to the gear, and a
 * trait that changed nothing writes nothing;
 * <li>the durability an event costs is spent here, with Unbreaking's roll.
 * </ul>
 */
public final class TraitDispatch {

	private TraitDispatch() {
	}

	/** A melee hit with the weapon has landed. Costs the weapon one durability. */
	public static void hit(ItemStack weapon, LivingEntity target, LivingEntity attacker) {
		Level level = target.level();
		if (level.isClientSide() || LootUtils.isRolling(weapon)) {
			return;
		}

		List<Modifier> traits = traitsOf(weapon);
		TraitEvent event = TraitEvent.hit(weapon, target, attacker, damageTaken(target));
		List<Hook<EntityHurtModifier>> hooks = hooks(traits, EntityHurtModifier.class);
		// Bonus damage is a hit too and overwrites the note a pre-hit effect took, so they all
		// read theirs first. The sort is stable: the rest keep their order.
		hooks.sort(Comparator.comparing(hook -> !(hook.effect() instanceof PreHitModifier)));
		for (Hook<EntityHurtModifier> hook : hooks) {
			hook.base().forEach(effect -> {
				if (effect instanceof PreHitModifier reader) {
					reader.recall(target);
				}
			});
		}
		for (Hook<EntityHurtModifier> hook : hooks) {
			hook.run(event, onHit -> onHit.hurtEnemy(weapon, target, attacker));
		}
		if (critical.refersTo(target)) {
			critical.clear();
			tell(attacker, gear -> TraitEvent.deed(On.CRITICAL_HIT, gear, attacker, target, null, event.amount()));
		}

		spend(weapon, traits, 1, attacker, EquipmentSlot.MAINHAND);
	}

	/**
	 * The tool has broken a block. Costs the tool one durability.
	 *
	 * @param broken the state that was broken; see {@link BlockBreakModifier#startBreak}
	 */
	public static void blockBroken(ItemStack tool, BlockState broken, BlockPos pos, LivingEntity breaker) {
		Level level = breaker.level();
		if (level.isClientSide() || LootUtils.isRolling(tool)) {
			return;
		}

		List<Modifier> traits = traitsOf(tool);
		TraitEvent event = TraitEvent.blockBreak(tool, broken, pos, breaker);
		for (Hook<BlockBreakModifier> hook : hooks(traits, BlockBreakModifier.class)) {
			hook.run(event, onBreak -> onBreak.startBreak(tool, broken, pos, breaker));
		}

		spend(tool, traits, 1, breaker, EquipmentSlot.MAINHAND);
	}

	/**
	 * The tool was right-clicked on a block. Returns the first trait result that consumes
	 * the click, or PASS. This one runs on the client too: a placing trait predicts its
	 * block there, like any block item.
	 */
	public static InteractionResult useOn(UseOnContext ctx) {
		ItemStack tool = ctx.getItemInHand();
		if (LootUtils.isRolling(tool) || ctx.getPlayer() == null) {
			return InteractionResult.PASS;
		}

		TraitEvent event = TraitEvent.useOnBlock(ctx);
		for (Hook<UseModifier> hook : hooks(traitsOf(tool), UseModifier.class)) {
			if (!hook.allowed(event)) {
				continue;
			}
			if (ctx.getLevel().isClientSide() && hook.base() instanceof TraitAction action) {
				// Most only swing and leave the rest to the server: the client cannot tell whether
				// there is something to do.
				InteractionResult predicted = action.predict(ctx);
				if (predicted.consumesAction()) {
					return predicted;
				}
				continue;
			}
			InteractionResult result = hook.call(event, onUse -> onUse.use(ctx));
			if (result.consumesAction()) {
				hook.happened(event);
				return result;
			}
		}
		return InteractionResult.PASS;
	}

	/** The tool was right-clicked at nothing in particular. True when a trait acted on it. */
	public static boolean use(ItemStack tool, Level level, Player player, InteractionHand hand) {
		if (level.isClientSide() || LootUtils.isRolling(tool)) {
			return false;
		}

		TraitEvent event = TraitEvent.use(tool, player);
		for (Hook<UseModifier> hook : hooks(traitsOf(tool), UseModifier.class)) {
			if (hook.effect().useAnywhere() && hook.allowed(event)
					&& hook.call(event, onUse -> onUse.use(level, player, hand))) {
				hook.happened(event);
				return true;
			}
		}
		return false;
	}

	/** Whether a right-click anywhere would reach a trait on this tool. */
	public static boolean usesAnywhere(ItemStack tool) {
		if (LootUtils.isRolling(tool)) {
			return false;
		}

		for (Hook<UseModifier> hook : hooks(traitsOf(tool), UseModifier.class)) {
			if (hook.effect().useAnywhere()) {
				return true;
			}
		}
		return false;
	}

	/** One server tick of the gear being held, or worn in its own slot. */
	public static void tick(ItemStack gear, ServerLevel level, Entity holder) {
		if (LootUtils.isRolling(gear) || !(holder instanceof LivingEntity living)) {
			return;
		}

		TraitEvent event = TraitEvent.hold(gear, living);
		for (Hook<HoldModifier> hook : hooks(traitsOf(gear), HoldModifier.class)) {
			hook.run(event, onHold -> onHold.hold(gear, level, living));
		}
	}

	/** The killer's weapon is credited with a kill. */
	public static void kill(ItemStack weapon, LivingEntity victim, LivingEntity killer) {
		Level level = victim.level();
		if (level.isClientSide() || LootUtils.isRolling(weapon)) {
			return;
		}

		TraitEvent event = TraitEvent.kill(weapon, victim, killer);
		for (Hook<EntityKillModifier> hook : hooks(traitsOf(weapon), EntityKillModifier.class)) {
			hook.run(event, onKill -> onKill.onKill(weapon, victim, killer));
		}
	}

	/**
	 * A living entity is about to take damage. Lets every {@link PreHitModifier} take
	 * its note, whoever dealt the damage and whatever they hold: each hit has to set or
	 * clear the note, so it always describes the latest one.
	 */
	public static void beforeDamage(LivingEntity victim) {
		for (PreHitModifier effect : ModifierRegistry.preHitEffects()) {
			effect.beforeDamage(victim);
		}
	}

	/**
	 * The wearer of this armor piece is about to take {@code damage}. Returns what they
	 * should take after the piece's traits.
	 */
	public static float wearerHurt(ItemStack armor, LivingEntity wearer, DamageSource source, float damage) {
		Level level = wearer.level();
		if (level.isClientSide() || LootUtils.isRolling(armor)) {
			return damage;
		}

		for (Hook<WearerHurtModifier> hook : hooks(traitsOf(armor), WearerHurtModifier.class)) {
			TraitEvent event = TraitEvent.hurt(armor, wearer, source, damage);
			if (!hook.allowed(event)) {
				continue;
			}
			float incoming = damage;
			damage = hook.call(event, onHurt -> onHurt.onWearerHurt(armor, wearer, source, incoming));
			hook.ran(event);
		}
		return damage;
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
		if (!(weapon.getItem() instanceof LootItem) || LootUtils.isRolling(weapon)) {
			return damage;
		}
		TraitEvent event = TraitEvent.hit(weapon, victim, attacker, damage);
		for (Hook<HitDamageModifier> hook : hooks(traitsOf(weapon), HitDamageModifier.class)) {
			if (hook.allowed(event)) {
				float incoming = damage;
				damage = hook.call(event, effect -> effect.changeHit(event, incoming));
				hook.ran(event);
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
		if (LootUtils.isRolling(event.gear())) {
			return drops;
		}
		// Each effect works on what the last one made, so a few of them could make millions.
		// One that goes too far is ignored as a whole: cutting its result short could lose
		// something that was there before.
		int most = DropsModifier.MAX_STACKS * (drops.size() + 1);
		for (Hook<DropsModifier> hook : hooks(traitsOf(event.gear()), DropsModifier.class)) {
			if (hook.allowed(event)) {
				List<ItemStack> incoming = drops;
				List<ItemStack> changed = hook.call(event, effect -> effect.changeDrops(event, incoming));
				if (changed.size() <= most) {
					drops = changed;
					hook.ran(event);
				}
			}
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
			tell(holder, gear -> TraitEvent.deed(on, gear, holder, other, item, amount));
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
			holderEvent(gear, event.apply(gear));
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
			holderEvent(gear, TraitEvent.holder(On.LEVEL_UP, gear, holder, null, level));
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
			holderEvent(gear, TraitEvent.holder(On.ITEM_BREAK, gear, holder, null, 0));
		} finally {
			breaking = null;
		}
		return gear.getDamageValue() + damage - before;
	}

	/** The same for one piece of gear. */
	static void holderEvent(ItemStack gear, TraitEvent event) {
		if (LootUtils.isRolling(gear)) {
			return;
		}
		for (Hook<HolderModifier> hook : hooks(traitsOf(gear), HolderModifier.class)) {
			hook.run(event, effect -> effect.onHolderEvent(event));
		}
	}

	/** The combined multiplier the gear's stat traits apply to dig speed and defense. Either side. */
	public static float statMultiplier(ItemStack gear) {
		if (LootUtils.isRolling(gear)) {
			return 1.0f;
		}

		float multiplier = 1.0f;
		for (Hook<StatsModifier> hook : hooks(traitsOf(gear), StatsModifier.class)) {
			// One that follows the game needs somebody to ask about: see heldSpeedMultiplier.
			multiplier *= hook.effect().getStats(gear);
		}
		return multiplier;
	}

	/** What the holder's mining speed with this tool is multiplied by for what depends on them. Either side. */
	public static float heldSpeedMultiplier(ItemStack tool, LivingEntity holder) {
		// This runs on every destroy-speed query while mining, so ask for the keys first
		// instead of deserializing the whole trait list.
		if (!ModifierRegistry.hasHeldSpeed(tool) || LootUtils.isRolling(tool)) {
			return 1.0f;
		}
		TraitEvent event = TraitEvent.hold(tool, holder);
		float multiplier = 1.0f;
		for (Hook<HeldSpeedModifier> hook : hooks(traitsOf(tool), HeldSpeedModifier.class)) {
			hook.base().during(event);
			multiplier *= hook.effect().heldSpeed(tool, holder);
		}
		return multiplier;
	}

	/**
	 * Spends durability on a tool, giving its Unbreaking trait a roll per point first.
	 * Every durability cost a tool pays outside {@link #hit} and {@link #blockBroken}
	 * goes through here - stripping and pathing, the right-click traits, the extra
	 * blocks area traits break - so a maxed "Unbreakable" tool really is. Never call
	 * {@code hurtAndBreak} on loot gear directly.
	 *
	 * <p>Each call loads the gear's traits to find Unbreaking, as the old
	 * {@code damageGear} did, also when a trait calls it from inside its own hook. Only
	 * the one point {@link #hit} and {@link #blockBroken} charge is spent with the traits
	 * the dispatch already holds.
	 */
	public static void spendDurability(ItemStack tool, int points, @Nullable LivingEntity holder,
			EquipmentSlot slot) {
		if (holder != null && points > 0 && tool != breaking && !tool.isEmpty() && !LootUtils.isRolling(tool)) {
			spend(tool, traitsOf(tool), points, holder, slot);
		}
	}

	/**
	 * Worn armor is damaged inside vanilla, which asks here how much of
	 * {@code durabilityDamage} the piece should really take. Unbreaking gets a roll per
	 * point, as it does for a tool. Both loaders charge the whole points of what comes
	 * back, so those are the points that are rolled. A piece still in its reveal roll
	 * gets no roll: it is charged what vanilla asked for.
	 */
	public static float armorDurability(ItemStack armor, LivingEntity wearer, float durabilityDamage) {
		if (LootUtils.isRolling(armor)) {
			return durabilityDamage;
		}

		List<Hook<Unbreaking>> unbreaking = hooks(traitsOf(armor), Unbreaking.class);
		return unbreaking.isEmpty() ? durabilityDamage : remaining(unbreaking, (int) durabilityDamage, armor, wearer);
	}

	/** The gear's traits. {@link LootUtils#getModifiers} leaves out the config-disabled ones. */
	private static List<Modifier> traitsOf(ItemStack gear) {
		// The key check skips deserializing anything for gear with no traits, which is
		// most of what the tick sees.
		return GearTags.has(gear, Modifier.MODTAG) ? LootUtils.getModifiers(gear) : List.of();
	}

	/** The effects among {@code traits} that answer an event, in the order the gear carries them. */
	private static <H> List<Hook<H>> hooks(List<Modifier> traits, Class<H> kind) {
		List<Hook<H>> hooks = new ArrayList<>();
		for (Modifier trait : traits) {
			for (TraitEffect effect : trait.effects()) {
				if (effect.answers(kind)) {
					hooks.add(new Hook<>(trait, effect, kind.cast(effect)));
				}
			}
		}
		return hooks;
	}

	/**
	 * One effect about to be asked, and the trait it belongs to.
	 *
	 * @param base   the effect
	 * @param effect the same one, as the hook it is asked through
	 */
	private record Hook<H>(Modifier trait, TraitEffect base, H effect) {

		/** Whether the definition's conditions let the effect happen this time. */
		boolean allowed(TraitEvent event) {
			return this.base.allows(event);
		}

		/** Starts the effect's cooldown. An action does so itself, since only it knows whether it did anything. */
		void happened(TraitEvent event) {
			if (!(this.base instanceof TraitAction)) {
				this.base.startCooldown(event);
			}
		}

		/** Starts the cooldown if the hook that just ran did something. */
		void ran(TraitEvent event) {
			if (this.base.hasActed()) {
				happened(event);
			}
		}

		void run(TraitEvent event, Consumer<H> action) {
			if (!allowed(event)) {
				return;
			}
			call(event, effect -> {
				action.accept(effect);
				return null;
			});
			ran(event);
		}

		/**
		 * Runs the effect's hook and, on the server, writes the trait back to the gear if the
		 * hook changed what it stores. Comparing what the trait would store before and after
		 * keeps an untouched trait from writing: a write to a held stack resets the block
		 * its holder is mining, and would rewrite legacy keys the trait still reads.
		 */
		<R> R call(TraitEvent event, Function<H, R> action) {
			if (this.base.stored.isEmpty() || event.level().isClientSide()) {
				return action.apply(this.effect);
			}

			CompoundTag before = this.trait.toNBT();
			R result = action.apply(this.effect);
			LootUtils.updateModifier(event.gear(), this.trait.tagName(), before, this.trait.toNBT());
			return result;
		}
	}

	private static void spend(ItemStack gear, List<Modifier> traits, int points, LivingEntity holder,
			EquipmentSlot slot) {
		// A hook may have used the gear up before its own event's point is spent.
		if (gear.isEmpty() || gear == breaking) {
			return;
		}

		points = remaining(hooks(traits, Unbreaking.class), points, gear, holder);
		if (points > 0) {
			gear.hurtAndBreak(points, holder, slot);
		}
	}

	/** What is left of {@code points} once each Unbreaking effect has had its rolls. */
	private static int remaining(List<Hook<Unbreaking>> unbreaking, int points, ItemStack gear, LivingEntity holder) {
		TraitEvent event = TraitEvent.hold(gear, holder);
		for (Hook<Unbreaking> hook : unbreaking) {
			if (hook.allowed(event)) {
				points = hook.effect().remaining(points, holder.level());
			}
		}
		return points;
	}
}
