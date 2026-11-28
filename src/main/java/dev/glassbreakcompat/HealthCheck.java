package dev.glassbreakcompat;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Immersive Ballistic only supplies sounds, particle types and rules; TACZ Tweaks is what reads those rules and plays
 * them. This lists anything missing from that chain so it is visible instead of silent.
 */
public final class HealthCheck {
    private HealthCheck() {}

    public static boolean tweaksLoaded() {
        ModList ml = ModList.get();
        return ml.isLoaded("tacztweaks") || ml.isLoaded("tacz_tweaks");
    }

    public static List<String> problems() {
        List<String> out = new ArrayList<>();
        ModList ml = ModList.get();
        boolean ib = ml.isLoaded("immersive_ballistic");
        if (!ib) {
            out.add("Immersive Ballistic is not loaded, so none of its impact sounds, smoke or dust can appear.");
        }
        if (!tweaksLoaded()) {
            out.add("TACZ Tweaks was not found. Immersive Ballistic's sounds and particles are played by TACZ Tweaks.");
        }
        if (ib && !Files.isDirectory(FMLPaths.GAMEDIR.get().resolve("tacz").resolve("immersive_ballistic"))) {
            out.add("Immersive Ballistic's rule files are not in <game folder>/tacz/immersive_ballistic yet.");
        }
        if (!ml.isLoaded("tacz_dynamic_bulletholes")) {
            out.add("TACZ Dynamic Bulletholes is not loaded.");
        }
        return out;
    }

    public static List<String> relatedMods() {
        List<String> out = new ArrayList<>();
        ModList.get().getMods().forEach(m -> {
            String id = m.getModId();
            String l = id.toLowerCase();
            if (l.contains("tacz") || l.contains("tweak") || l.contains("ballistic") || l.contains("suppress")
                    || l.contains("supress") || l.contains("glass") || l.equals("tsaz") || l.contains("bullet")) {
                out.add(id + " " + m.getVersion());
            }
        });
        return out;
    }
}
