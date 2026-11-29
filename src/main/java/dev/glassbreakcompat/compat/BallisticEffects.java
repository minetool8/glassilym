package dev.glassbreakcompat.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.StringReader;
import com.tacz.guns.entity.EntityKineticBullet;
import dev.glassbreakcompat.CompatConfig;
import dev.glassbreakcompat.Diagnostics;
import dev.glassbreakcompat.GlassBreakCompat;
import dev.glassbreakcompat.HealthCheck;
import net.minecraft.commands.arguments.ParticleArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModFileInfo;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Immersive Ballistic ships rule files (bullet_particles / bullet_sounds) but contains no code that runs them; TACZ
 * Tweaks normally does. This runs the "hit" part of those rules itself when a bullet hits a block: it picks the
 * material from the block's sound type, picks the rule file for the bullet's ammo class (pistol / rifle / sniper /
 * hcal), then spawns the particles and plays the sounds that rule lists.
 */
public final class BallisticEffects {
    private record ParticleAction(String command, int count, double speed) {}
    private record SoundAction(ResourceLocation id, float volume, int range) {}
    private record Rule<T>(String stem, Set<ResourceLocation> ammo, List<T> actions) {}

    private static final Map<String, List<Rule<ParticleAction>>> PARTICLES = new HashMap<>();
    private static final Map<String, List<Rule<SoundAction>>> SOUNDS = new HashMap<>();
    private static boolean loaded;

    private BallisticEffects() {}

    public static boolean enabled() {
        String mode = CompatConfig.BALLISTIC_EFFECTS.get();
        if ("never".equals(mode)) return false;
        if ("always".equals(mode)) return true;
        return !HealthCheck.tweaksLoaded();
    }

    public static void onBlockHit(ServerLevel level, EntityKineticBullet bullet, BlockHitResult hit) {
        if (!enabled()) return;
        ensureLoaded();
        if (PARTICLES.isEmpty() && SOUNDS.isEmpty()) return;

        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return;
        ResourceLocation ammo = bullet.getAmmoId();
        Direction face = hit.getDirection();
        Vec3 at = hit.getLocation().add(face.getStepX() * 0.03, face.getStepY() * 0.03, face.getStepZ() * 0.03);

        String[] cat = classify(state);
        Rule<ParticleAction> pr = pick(PARTICLES.get(cat[0]), ammo);
        if (pr == null) pr = pick(PARTICLES.get("generic"), ammo);
        if (pr != null) {
            String stateString = BlockStateParser.serialize(state);
            for (ParticleAction a : pr.actions()) spawn(level, a, stateString, at);
        }

        Rule<SoundAction> sr = pick(SOUNDS.get(cat[1]), ammo);
        if (sr == null) sr = pick(SOUNDS.get("generic"), ammo);
        if (sr != null) {
            for (SoundAction a : sr.actions()) play(level, a, at);
        }
        Diagnostics.lastEffect = idPath(state) + " -> particles:" + cat[0] + ", sounds:" + cat[1];
    }

    // ---------------------------------------------------------------- playing

