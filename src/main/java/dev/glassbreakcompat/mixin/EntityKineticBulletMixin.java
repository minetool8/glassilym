package dev.glassbreakcompat.mixin;

import dev.glassbreakcompat.BulletContext;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Marks the span in which a TACZ bullet is being processed (see {@link BulletContext}). */
@Pseudo
@Mixin(targets = "com.tacz.guns.entity.EntityKineticBullet", remap = false)
public abstract class EntityKineticBulletMixin {

    @Inject(method = "onBulletTick", at = @At("HEAD"), remap = false, require = 0)
    private void glassbreakcompat$begin(CallbackInfo ci) {
        BulletContext.begin(((Entity) (Object) this).level());
    }

    @Inject(method = "onBulletTick", at = @At("RETURN"), remap = false, require = 0)
    private void glassbreakcompat$end(CallbackInfo ci) {
        BulletContext.end();
    }
}
