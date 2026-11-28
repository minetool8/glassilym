package dev.glassbreakcompat;

import net.minecraft.world.level.Level;

/**
 * True while a TACZ bullet is being processed on the server (its whole onBulletTick, which includes the block hit
 * and every mod's reaction to it). Block destruction requested in that window is refused unless this mod asks
 * for it ({@link #withBypass}), so no other mod or TACZ's own rules can break blocks by gunfire.
 * The window also expires after the game tick it was opened in, in case an error skips the closing call.
 */
public final class BulletContext {
    private static boolean open;
    private static long stamp;
    private static boolean bypass;

    private BulletContext() {}

    public static void begin(Level level) {
        open = true;
        stamp = level.getGameTime();
    }

    public static void end() {
        open = false;
    }

    public static boolean blocksDestruction(Level level) {
        return open && !bypass && !level.isClientSide && stamp == level.getGameTime();
    }

    public static void noteBlocked(Level level, net.minecraft.core.BlockPos pos) {
        Diagnostics.blockedDestroys++;
        Diagnostics.lastBlockedBlock = level.getBlockState(pos).getBlock().getDescriptionId() + " at " + pos.toShortString();
    }

    public static void withBypass(Runnable action) {
        boolean previous = bypass;
        bypass = true;
        try {
            action.run();
        } finally {
            bypass = previous;
        }
    }
}
