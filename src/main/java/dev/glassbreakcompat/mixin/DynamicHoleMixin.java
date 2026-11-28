package dev.glassbreakcompat.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.dynamicbulletholes.config.BulletHoleConfig;
import dev.glassbreakcompat.client.ShaderCompat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * TACZ Dynamic Bulletholes draws its decals with a custom core shader and a custom vertex format, which shader
 * packs hide. While a shader pack is active this draws the same decal (same texture, size, roll, flips, fade)
 * as an ordinary translucent particle quad, tinted with the hit block's colour, so it shows under any pack.
 */
@Pseudo
@Mixin(targets = "com.tacz.dynamicbulletholes.particle.DynamicBulletHoleParticle", remap = false)
public abstract class DynamicHoleMixin {
    @Shadow private Direction direction;
    @Shadow private BlockPos pos;
    @Shadow private TextureAtlasSprite decal;
    @Shadow private float fadeStart;
    @Shadow private float baseAlpha;
    @Shadow private float roll;
    @Shadow private boolean flipH;
    @Shadow private boolean flipV;

    @Inject(method = "m_7556_", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void glassbreakcompat$renderType(CallbackInfoReturnable<ParticleRenderType> cir) {
        if (ShaderCompat.useVanillaHoleRenderer()) {
            cir.setReturnValue(ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT);
        }
    }

    @Inject(method = "m_5744_", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void glassbreakcompat$render(VertexConsumer buffer, Camera camera, float pt, CallbackInfo ci) {
        if (!ShaderCompat.useVanillaHoleRenderer()) return;
        ci.cancel();
        if (decal == null || direction == null || pos == null) return;

        Particle self = (Particle) (Object) this;
        ParticleAccess acc = (ParticleAccess) self;
        Vec3 cam = camera.getPosition();

        double x = Mth.lerp(pt, acc.glassbreakcompat$xo(), acc.glassbreakcompat$x());
        double y = Mth.lerp(pt, acc.glassbreakcompat$yo(), acc.glassbreakcompat$y());
        double z = Mth.lerp(pt, acc.glassbreakcompat$zo(), acc.glassbreakcompat$z());

        // snap the decal onto the face it hit, a hair in front of it
        Vec3i n = direction.getNormal();
        double eps = 0.0025;
        if (n.getX() != 0) x = pos.getX() + (n.getX() > 0 ? 1 : 0) + n.getX() * eps;
        if (n.getY() != 0) y = pos.getY() + (n.getY() > 0 ? 1 : 0) + n.getY() * eps;
        if (n.getZ() != 0) z = pos.getZ() + (n.getZ() > 0 ? 1 : 0) + n.getZ() * eps;

        // basis on the face: up x normal, then normal x that
        double ux = 0, uy = 0, uz = 0;
        if (n.getY() != 0) uz = 1; else uy = 1;
        double t1x = uy * n.getZ() - uz * n.getY();
        double t1y = uz * n.getX() - ux * n.getZ();
        double t1z = ux * n.getY() - uy * n.getX();
        double len = Math.sqrt(t1x * t1x + t1y * t1y + t1z * t1z);
        t1x /= len; t1y /= len; t1z /= len;
        double t2x = n.getY() * t1z - n.getZ() * t1y;
        double t2y = n.getZ() * t1x - n.getX() * t1z;
        double t2z = n.getX() * t1y - n.getY() * t1x;

        double cs = Math.cos(roll), sn = Math.sin(roll);
        double size = ((SingleQuadParticle) self).getQuadSize(pt);
        double ax = (t1x * cs + t2x * sn) * size, ay = (t1y * cs + t2y * sn) * size, az = (t1z * cs + t2z * sn) * size;
        double bx = (-t1x * sn + t2x * cs) * size, by = (-t1y * sn + t2y * cs) * size, bz = (-t1z * sn + t2z * cs) * size;

        float u0 = decal.getU0(), u1 = decal.getU1(), v0 = decal.getV0(), v1 = decal.getV1();
        if (flipH) { float t = u0; u0 = u1; u1 = t; }
        if (flipV) { float t = v0; v0 = v1; v1 = t; }

        // colour: the hit block's map colour, darkened like the shader's hole shading
        float r = 0.5f, g = 0.5f, b = 0.5f;
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            int rgb = level.getBlockState(pos).getMapColor(level, pos).col;
            float shade = 1.0f - 0.6f * BulletHoleConfig.holeDarkness();
            r = ((rgb >> 16) & 255) / 255f * shade;
            g = ((rgb >> 8) & 255) / 255f * shade;
            b = (rgb & 255) / 255f * shade;
        }

        float fade = 1.0f;
        float life = Math.max(1, acc.glassbreakcompat$lifetime());
        float frac = (acc.glassbreakcompat$age() + pt) / life;
        if (frac > fadeStart) fade = Math.max(0f, 1f - (frac - fadeStart) / Math.max(1.0e-3f, 1f - fadeStart));
        float alpha = baseAlpha * fade;
        int light = acc.glassbreakcompat$light(pt);

        double cx = x - cam.x, cy = y - cam.y, cz = z - cam.z;
        buffer.vertex(cx - ax - bx, cy - ay - by, cz - az - bz).uv(u0, v1).color(r, g, b, alpha).uv2(light).endVertex();
        buffer.vertex(cx - ax + bx, cy - ay + by, cz - az + bz).uv(u0, v0).color(r, g, b, alpha).uv2(light).endVertex();
        buffer.vertex(cx + ax + bx, cy + ay + by, cz + az + bz).uv(u1, v0).color(r, g, b, alpha).uv2(light).endVertex();
        buffer.vertex(cx + ax - bx, cy + ay - by, cz + az - bz).uv(u1, v1).color(r, g, b, alpha).uv2(light).endVertex();
    }
}
