package dev.marston.randomloot.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.marston.randomloot.platform.GameHooks;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * ENTITY_DROPS: hands over what a dead entity's loot table gave, and nothing it carried.
 * NeoForge carries the same mixin.
 */
@Mixin(LivingEntity.class)
public abstract class EntityDropsMixin {

    @WrapOperation(
            method = "dropFromLootTable(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;ZLnet/minecraft/resources/ResourceKey;Ljava/util/function/Consumer;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;JLjava/util/function/Consumer;)V"))
    private void randomloot$drops(LootTable table, LootParams params, long seed, Consumer<ItemStack> output,
            Operation<Void> original, @Local(argsOnly = true) DamageSource source) {
        List<ItemStack> drops = new ArrayList<>();
        Consumer<ItemStack> collect = drops::add;
        original.call(table, params, seed, collect);
        GameHooks.entityDrops((LivingEntity) (Object) this, source, drops).forEach(output);
    }
}
