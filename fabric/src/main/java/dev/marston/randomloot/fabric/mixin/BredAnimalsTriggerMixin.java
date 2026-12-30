package dev.marston.randomloot.fabric.mixin;

import dev.marston.randomloot.platform.GameHooks;
import net.minecraft.advancements.triggers.BredAnimalsTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.Animal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** BREED, which the game tells its advancements in one place. NeoForge carries the same mixin. */
@Mixin(BredAnimalsTrigger.class)
public abstract class BredAnimalsTriggerMixin {

    @Inject(method = "trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/animal/Animal;Lnet/minecraft/world/entity/animal/Animal;Lnet/minecraft/world/entity/AgeableMob;)V", at = @At("HEAD"))
    private void randomloot$trigger(ServerPlayer player, Animal parent, Animal partner, AgeableMob child, CallbackInfo ci) {
        GameHooks.bred(player, parent, child);
    }
}
