package dev.glassbreakcompat;

import com.mojang.brigadier.CommandDispatcher;
import dev.betterglassbreaking.forge.GlassConfig;
import dev.betterglassbreaking.forge.compat.TaczCompat;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/** /glassbreakcompat check: shows how the block you look at is classified and what has happened so far. */
public final class CheckCommand {
    private CheckCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("glassbreakcompat")
                .then(Commands.literal("check").executes(ctx -> run(ctx.getSource()))));
    }

    private static int run(CommandSourceStack src) {
        List<String> out = new ArrayList<>();
        ServerLevel level = src.getLevel();

        if (src.getEntity() instanceof ServerPlayer p) {
            Vec3 eye = p.getEyePosition();
            BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(8)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            if (hit.getType() == HitResult.Type.BLOCK) {
                BlockState st = level.getBlockState(hit.getBlockPos());
                ResourceLocation id = ForgeRegistries.BLOCKS.getKey(st.getBlock());
                out.add("Looking at: " + id);
                out.add("  classified as: " + GlassImpacts.classify(level, hit.getBlockPos(), st)
                        + "  (BGB = procedural, NORMAL = plain break, NONE = not glass)");
                out.add("  Better Glass Breaking supports it: " + SprintImpactHandler.handledByBgb(level, hit.getBlockPos(), st));
                out.add("  name rule, procedural shape: " + GlassNames.matches(st)
                        + " | name rule, other glass: " + GlassNames.isOtherGlass(st));
            } else {
                out.add("Looking at: nothing within 8 blocks (aim at a glass block and run it again)");
            }
        }

        try {
            out.add("BGB's own TACZ adapter active: " + TaczCompat.active()
                    + " | BGB taczCompat=" + GlassConfig.current().taczCompat()
                    + " | healing=" + GlassConfig.current().healing());
        } catch (Throwable t) {
            out.add("Could not read Better Glass Breaking state: " + t);
        }
        out.add("TACZ loaded: " + ModList.get().isLoaded("tacz")
                + " | Immersive Ballistic: " + ModList.get().isLoaded("immersive_ballistic")
                + " | Dynamic Bulletholes: " + ModList.get().isLoaded("tacz_dynamic_bulletholes"));

        out.add("Related mods loaded: " + String.join(", ", HealthCheck.relatedMods()));
        for (String problem : HealthCheck.problems()) out.add("PROBLEM: " + problem);

        out.add("Built-in ballistic effects: mode=" + CompatConfig.BALLISTIC_EFFECTS.get()
                + " | TACZ Tweaks present: " + HealthCheck.tweaksLoaded()
                + " | status: " + Diagnostics.effectsStatus
                + " | particle bursts sent: " + Diagnostics.effectParticles
                + " | sounds played: " + Diagnostics.effectSounds);
        out.add("  last bullet impact: " + Diagnostics.lastEffect);

        out.add("Gun hits on blocks seen: " + Diagnostics.gunHitEvents + " (last: " + Diagnostics.lastGunHitBlock + ")");
        out.add("  glass sent to BGB: " + Diagnostics.glassProcedural + ", accepted: " + Diagnostics.glassProceduralAccepted
                + " | normal glass breaks: " + Diagnostics.glassNormalBreaks);
        out.add("Block breaks refused during gunfire: " + Diagnostics.blockedDestroys
                + " (last: " + Diagnostics.lastBlockedBlock + ")");

        int left = TweaksSanitizer.remaining();
        out.add("Glass rule files still allowing break/pierce (should be 0): "
                + (left == -1 ? "folder not found" : left == -2 ? "could not read" : String.valueOf(left)));

        for (String line : out) {
            src.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }
}
