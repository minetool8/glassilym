package dev.glassbreakcompat.mixin;

import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Read access to the protected state of a client particle. */
@Mixin(Particle.class)
public interface ParticleAccess {
    @Accessor("x") double glassbreakcompat$x();
    @Accessor("y") double glassbreakcompat$y();
    @Accessor("z") double glassbreakcompat$z();
    @Accessor("xo") double glassbreakcompat$xo();
    @Accessor("yo") double glassbreakcompat$yo();
    @Accessor("zo") double glassbreakcompat$zo();
    @Accessor("age") int glassbreakcompat$age();
    @Accessor("lifetime") int glassbreakcompat$lifetime();
    @Invoker("getLightColor") int glassbreakcompat$light(float partialTick);
}
