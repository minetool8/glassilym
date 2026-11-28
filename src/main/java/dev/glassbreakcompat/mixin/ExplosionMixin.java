package dev.glassbreakcompat.mixin;

import dev.glassbreakcompat.ExplosionGuard;
import net.minecraft.world.level.Explosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Explosion.class)
public abstract class ExplosionMixin {
    @Inject(method = "finalizeExplosion(Z)V", at = @At("HEAD"))
    private void glassbreakcompat$begin(boolean spawnParticles, CallbackInfo ci) {
        ExplosionGuard.exploding = true;
    }

    @Inject(method = "finalizeExplosion(Z)V", at = @At("RETURN"))
    private void glassbreakcompat$end(boolean spawnParticles, CallbackInfo ci) {
        ExplosionGuard.exploding = false;
    }
}
