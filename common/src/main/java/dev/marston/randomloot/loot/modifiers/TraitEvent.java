package dev.marston.randomloot.loot.modifiers;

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
 * @param source the damage the wearer is about to take, or null
 */
public record TraitEvent(On on, ItemStack gear, Level level, LivingEntity holder, @Nullable LivingEntity other,
		Vec3 pos, @Nullable BlockState block, @Nullable DamageSource source) {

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
		USE_ON_BLOCK(UseModifier.class);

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

	public static TraitEvent hit(ItemStack weapon, LivingEntity target, LivingEntity attacker) {
		return new TraitEvent(On.HIT, weapon, target.level(), attacker, target, target.position(), null, null);
	}

	public static TraitEvent kill(ItemStack weapon, LivingEntity victim, LivingEntity killer) {
		return new TraitEvent(On.KILL, weapon, victim.level(), killer, victim, victim.position(), null, null);
	}

	public static TraitEvent blockBreak(ItemStack tool, BlockState broken, BlockPos pos, LivingEntity breaker) {
		return new TraitEvent(On.BLOCK_BREAK, tool, breaker.level(), breaker, null, Vec3.atBottomCenterOf(pos), broken, null);
	}

	public static TraitEvent hold(ItemStack gear, LivingEntity holder) {
		return new TraitEvent(On.HOLD, gear, holder.level(), holder, null, holder.position(), null, null);
	}

	public static TraitEvent hurt(ItemStack armor, LivingEntity wearer, DamageSource source) {
		LivingEntity attacker = source.getEntity() instanceof LivingEntity living && living != wearer ? living : null;
		return new TraitEvent(On.HURT, armor, wearer.level(), wearer, attacker, wearer.position(), null, source);
	}

	public static TraitEvent use(ItemStack tool, Player player) {
		return new TraitEvent(On.USE, tool, player.level(), player, null, player.position(), null, null);
	}

	/** Happens in front of the clicked face, so that something put there is not inside the block. */
	public static TraitEvent useOnBlock(UseOnContext ctx) {
		BlockPos clicked = ctx.getClickedPos();
		return new TraitEvent(On.USE_ON_BLOCK, ctx.getItemInHand(), ctx.getLevel(), ctx.getPlayer(), null,
				Vec3.atBottomCenterOf(clicked.relative(ctx.getClickedFace())), ctx.getLevel().getBlockState(clicked), null);
	}
}
