package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.EntityHurtModifier;
import dev.marston.randomloot.loot.modifiers.HoldModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public class WellFed extends TraitEffect implements EntityHurtModifier, HoldModifier {
    private final LevelValue share;

    public WellFed(LevelValue share) {
        this.share = share;
    }

    private static final int HUNGER_THRESHOLD = 10; // 50% of max hunger (20)

    private boolean isWellFed(LivingEntity entity) {
        if (entity instanceof Player player) {
            return player.getFoodData().getFoodLevel() >= HUNGER_THRESHOLD;
        }
        return true; // Non-players are always considered "well fed"
    }

    @Override
    public void hurtEnemy(ItemStack itemstack, LivingEntity hurtee, LivingEntity hurter) {
        // Only a well-fed attacker deals bonus melee damage. A "hungry penalty" cannot
        // be applied as a post-hit negative hurt (that would heal the target already
        // damaged by the primary swing), so the hungry case is handled purely by the
        // mining-fatigue effect in hold().
        if (!isWellFed(hurter)) {
            return;
        }

        dealBonusDamage(hurtee, hurter, attackDamage(itemstack) * at(this.share));
    }

    @Override
    public void hold(ItemStack stack, ServerLevel level, LivingEntity holder) {
        if (holder instanceof Player player) {
            acted();
            player.addEffect(new MobEffectInstance(isWellFed(player) ? MobEffects.HASTE : MobEffects.MINING_FATIGUE, 2, 0, true, false));
        }
    }
}
