package dev.marston.randomloot.neoforge.mixin;

import dev.marston.randomloot.platform.GameHooks;
import net.minecraft.advancements.triggers.TradeTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** TRADE, which the game tells its advancements in one place. Fabric carries the same mixin. */
@Mixin(TradeTrigger.class)
public abstract class TradeTriggerMixin {

    @Inject(method = "trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/npc/villager/AbstractVillager;Lnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"))
    private void randomloot$trigger(ServerPlayer player, AbstractVillager villager, ItemStack bought, CallbackInfo ci) {
        GameHooks.traded(player, villager, bought);
    }
}