    private static void spawn(ServerLevel level, ParticleAction a, String stateString, Vec3 at) {
        ParticleOptions options;
        try {
            options = ParticleArgument.readParticle(new StringReader(a.command().replace("%s", stateString)),
                    BuiltInRegistries.PARTICLE_TYPE.asLookup());
        } catch (Exception bad) {
            return;
        }
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(at) > 128 * 128) continue;
            level.sendParticles(p, options, true, at.x, at.y, at.z, a.count(), 0, 0, 0, a.speed());
        }
        Diagnostics.effectParticles++;
    }

    private static void play(ServerLevel level, SoundAction a, Vec3 at) {
        SoundEvent event = SoundEvent.createFixedRangeEvent(a.id(), a.range());
        float pitch = 0.95f + level.random.nextFloat() * 0.1f;
        level.playSound(null, at.x, at.y, at.z, event, SoundSource.BLOCKS, a.volume(), pitch);
        Diagnostics.effectSounds++;
    }

    private static <T> Rule<T> pick(List<Rule<T>> rules, ResourceLocation ammo) {
        if (rules == null || rules.isEmpty()) return null;
        for (Rule<T> r : rules) if (r.ammo() != null && ammo != null && r.ammo().contains(ammo)) return r;
        for (Rule<T> r : rules) if (r.ammo() == null) return r;
        for (Rule<T> r : rules) if ("rifle".equals(r.stem())) return r;
        return rules.get(0);
    }

    // ---------------------------------------------------------------- materials

    private static boolean isMetal(SoundType t) {
        return t == SoundType.METAL || t == SoundType.NETHERITE_BLOCK || t == SoundType.COPPER || t == SoundType.ANVIL
                || t == SoundType.CHAIN || t == SoundType.LANTERN;
    }

    private static String idPath(BlockState s) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(s.getBlock());
        return id == null ? "" : id.getPath();
    }

    // ---------------------------------------------------------------- materials by block NAME (whole words)

    private static final Set<String> METAL = Set.of("iron", "metal", "steel", "bronze", "copper", "brass", "gold", "silver",
            "tin", "lead", "chrome", "pewter", "zinc", "aluminum", "aluminium", "titanium", "nickel", "tungsten", "platinum");
    private static final Set<String> THICK = Set.of("block", "plating", "plate", "plates", "beam", "girder", "solid",
            "thick", "heavy", "artillery", "vault", "safe", "armor", "anvil");
    private static final Set<String> SAND = Set.of("sand", "sandy", "quicksand", "sands");
    private static final Set<String> HAY = Set.of("hay", "thatch", "thatched", "straw", "reed", "reeds");
    private static final Set<String> FABRIC = Set.of("wool", "carpet", "cloth", "fabric", "tapestry", "banner", "canvas",
            "curtain", "curtains", "rug", "sail");
    private static final Set<String> FOLIAGE = Set.of("leaves", "leaf", "hedge", "bush", "fern", "flower", "flowers", "vine",
            "vines", "foliage", "shrub", "sapling", "saplings");
    private static final Set<String> SNOW = Set.of("snow", "snowy");
    private static final Set<String> GRAVEL = Set.of("gravel", "pebble", "pebbles");
    private static final Set<String> GROUND = Set.of("dirt", "mud", "grass", "soil", "podzol", "mycelium", "farmland",
            "moss", "path", "coarse");
    private static final Set<String> LOG = Set.of("log", "logs", "trunk", "stump");
    private static final Set<String> WOOD = Set.of("wood", "wooden", "plank", "planks", "timber", "oak", "spruce", "birch",
            "jungle", "acacia", "mangrove", "cherry", "bamboo", "crimson", "warped");
    private static final Set<String> STONE = Set.of("stone", "brick", "bricks", "cobble", "cobblestone", "marble", "granite",
            "slate", "concrete", "plaster", "stucco", "limestone", "mortar", "andesite", "diorite", "deepslate", "sandstone",
            "basalt", "tuff", "calcite", "terracotta", "cement", "rubble", "masonry", "tile", "tiles",
            "travertine", "ashlar", "flagstone", "paving");
    private static final Set<String> ICE = Set.of("ice");

    private static boolean any(Set<String> tokens, Set<String> words) {
        for (String t : tokens) if (words.contains(t)) return true;
        return false;
    }

    /**
     * Material from the block's registry name, matched on whole words so "sandstone" is not sand and "environment" is
     * not iron. Works for any mod's blocks, e.g. conquest:black_painted_metal_plating_slab or conquest:brown_sand.
     * Returns null when the name says nothing.
     */
    static String materialByName(String path, float hardness) {
        Set<String> tokens = new HashSet<>(List.of(path.split("[_/\\-]")));
        if (any(tokens, METAL)) return (any(tokens, THICK) || hardness >= 4.0f) ? "metal_thick" : "metal";
        if (any(tokens, SAND)) return "sand";
        if (any(tokens, HAY)) return "hay";
        if (any(tokens, FABRIC)) return "fabric";
        if (any(tokens, FOLIAGE)) return "foliage";
        if (any(tokens, SNOW)) return "snow";
        if (any(tokens, GRAVEL)) return "gravel";
        if (any(tokens, GROUND)) return "ground";
        if (any(tokens, LOG)) return "wood_log";
        if (any(tokens, WOOD)) return "wood";
        if (any(tokens, STONE)) return "stone";
        if (any(tokens, ICE)) return "ice";
        return null;
    }

    /** {particle folder, sound folder} for a block: the name decides first, the block's sound type is the fallback. */
    static String[] classify(BlockState s) {
        String path = idPath(s);
        String byName = materialByName(path, s.getBlock().defaultDestroyTime());
        if (byName == null) return new String[]{particleCategory(s), soundCategory(s)};

        Set<String> tokens = new HashSet<>(List.of(path.split("[_/\\-]")));
        String sound = switch (byName) {
            case "hay" -> "foliage";
            case "ground" -> tokens.contains("mud") ? "mud" : (tokens.contains("grass") || tokens.contains("moss")) ? "grass" : "dirt";
            case "stone" -> (tokens.contains("concrete") || tokens.contains("cement")) ? "concrete" : "stone";
            default -> byName;
        };
        String particle = "ice".equals(byName) ? "generic" : byName;
        return new String[]{particle, sound};
    }

    /** Folder name used by bullet_particles. */
    static String particleCategory(BlockState s) {
        SoundType t = s.getSoundType();
        String id = idPath(s);
        if (s.is(BlockTags.LEAVES) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS)) return "foliage";
        if (id.contains("hay")) return "hay";
        if (s.is(BlockTags.LOGS)) return "wood_log";
        if (t == SoundType.WOOD || t == SoundType.BAMBOO_WOOD || t == SoundType.CHERRY_WOOD || t == SoundType.NETHER_WOOD
                || t == SoundType.BAMBOO) return "wood";
        if (isMetal(t)) return s.getBlock().defaultDestroyTime() >= 4.0f ? "metal_thick" : "metal";
        if (t == SoundType.SAND || t == SoundType.SUSPICIOUS_SAND) return "sand";
        if (t == SoundType.SNOW || t == SoundType.POWDER_SNOW) return "snow";
        if (t == SoundType.WOOL) return "fabric";
        if (s.is(BlockTags.DIRT) || t == SoundType.GRASS || t == SoundType.ROOTED_DIRT || t == SoundType.MUD
                || t == SoundType.MOSS) return "ground";
        if (t == SoundType.GRAVEL) return "gravel";
        if (t == SoundType.STONE || t == SoundType.DEEPSLATE || t == SoundType.DEEPSLATE_BRICKS || t == SoundType.TUFF
                || t == SoundType.CALCITE || t == SoundType.BASALT || t == SoundType.NETHER_BRICKS
                || t == SoundType.BONE_BLOCK || t == SoundType.POLISHED_DEEPSLATE || t == SoundType.DEEPSLATE_TILES
                || t == SoundType.NETHERRACK || t == SoundType.AMETHYST) return "stone";
        return "generic";
    }

    /** Folder name used by bullet_sounds/blocks. */
    static String soundCategory(BlockState s) {
        SoundType t = s.getSoundType();
        String id = idPath(s);
        if (s.is(BlockTags.LEAVES) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS)) return "foliage";
        if (s.is(BlockTags.ICE)) return "ice";
        if (s.is(BlockTags.LOGS)) return "wood_log";
        if (t == SoundType.WOOD || t == SoundType.BAMBOO_WOOD || t == SoundType.CHERRY_WOOD || t == SoundType.NETHER_WOOD
                || t == SoundType.BAMBOO) return "wood";
        if (isMetal(t)) return s.getBlock().defaultDestroyTime() >= 4.0f ? "metal_thick" : "metal";
        if (t == SoundType.SAND || t == SoundType.SUSPICIOUS_SAND) return "sand";
        if (t == SoundType.SNOW || t == SoundType.POWDER_SNOW) return "snow";
        if (t == SoundType.WOOL) return "fabric";
        if (t == SoundType.MUD) return "mud";
        if (t == SoundType.GRASS || t == SoundType.MOSS) return "grass";
        if (s.is(BlockTags.DIRT) || t == SoundType.ROOTED_DIRT) return "dirt";
        if (t == SoundType.GRAVEL) return "gravel";
        if (id.contains("concrete")) return "concrete";
        if (t == SoundType.STONE || t == SoundType.DEEPSLATE || t == SoundType.DEEPSLATE_BRICKS || t == SoundType.TUFF
                || t == SoundType.CALCITE || t == SoundType.BASALT || t == SoundType.NETHER_BRICKS
                || t == SoundType.BONE_BLOCK || t == SoundType.POLISHED_DEEPSLATE || t == SoundType.DEEPSLATE_TILES
                || t == SoundType.NETHERRACK || t == SoundType.AMETHYST) return "stone";
        return "generic";
    }

    // ---------------------------------------------------------------- loading

    private static synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        try {
            IModFileInfo info = ModList.get().getModFileById("immersive_ballistic");
            if (info == null) {
                Diagnostics.effectsStatus = "Immersive Ballistic not loaded";
                return;
            }
            Path root = info.getFile().findResource("immersive_ballistic", "data", "tacztweaks");
            loadTree(root.resolve("bullet_particles"), true);
            loadTree(root.resolve("bullet_sounds").resolve("blocks"), false);
            Diagnostics.effectsStatus = PARTICLES.values().stream().mapToInt(List::size).sum() + " particle rules, "
                    + SOUNDS.values().stream().mapToInt(List::size).sum() + " sound rules loaded";
        } catch (Exception e) {
            Diagnostics.effectsStatus = "failed to load: " + e;
            GlassBreakCompat.LOGGER.warn("[glassbreakcompat] could not load Immersive Ballistic rules", e);
        }
        GlassBreakCompat.LOGGER.info("[glassbreakcompat] ballistic effects: {}", Diagnostics.effectsStatus);
    }

    @SuppressWarnings("unchecked")
    private static void loadTree(Path dir, boolean particles) throws IOException {
        if (!Files.isDirectory(dir)) return;
        try (Stream<Path> files = Files.walk(dir)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".json") || name.startsWith("_")) continue;

                Path rel = dir.relativize(file);
                String stem = name.substring(0, name.length() - 5);
                String category = rel.getNameCount() > 1 ? rel.getName(0).toString() : stem;

                JsonObject o;
                try {
                    String text = Files.readString(file, StandardCharsets.UTF_8);
                    if (!text.isEmpty() && text.charAt(0) == '\uFEFF') text = text.substring(1);
                    JsonElement root = JsonParser.parseString(text);
                    if (!root.isJsonObject()) continue;
                    o = root.getAsJsonObject();
                } catch (Exception bad) {
                    continue;
                }

                Set<ResourceLocation> ammo = null;
                if (o.has("target") && o.get("target").isJsonObject() && o.getAsJsonObject("target").has("values")) {
                    ammo = new HashSet<>();
                    for (JsonElement v : o.getAsJsonObject("target").getAsJsonArray("values")) {
                        ResourceLocation id = ResourceLocation.tryParse(v.getAsString());
                        if (id != null) ammo.add(id);
                    }
                }

                List<JsonObject> hits = new ArrayList<>();
                JsonElement hit = o.get("hit");
                if (hit != null && hit.isJsonObject()) hits.add(hit.getAsJsonObject());
                else if (hit != null && hit.isJsonArray()) for (JsonElement e : (JsonArray) hit) if (e.isJsonObject()) hits.add(e.getAsJsonObject());
                if (hits.isEmpty()) continue;

                if (particles) {
                    List<ParticleAction> acts = new ArrayList<>();
                    for (JsonObject h : hits) {
                        if (!h.has("particle")) continue;
                        acts.add(new ParticleAction(h.get("particle").getAsString(),
                                h.has("count") ? h.get("count").getAsInt() : 1,
                                h.has("speed") ? h.get("speed").getAsDouble() : 0.0));
                    }
                    if (!acts.isEmpty()) PARTICLES.computeIfAbsent(category, c -> new ArrayList<>()).add(new Rule<>(stem, ammo, acts));
                } else {
                    List<SoundAction> acts = new ArrayList<>();
                    for (JsonObject h : hits) {
                        if (!h.has("sound")) continue;
                        ResourceLocation id = ResourceLocation.tryParse(h.get("sound").getAsString());
                        if (id == null) continue;
                        acts.add(new SoundAction(id, h.has("volume") ? h.get("volume").getAsFloat() : 1.0f,
                                h.has("range") ? h.get("range").getAsInt() : 16));
                    }
                    if (!acts.isEmpty()) SOUNDS.computeIfAbsent(category, c -> new ArrayList<>()).add(new Rule<>(stem, ammo, acts));
                }
            }
        }
    }
}
