package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.BlockBreakModifier;
import dev.marston.randomloot.loot.modifiers.ModifierConstants;
import dev.marston.randomloot.loot.modifiers.Stored;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level.ExplosionInteraction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class Explode extends TraitEffect implements BlockBreakModifier {
	/** Blast size. Stored, so gear keeps the size it was made with. */
	private final Stored<Float> power;

	public Explode(float power) {
		this.power = shownAs("power", stored(ModifierConstants.POWER, power));
	}

	@Override
	public void startBreak(ItemStack itemstack, BlockState broken, BlockPos pos, LivingEntity player) {
		Level l = player.level();

		l.explode(player, Explosion.getDefaultDamageSource(l, player), null, pos.getX(), pos.getY() + 0.5, pos.getZ(), power.get(), false, ExplosionInteraction.TNT);
	}

}
