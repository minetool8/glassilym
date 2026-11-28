package dev.glassbreakcompat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Stream;

/**
 * Immersive Ballistic deploys TACZ Tweaks rules to <gamedir>/tacz/immersive_ballistic. Those rules let bullets
 * break blocks ("block_break") and let bullets slip through glass ("pierce") before this mod's glass logic runs.
 * This rewrites the deployed files so that:
 *   - no rule breaks any block any more ("block_break" -> never), so only glass is breakable, by this mod, and
 *   - glass is not pierced by Tweaks, so the hit reaches Better Glass Breaking / this mod.
 * Everything else (pierce for doors/foliage, particles, sounds, bullet-hole flags) is untouched. The first time a
 * file changes, the original is kept next to it as *.glassbreakcompat.bak.
 */
public final class TweaksSanitizer {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private TweaksSanitizer() {}

    public static void run() {
        if (!CompatConfig.SANITIZE_TWEAKS.get()) return;
        int changed = 0;
        try {
            flipIbConfig();
            Path root = FMLPaths.GAMEDIR.get().resolve("tacz").resolve("immersive_ballistic");
            if (Files.isDirectory(root)) {
                try (Stream<Path> files = Files.walk(root)) {
                    for (Path p : (Iterable<Path>) files::iterator) {
                        String norm = p.toString().replace('\\', '/');
                        if (!norm.endsWith(".json")) continue;
                        if (!norm.contains("/bullet_interactions/") && !norm.contains("/melee_interactions/")) continue;
                        if (fix(p)) changed++;
                    }
                }
            }
        } catch (Exception e) {
            GlassBreakCompat.LOGGER.warn("[glassbreakcompat] could not sanitize TACZ Tweaks rules", e);
        }
        GlassBreakCompat.LOGGER.info("[glassbreakcompat] TACZ Tweaks rules sanitized: {} file(s) changed", changed);
    }

    /** How many deployed rule files still let bullets break blocks (or pierce glass). */
    public static int remaining() {
        int count = 0;
        try {
            Path root = FMLPaths.GAMEDIR.get().resolve("tacz").resolve("immersive_ballistic");
            if (!Files.isDirectory(root)) return -1;
            try (Stream<Path> files = Files.walk(root)) {
                for (Path p : (Iterable<Path>) files::iterator) {
                    String norm = p.toString().replace('\\', '/');
                    if (!norm.endsWith(".json")) continue;
                    if (!norm.contains("/bullet_interactions/") && !norm.contains("/melee_interactions/")) continue;
                    String text = Files.readString(p, StandardCharsets.UTF_8);
                    if (!text.isEmpty() && text.charAt(0) == '\uFEFF') text = text.substring(1);
                    JsonElement root2;
                    try { root2 = JsonParser.parseString(text); } catch (Exception bad) { continue; }
                    if (!root2.isJsonObject()) continue;
                    JsonObject o = root2.getAsJsonObject();
                    if ((o.has("block_break") && !isNever(o.get("block_break")))
                            || (mentionsGlass(o.get("blocks")) && o.has("pierce") && !isNever(o.get("pierce")))) {
                        count++;
                    }
                }
            }
        } catch (Exception e) {
            return -2;
        }
        return count;
    }

    private static boolean fix(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') text = text.substring(1);
        JsonElement root;
        try {
            root = JsonParser.parseString(text);
        } catch (Exception bad) {
            return false;
        }
        if (!root.isJsonObject()) return false;
        JsonObject obj = root.getAsJsonObject();

        boolean changed = false;
        if (obj.has("block_break") && !isNever(obj.get("block_break"))) {
            obj.add("block_break", never());
            changed = true;
        }
        if (mentionsGlass(obj.get("blocks")) && obj.has("pierce") && !isNever(obj.get("pierce"))) {
            obj.add("pierce", never());
            changed = true;
        }
        if (!changed) return false;

        Path backup = file.resolveSibling(file.getFileName() + ".glassbreakcompat.bak");
        if (!Files.exists(backup)) Files.copy(file, backup, StandardCopyOption.COPY_ATTRIBUTES);
        Files.writeString(file, GSON.toJson(obj), StandardCharsets.UTF_8);
        return true;
    }

    private static JsonObject never() {
        JsonObject o = new JsonObject();
        o.addProperty("type", "never");
        return o;
    }

    private static boolean isNever(JsonElement e) {
        return e.isJsonObject() && e.getAsJsonObject().has("type")
                && "never".equals(e.getAsJsonObject().get("type").getAsString());
    }

    private static boolean mentionsGlass(JsonElement blocks) {
        if (blocks == null) return false;
        if (blocks.isJsonPrimitive()) return blocks.getAsString().toLowerCase().contains("glass");
        if (blocks.isJsonArray()) {
            JsonArray arr = blocks.getAsJsonArray();
            for (JsonElement el : arr) {
                if (el.isJsonPrimitive() && el.getAsString().toLowerCase().contains("glass")) return true;
            }
        }
        return false;
    }

    /** Makes Immersive Ballistic itself write "never" for block_break whenever it (re)deploys its files. */
    private static void flipIbConfig() throws IOException {
        Path toml = FMLPaths.CONFIGDIR.get().resolve("immersive_ballistic").resolve("immersive_ballistic-common.toml");
        if (!Files.isRegularFile(toml)) return;
        List<String> lines = Files.readAllLines(toml, StandardCharsets.UTF_8);
        boolean changed = false;
        for (int i = 0; i < lines.size(); i++) {
            String t = lines.get(i).trim();
            if (t.replace(" ", "").equals("disableBreakBlocks=false")) {
                lines.set(i, lines.get(i).replace("false", "true"));
                changed = true;
            }
        }
        if (changed) Files.write(toml, lines, StandardCharsets.UTF_8);
    }
}
