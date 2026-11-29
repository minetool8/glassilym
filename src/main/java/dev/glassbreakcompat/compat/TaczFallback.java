package dev.glassbreakcompat.compat;

import com.tacz.guns.api.event.server.AmmoHitBlockEvent;
import com.tacz.guns.entity.EntityKineticBullet;
import dev.betterglassbreaking.core.GameplayConfig;
import dev.betterglassbreaking.core.GameplayRules;
import dev.betterglassbreaking.core.GameplayRules.Source;
import dev.betterglassbreaking.core.GameplayRules.SourceFacts;
import dev.betterglassbreaking.forge.PaneImpacts;
import dev.betterglassbreaking.forge.compat.TaczCompat;
import dev.glassbreakcompat.CompatConfig;
import dev.glassbreakcompat.Diagnostics;
import dev.glassbreakcompat.GlassBreakCompat;
import dev.glassbreakcompat.GlassImpacts;
import dev.glassbreakcompat.SprintImpactHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * Only used when TACZ is installed.
 * - Glass Better Glass Breaking can model: its own TACZ adapter handles it; this is the safety net when
 *   that adapter is switched off.
 * - Glass-named blocks it cannot model (slabs, arches, vertical slabs...): broken normally here.
 */
public final class TaczFallback {
    private TaczFallback() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, AmmoHitBlockEvent.class, TaczFallback::onHit);
    }

    private static void onHit(AmmoHitBlockEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;

        BlockHitResult hit = e.getHitResult();
        BlockPos pos = hit.getBlockPos();
        EntityKineticBullet bullet = e.getAmmo();

        Diagnostics.gunHitEvents++;
        Diagnostics.lastGunHitBlock = level.getBlockState(pos).getBlock().getDescriptionId() + " at " + pos.toShortString();

        GlassImpacts.Kind kind = GlassImpacts.classify(level, pos, level.getBlockState(pos));
        if (kind == GlassImpacts.Kind.NONE) {
            // not glass: Immersive Ballistic's dust / smoke / debris particles and impact sounds
            BallisticEffects.onBlockHit(level, bullet, hit);
            return;
        }

        if (kind == GlassImpacts.Kind.NORMAL) {
            Diagnostics.glassNormalBreaks++;
            if (GlassImpacts.normalBreak(level, pos, SprintImpactHandler.actor(bullet.getOwner())) && e.isCancelable()) {
                e.setCanceled(true); // bullet carries on through the broken glass
            }
            return;
        }

        // Kind.BGB: Better Glass Breaking's procedural break, driven from here
        if (TaczCompat.active()) return; // BGB's own adapter is handling this bullet

        Vec3 motion = bullet.getDeltaMovement();
        if (motion.lengthSqr() < 1.0e-6) return;

        GameplayConfig cfg = SprintImpactHandler.forcedConfig();
        Vec3 dir = motion.normalize();
        double damage = bullet.getDamage(hit.getLocation()) * cfg.taczDamageMultiplier();
        Source source = GameplayRules.enabled(Source.BULLET, cfg) ? Source.BULLET : Source.ARROW;
        SourceFacts facts = new SourceFacts(source, motion.length(), Math.max(damage, 1.0), 0);
        Vec3 start = hit.getLocation().subtract(dir.scale(0.3));

        Diagnostics.glassProcedural++;
        boolean accepted = PaneImpacts.enqueue(level, pos, start, dir.scale(1.6), facts, cfg,
                SprintImpactHandler.actor(bullet.getOwner()), ItemStack.EMPTY, null, false, false);
        if (accepted) Diagnostics.glassProceduralAccepted++;
        if (CompatConfig.DEBUG.get()) {
            GlassBreakCompat.LOGGER.info("[glassbreakcompat] bullet hit glass at {}: accepted={} source={} damage={}",
                    pos, accepted, source, String.format("%.1f", damage));
        }
        if (accepted && e.isCancelable()) {
            e.setCanceled(true); // bullet carries on through the hole it is making
        }
    }
}
