package dev.marston.randomloot.neoforge.mixin;

import dev.marston.randomloot.platform.GameHooks;
import java.util.function.Consumer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** ITEM_BREAK. NeoForge's own overload of applyDamage, which every caller ends up in. */
@Mixin(ItemStack.class)
public abstract class ItemStackMixin {

    @ModifyVariable(method = "applyDamage(ILnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
            at = @At("HEAD"), argsOnly = true)
    private int randomloot$itemBreak(int damage, int damageArg, LivingEntity owner, Consumer<ItemStack> onBreak) {
        return GameHooks.applyDamage((ItemStack) (Object) this, damage, owner);
    }
}
