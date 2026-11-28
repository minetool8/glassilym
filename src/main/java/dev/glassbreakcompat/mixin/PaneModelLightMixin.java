package dev.glassbreakcompat.mixin;

import dev.glassbreakcompat.ClientCompatConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Better Glass Breaking bakes its crack and edge lines with the "fully lit" light value 0xF000F0, which makes them
 * glow bright white regardless of the world's light. This swaps that value for a normal light level so the lines are
 * lit like any other block. (The target methods are all static, so the handler is static too.)
 */
@Pseudo
@Mixin(targets = "dev.betterglassbreaking.forge.client.PaneModel", remap = false)
public abstract class PaneModelLightMixin {

    @ModifyConstant(method = {"build", "glints", "emit", "triangle", "scorch"},
            constant = @Constant(intValue = 0xF000F0), remap = false, require = 0)
    private static int glassbreakcompat$dimBakedLight(int original) {
        if (!ClientCompatConfig.DIM_CRACKS.get()) return original;
        int level = ClientCompatConfig.CRACK_LIGHT.get();
        return (level << 4) | (level << 20);
    }
}
