package dev.marston.randomloot.loot.modifiers.hurter;

import dev.marston.randomloot.advancements.ModCriteria;
import dev.marston.randomloot.loot.modifiers.EntityHurtModifier;
import dev.marston.randomloot.loot.modifiers.AbstractModifier;
import dev.marston.randomloot.stats.ModStat;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public class Executioner extends AbstractModifier implements EntityHurtModifier {
    private float getHealthThreshold() {
        // Level 1: 20%, Level 2: 25%, Level 3: 30%, Level 4: 35%, Level 5: 40%
        return 0.15f + (traitLevel() * 0.05f);
    }

    @Override
    public String description() {
        return "Instantly kills mobs below " + String.format("%.0f", getHealthThreshold() * 100) + "% health";
    }

    @Override
    public void hurtEnemy(ItemStack itemstack, LivingEntity hurtee, LivingEntity hurter) {
        float healthPercent = hurtee.getHealth() / hurtee.getMaxHealth();

        if (healthPercent <= getHealthThreshold()) {
            // The swing itself, or an earlier trait, may have killed it already.
            boolean wasAlive = !hurtee.isDeadOrDying();
            dealBonusDamage(hurtee, hurter, Float.MAX_VALUE);

            ModCriteria.traitUsed(hurter, this);
            if (wasAlive && hurtee.isDeadOrDying()) {
                ModStat.EXECUTIONS.award(hurter);
            }

            ServerLevel serverLevel = (ServerLevel) hurtee.level();
            serverLevel.sendParticles(
                ParticleTypes.CRIT,
                hurtee.getX(), hurtee.getY() + hurtee.getBbHeight() / 2, hurtee.getZ(),
                20, 0.5, 0.5, 0.5, 0.1
            );

            serverLevel.playSound(
                null, hurtee.getX(), hurtee.getY(), hurtee.getZ(),
                SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS,
                1.0f, 0.5f
            );
        }
    }
}
