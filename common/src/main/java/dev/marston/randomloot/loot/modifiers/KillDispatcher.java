package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.loot.LootItem;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.stats.ModStat;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Routes kills to {@link EntityKillModifier} traits on the killer's main-hand
 * tool. Called from each loader's death event (rather than checking victim
 * health in the hurt hook) so kills are credited no matter how the trait's
 * tool finished the job. Reached through
 * {@link dev.marston.randomloot.platform.GameHooks#kill}, which says what a
 * loader hands it; NeoForge also calls on the client, which TraitDispatch.kill
 * ignores.
 */
public final class KillDispatcher {

	private KillDispatcher() {
	}

	public static void onLivingDeath(LivingEntity victim, DamageSource source) {
		if (!(source.getEntity() instanceof LivingEntity killer)) {
			return;
		}

		ItemStack weapon = killer.getMainHandItem();
		if (!(weapon.getItem() instanceof LootItem)) {
			return;
		}

		if (!LootUtils.isRolling(weapon)) {
			ModStat.KILLS.award(killer);
		}
		TraitDispatch.kill(weapon, victim, killer);
	}
}
