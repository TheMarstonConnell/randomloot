package dev.marston.randomloot.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.marston.randomloot.platform.GameHooks;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** DEATH: has the last word on whether a totem saves an entity. Fabric carries the same mixin. */
@Mixin(LivingEntity.class)
public abstract class DeathProtectionMixin {

    @ModifyReturnValue(method = "checkTotemDeathProtection(Lnet/minecraft/world/damagesource/DamageSource;)Z", at = @At("RETURN"))
    private boolean randomloot$death(boolean saved, DamageSource source) {
        return GameHooks.death((LivingEntity) (Object) this, source, saved);
    }
}
