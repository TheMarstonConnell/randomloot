package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

public class CrowdBonus extends TraitAction {
    private final LevelValue perMob;
    private final LevelValue max;
    private final LevelValue radius;

    public CrowdBonus(Trigger trigger, LevelValue perMob, LevelValue max, LevelValue radius) {
        super(trigger);
        this.perMob = perMob;
        this.max = max;
        this.radius = radius;
    }

    @Override
    protected boolean act(TraitEvent event, LivingEntity hurtee) {
        EntityType<?> targetType = hurtee.getType();

        // Count nearby entities of the same type (excluding the target itself)
        double size = 2 * at(this.radius);
        int nearby = hurtee.level().getEntitiesOfClass(LivingEntity.class,
            AABB.ofSize(hurtee.position(), size, size, size),
            e -> e.getType().equals(targetType) && e != hurtee && e.isAlive()).size();

        return dealBonusDamage(hurtee, event.holder(), weaponDamage(event) * Math.min(nearby * at(this.perMob), at(this.max)));
    }
}
