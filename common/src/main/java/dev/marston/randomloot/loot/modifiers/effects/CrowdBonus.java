package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.EntityHurtModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

public class CrowdBonus extends TraitEffect implements EntityHurtModifier {
    private final LevelValue perMob;
    private final LevelValue max;
    private final double radius;

    public CrowdBonus(LevelValue perMob, LevelValue max, double radius) {
        this.perMob = perMob;
        this.max = max;
        this.radius = radius;
    }

    @Override
    public void hurtEnemy(ItemStack itemstack, LivingEntity hurtee, LivingEntity hurter) {
        EntityType<?> targetType = hurtee.getType();

        // Count nearby entities of the same type (excluding the target itself)
        int nearby = hurtee.level().getEntitiesOfClass(LivingEntity.class,
            AABB.ofSize(hurtee.position(), 2 * this.radius, 2 * this.radius, 2 * this.radius),
            e -> e.getType().equals(targetType) && e != hurtee && e.isAlive()).size();

        dealBonusDamage(hurtee, hurter, attackDamage(itemstack) * Math.min(nearby * at(this.perMob), at(this.max)));
    }
}
