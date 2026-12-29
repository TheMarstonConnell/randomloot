package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.Stored;
import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import dev.marston.randomloot.loot.modifiers.UseModifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class ThrowFireball extends TraitEffect implements UseModifier {
	private static final String DAMAGE = "DAMAGE";

	private final int power;
	/** Durability a fire ball costs. Stored, so gear keeps the cost it was made with. */
	private final Stored<Integer> damage;

	/** @param power the explosion's size, 1 for a ghast's */
	public ThrowFireball(int power, int cost) {
		this.power = power;
		this.damage = shownAs("cost", stored(DAMAGE, cost));
	}

	@Override
	public boolean use(Level level, Player player, InteractionHand hand) {
		double d1 = 2.5D;
		Vec3 vec3 = player.getLookAngle();

		LargeFireball largefireball = new LargeFireball(level, player, vec3, this.power);

		largefireball.setPos(player.getX() + vec3.x * d1, player.getY(0.5D) + 0.5D, player.getZ() + vec3.z * d1);

		level.addFreshEntity(largefireball);

		TraitDispatch.spendDurability(player.getItemInHand(hand), this.damage.get(), player, EquipmentSlot.MAINHAND);

		return true;
	}

	@Override
	public boolean useAnywhere() {
		return true;
	}
}
