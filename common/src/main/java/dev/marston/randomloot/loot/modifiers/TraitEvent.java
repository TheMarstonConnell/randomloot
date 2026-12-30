package dev.marston.randomloot.loot.modifiers;

import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Something that happened to a piece of gear, as {@link TraitDispatch} hands it to the
 * gear's trait effects.
 *
 * @param holder whoever holds or wears the gear
 * @param other  the entity on the other end, or null when there is none
 * @param pos    where it happened: at the block, else where the target or holder is
 * @param block  the block that was broken or clicked, or null
 * @param source the damage the wearer is about to take or has blocked, or null
 * @param blockPos where that block is, or null
 * @param amount how much of it there was: the damage of a hit, how far somebody fell, how many
 *               items they picked up; 0 for an event without an amount
 * @param item   what was eaten, picked up, caught or bought, or null
 * @param name   what a custom event is called, or null
 * @param before for low health, the share of it the holder had before
 * @param click  the click on a block, or null
 */
public record TraitEvent(On on, ItemStack gear, Level level, LivingEntity holder, @Nullable LivingEntity other,
		Vec3 pos, @Nullable BlockState block, @Nullable DamageSource source, @Nullable BlockPos blockPos, float amount,
		@Nullable ItemStack item, @Nullable Identifier name, float before, @Nullable UseOnContext click) {

	private TraitEvent(On on, ItemStack gear, Level level, LivingEntity holder, @Nullable LivingEntity other, Vec3 pos,
			@Nullable BlockState block, @Nullable DamageSource source, @Nullable BlockPos blockPos, float amount) {
		this(on, gear, level, holder, other, pos, block, source, blockPos, amount, null, null, 0, null);
	}

	/** The kinds of event, by the names a definition uses. */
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
		HURT(WearerHurtModifier.class),
		/** A right-click, whatever it was aimed at. */
		USE(UseModifier.class),
		/** A right-click on a block. */
		USE_ON_BLOCK(UseModifier.class),
		/** The holder jumped. */
		JUMP(HolderModifier.class),
		/** The holder came down after being in the air. */
		LAND(HolderModifier.class),
		/** The holder started to sneak. */
		SNEAK(HolderModifier.class),
		/** The holder stopped sneaking. */
		UNSNEAK(HolderModifier.class),
		/** The holder finished eating or drinking. */
		EAT(HolderModifier.class),
		/** The holder took the gear in hand, or put it on. */
		EQUIP(HolderModifier.class),
		/** The holder's shield stopped damage. */
		SHIELD_BLOCK(HolderModifier.class),
		/** The holder landed a critical hit. */
		CRITICAL_HIT(HolderModifier.class),
		/** The holder's health dropped below the share of it the effect asks for. */
		LOW_HEALTH(HolderModifier.class),
		/** The holder is about to die, and lives on if the effects leave them with any health. */
		DEATH(HolderModifier.class),
		/** The gear is about to break, and does not if the effects repair it. */
		ITEM_BREAK(HolderModifier.class),
		/** The gear gained a level. */
		LEVEL_UP(HolderModifier.class),
		/** The holder picked up an item. */
		PICKUP(HolderModifier.class),
		/** The holder picked up an experience orb. */
		PICKUP_EXPERIENCE(HolderModifier.class),
		/** The holder came into another biome. */
		ENTER_BIOME(HolderModifier.class),
		/** The holder came into another dimension. */
		ENTER_DIMENSION(HolderModifier.class),
		/** The holder got up after a full sleep. */
		SLEEP(HolderModifier.class),
		/** The holder reeled in a catch. */
		FISH(HolderModifier.class),
		/** The holder bred two animals. */
		BREED(HolderModifier.class),
		/** The holder traded with a villager. */
		TRADE(HolderModifier.class),
		/** Somebody ran {@code /randomloot trigger}. */
		CUSTOM(HolderModifier.class);

		/** The interface an effect answers this event through. */
		public final Class<?> hook;

		On(Class<?> hook) {
			this.hook = hook;
		}
	}

	public ServerLevel serverLevel() {
		return (ServerLevel) this.level;
	}

	/** Where something that happens to {@code subject} should appear: at the event's block if it has one. */
	public Vec3 at(LivingEntity subject) {
		return this.block != null ? this.pos : subject.position();
	}

	/**
	 * The block something that happens to {@code subject} is about: the event's own for the
	 * holder, if it has one, and else the one they stand on.
	 */
	public BlockPos blockAt(LivingEntity subject) {
		return this.blockPos != null && subject == this.holder ? this.blockPos : subject.getOnPos();
	}

	/** What {@link #blockAt} is, or was before it broke. */
	public BlockState stateAt(LivingEntity subject) {
		return this.block != null && subject == this.holder ? this.block : this.level.getBlockState(blockAt(subject));
	}

	/** The holder's health dropped, from one share of it to another. */
	static TraitEvent lowHealth(ItemStack gear, LivingEntity holder, float before, float now) {
		return new TraitEvent(On.LOW_HEALTH, gear, holder.level(), holder, null, holder.position(), null, null, null, now,
				null, null, before, null);
	}

	/** Something the holder did to an item, somebody else, or both. */
	static TraitEvent deed(On on, ItemStack gear, LivingEntity holder, @Nullable LivingEntity other, @Nullable ItemStack item, float amount) {
		return new TraitEvent(on, gear, holder.level(), holder, other, holder.position(), null, null, null, amount, item,
				null, 0, null);
	}

	static TraitEvent custom(ItemStack gear, LivingEntity holder, Identifier name, float amount) {
		return new TraitEvent(On.CUSTOM, gear, holder.level(), holder, null, holder.position(), null, null, null, amount,
				null, name, 0, null);
	}

	public static TraitEvent hit(ItemStack weapon, LivingEntity target, LivingEntity attacker, float damage) {
		return new TraitEvent(On.HIT, weapon, target.level(), attacker, target, target.position(), null, null, null, damage);
	}

	public static TraitEvent kill(ItemStack weapon, LivingEntity victim, LivingEntity killer) {
		return new TraitEvent(On.KILL, weapon, victim.level(), killer, victim, victim.position(), null, null, null, 0);
	}

	public static TraitEvent blockBreak(ItemStack tool, BlockState broken, BlockPos pos, LivingEntity breaker) {
		return new TraitEvent(On.BLOCK_BREAK, tool, breaker.level(), breaker, null, Vec3.atBottomCenterOf(pos), broken,
				null, pos, 0);
	}

	public static TraitEvent hold(ItemStack gear, LivingEntity holder) {
		return new TraitEvent(On.HOLD, gear, holder.level(), holder, null, holder.position(), null, null, null, 0);
	}

	public static TraitEvent hurt(ItemStack armor, LivingEntity wearer, DamageSource source, float damage) {
		return holder(On.HURT, armor, wearer, source, damage);
	}

	/** Something the holder did, or that was done to them. */
	public static TraitEvent holder(On on, ItemStack gear, LivingEntity holder, @Nullable DamageSource source, float amount) {
		LivingEntity attacker = source != null && source.getEntity() instanceof LivingEntity living && living != holder
				? living : null;
		return new TraitEvent(on, gear, holder.level(), holder, attacker, holder.position(), null, source, null, amount);
	}

	public static TraitEvent use(ItemStack tool, Player player) {
		return new TraitEvent(On.USE, tool, player.level(), player, null, player.position(), null, null, null, 0);
	}

	/** Happens in front of the clicked face, so that something put there is not inside the block. */
	public static TraitEvent useOnBlock(UseOnContext ctx) {
		BlockPos clicked = ctx.getClickedPos();
		return new TraitEvent(On.USE_ON_BLOCK, ctx.getItemInHand(), ctx.getLevel(), ctx.getPlayer(), null,
				Vec3.atBottomCenterOf(clicked.relative(ctx.getClickedFace())), ctx.getLevel().getBlockState(clicked), null,
				clicked, 0, null, null, 0, ctx);
	}
}
