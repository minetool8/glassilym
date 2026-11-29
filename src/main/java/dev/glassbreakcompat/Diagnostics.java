package dev.glassbreakcompat;

/** Counters shown by /glassbreakcompat check, so it is visible what actually happens in game. */
public final class Diagnostics {
    public static int gunHitEvents;
    public static String lastGunHitBlock = "none yet";
    public static int glassProcedural;
    public static int glassProceduralAccepted;
    public static int glassNormalBreaks;
    public static String lastEffect = "none yet";
    public static int effectParticles;
    public static int effectSounds;
    public static String effectsStatus = "not loaded yet";
    public static int blockedDestroys;
    public static String lastBlockedBlock = "none yet";

    private Diagnostics() {}
}
