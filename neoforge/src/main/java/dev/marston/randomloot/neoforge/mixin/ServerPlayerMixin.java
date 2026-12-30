package dev.marston.randomloot.neoforge.mixin;

import dev.marston.randomloot.platform.GameHooks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CRITICAL_HIT. Fabric carries the same mixin: neither loader has an event for one that landed. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {

    @Inject(method = "crit(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"))
    private void randomloot$criticalHit(Entity target, CallbackInfo ci) {
        GameHooks.criticalHit((ServerPlayer) (Object) this, target);
    }
}
