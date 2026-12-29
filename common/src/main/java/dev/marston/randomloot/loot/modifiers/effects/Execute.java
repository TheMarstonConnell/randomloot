package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.advancements.ModCriteria;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;

public class Execute extends TraitAction {
    /** Share of its health a target has to be down to. */
    private final LevelValue below;

    public Execute(Trigger trigger, LevelValue below) {
        super(trigger);
        this.below = below;
    }

    @Override
    protected boolean act(TraitEvent event, LivingEntity hurtee) {
        LivingEntity hurter = event.holder();
        float healthPercent = hurtee.getHealth() / hurtee.getMaxHealth();

        if (healthPercent > at(this.below)) {
            return false;
        }
        dealBonusDamage(hurtee, hurter, Float.MAX_VALUE);

        ModCriteria.traitUsed(hurter, trait());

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
        return true;
    }
}
