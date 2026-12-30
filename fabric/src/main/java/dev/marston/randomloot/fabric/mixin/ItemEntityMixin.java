package dev.marston.randomloot.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.marston.randomloot.platform.GameHooks;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** PICKUP. NeoForge carries the same mixin. */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {

    @WrapOperation(method = "playerTouch(Lnet/minecraft/world/entity/player/Player;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;add(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean randomloot$pickedUp(Inventory inventory, ItemStack stack, Operation<Boolean> original) {
        ItemStack before = stack.copy();
        boolean added = original.call(inventory, stack);
        GameHooks.pickedUp(inventory.player, before, stack);
        return added;
    }
}
