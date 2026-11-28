package dev.glassbreakcompat;

import com.mojang.logging.LogUtils;
import dev.betterglassbreaking.forge.GlassConfig;
import dev.betterglassbreaking.forge.compat.TaczCompat;
import dev.glassbreakcompat.compat.TaczFallback;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(GlassBreakCompat.ID)
public class GlassBreakCompat {
    public static final String ID = "glassbreakcompat";
    public static final Logger LOGGER = LogUtils.getLogger();

    public GlassBreakCompat() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, CompatConfig.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, ClientCompatConfig.SPEC);
        FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (ModConfigEvent.Reloading e) -> GlassNames.clearCache());

        MinecraftForge.EVENT_BUS.register(new SprintImpactHandler());
        MinecraftForge.EVENT_BUS.register(new FallHandler());
        MinecraftForge.EVENT_BUS.addListener(this::onServerStarted);
        MinecraftForge.EVENT_BUS.addListener((ServerStartingEvent e) -> TweaksSanitizer.run());
        MinecraftForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> CheckCommand.register(e.getDispatcher()));
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (!CompatConfig.WARN_MISSING.get()) return;
            if (!(e.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp)) return;
            for (String problem : HealthCheck.problems()) {
                sp.sendSystemMessage(net.minecraft.network.chat.Component.literal("[glassbreakcompat] " + problem)
                        .withStyle(net.minecraft.ChatFormatting.RED));
            }
        });
        FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent e) -> e.enqueueWork(TweaksSanitizer::run));


        if (FMLEnvironment.dist == Dist.CLIENT) {
            MinecraftForge.EVENT_BUS.register(new ShardWalkSounds());
        }

        if (ModList.get().isLoaded("tacz")) {
            TaczFallback.register();
        }
    }

    private void onServerStarted(ServerStartedEvent event) {
        boolean tacz = ModList.get().isLoaded("tacz");
        LOGGER.info("[glassbreakcompat] ready. kickshatter={} tacz={}",
                ModList.get().isLoaded("kickshatter"), tacz);
        try {
            if (tacz && !GlassConfig.current().taczCompat()) {
                LOGGER.warn("[glassbreakcompat] Better Glass Breaking has taczCompat=false; "
                        + "TACZ bullets will use my fallback path instead of BGB's native one.");
            }
            if (tacz) {
                LOGGER.info("[glassbreakcompat] BGB native TACZ adapter active: {}", TaczCompat.active());
            }
            if (GlassConfig.current().healing()) {
                LOGGER.warn("[glassbreakcompat] BGB 'healing' is ON: broken glass will repair itself over time. "
                        + "Set healing=false in BGB's config if broken glass must stay broken.");
            }
        } catch (Throwable t) {
            LOGGER.warn("[glassbreakcompat] diagnostics skipped: {}", t.toString());
        }
    }
}
