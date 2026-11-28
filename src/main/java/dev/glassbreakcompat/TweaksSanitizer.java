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
 * Immersive Ballistic deploys TACZ Tweaks rules to <gamedir>/tacz/immersive_ballistic.
 * Only the GLASS rules are changed (block_break and pierce -> never), so that glass hits reach Better Glass Breaking
 * and this mod. All other rules are left exactly as shipped: Tweaks keeps producing its impact particles, smoke, holes
 * and sounds for every other block, and the bullet guard (BulletContext/LevelMixin) is what stops bullets from
 * breaking those blocks.
 * Files an earlier version of this mod changed are restored from their *.glassbreakcompat.bak copies.
 */
public final class TweaksSanitizer {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private TweaksSanitizer() {}

    public static void run() {
        if (!CompatConfig.SANITIZE_TWEAKS.get()) return;
        int glassChanged = 0, restored = 0;
        try {
            Path root = FMLPaths.GAMEDIR.get().resolve("tacz").resolve("immersive_ballistic");
            if (Files.isDirectory(root)) {
                try (Stream<Path> files = Files.walk(root)) {
                    for (Path p : (Iterable<Path>) files::iterator) {
                        String norm = p.toString().replace('\\', '/');
                        if (!norm.endsWith(".json")) continue;
                        if (!norm.contains("/bullet_interactions/") && !norm.contains("/melee_interactions/")) continue;
                        if (isGlassFile(p)) {
                            if (fixGlass(p)) glassChanged++;
                        } else if (restore(p)) {
                            restored++;
                        }
                    }
                }
            }
            if (restored > 0) setIbDisableBreakBlocks(false);
        } catch (Exception e) {
            GlassBreakCompat.LOGGER.warn("[glassbreakcompat] could not adjust TACZ Tweaks rules", e);
        }
        GlassBreakCompat.LOGGER.info("[glassbreakcompat] TACZ Tweaks rules: glass rules neutralized in {} file(s), "
                + "{} other file(s) restored to the original", glassChanged, restored);
    }

    private static JsonObject readObject(Path file) {
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (!text.isEmpty() && text.charAt(0) == '\uFEFF') text = text.substring(1);
            JsonElement root = JsonParser.parseString(text);
            return root.isJsonObject() ? root.getAsJsonObject() : null;
        } catch (Exception bad) {
            return null;
        }
    }

    private static boolean isGlassFile(Path file) {
        JsonObject o = readObject(file);
        return o != null && mentionsGlass(o.get("blocks"));
    }

    /** Glass rules: no block_break, no pierce, so the hit reaches Better Glass Breaking / this mod. */
    private static boolean fixGlass(Path file) throws IOException {
        JsonObject obj = readObject(file);
        if (obj == null) return false;
        boolean changed = false;
        if (obj.has("block_break") && !isNever(obj.get("block_break"))) {
            obj.add("block_break", never());
            changed = true;
        }
        if (obj.has("pierce") && !isNever(obj.get("pierce"))) {
            obj.add("pierce", never());
            changed = true;
        }
        if (!changed) return false;
        Path backup = file.resolveSibling(file.getFileName() + ".glassbreakcompat.bak");
        if (!Files.exists(backup)) Files.copy(file, backup, StandardCopyOption.COPY_ATTRIBUTES);
        Files.writeString(file, GSON.toJson(obj), StandardCharsets.UTF_8);
        return true;
    }

    /** Puts back a non-glass rule file that an earlier version of this mod rewrote. */
    private static boolean restore(Path file) throws IOException {
        Path backup = file.resolveSibling(file.getFileName() + ".glassbreakcompat.bak");
        if (!Files.exists(backup)) return false;
        Files.copy(backup, file, StandardCopyOption.REPLACE_EXISTING);
        Files.delete(backup);
        return true;
    }

    /** How many GLASS rule files still let bullets break or pierce glass (should be 0). */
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
                    JsonObject o = readObject(p);
                    if (o == null || !mentionsGlass(o.get("blocks"))) continue;
                    if ((o.has("block_break") && !isNever(o.get("block_break")))
                            || (o.has("pierce") && !isNever(o.get("pierce")))) {
                        count++;
                    }
                }
            }
        } catch (Exception e) {
            return -2;
        }
        return count;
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

    /** Earlier versions of this mod turned Immersive Ballistic's disableBreakBlocks on; this puts it back to the default. */
    private static void setIbDisableBreakBlocks(boolean value) throws IOException {
        Path toml = FMLPaths.CONFIGDIR.get().resolve("immersive_ballistic").resolve("immersive_ballistic-common.toml");
        if (!Files.isRegularFile(toml)) return;
        List<String> lines = Files.readAllLines(toml, StandardCharsets.UTF_8);
        boolean changed = false;
        String from = value ? "false" : "true";
        for (int i = 0; i < lines.size(); i++) {
            String t = lines.get(i).trim().replace(" ", "");
            if (t.equals("disableBreakBlocks=" + from)) {
                lines.set(i, lines.get(i).replace(from, String.valueOf(value)));
                changed = true;
            }
        }
        if (changed) Files.write(toml, lines, StandardCharsets.UTF_8);
    }
}
