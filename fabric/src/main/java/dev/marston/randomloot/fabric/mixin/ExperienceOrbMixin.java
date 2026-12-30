package dev.marston.randomloot.fabric.mixin;

import dev.marston.randomloot.platform.GameHooks;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** PICKUP_EXPERIENCE. NeoForge carries the same mixin. */
@Mixin(ExperienceOrb.class)
public abstract class ExperienceOrbMixin {

    @Inject(method = "playerTouch(Lnet/minecraft/world/entity/player/Player;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;take(Lnet/minecraft/world/entity/Entity;I)V"))
    private void randomloot$pickedUpExperience(Player player, CallbackInfo ci) {
        GameHooks.pickedUpExperience(player, ((ExperienceOrb) (Object) this).getValue());
    }
}
