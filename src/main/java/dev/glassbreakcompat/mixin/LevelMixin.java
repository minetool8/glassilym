package dev.glassbreakcompat.mixin;

import dev.glassbreakcompat.BulletContext;
import dev.glassbreakcompat.ExplosionGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Refuses block destruction that happens while a TACZ bullet is being processed, by whichever route:
 * Level.destroyBlock (TACZ's own glass destroy, most rule systems) or a direct removal (setBlock to air).
 * Glass is broken by this mod (procedurally through Better Glass Breaking, or with a bypassed normal break).
 * Explosions are exempt, so explosive ammo behaves as before.
 */
@Mixin(Level.class)
public abstract class LevelMixin {

    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",
            at = @At("HEAD"), cancellable = true)
    private void glassbreakcompat$noBulletBreaking(BlockPos pos, boolean drop, Entity breaker, int depth,
                                                   CallbackInfoReturnable<Boolean> cir) {
        Level self = (Level) (Object) this;
        if (!ExplosionGuard.exploding && BulletContext.blocksDestruction(self)) {
            BulletContext.noteBlocked(self, pos);
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("HEAD"), cancellable = true)
    private void glassbreakcompat$noBulletRemoval(BlockPos pos, BlockState newState, int flags, int depth,
                                                  CallbackInfoReturnable<Boolean> cir) {
        if (!newState.isAir() || ExplosionGuard.exploding) return;
        Level self = (Level) (Object) this;
        if (!BulletContext.blocksDestruction(self)) return;
        if (self.getBlockState(pos).isAir()) return;
        BulletContext.noteBlocked(self, pos);
        cir.setReturnValue(false);
    }
}
