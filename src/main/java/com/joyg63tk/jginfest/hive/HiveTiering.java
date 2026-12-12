package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.InfestationConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** Decides whether a hive may generate at a spot, and which tier it starts at. */
public final class HiveTiering {
    private HiveTiering() {}

    /**
     * @return the starting tier (1 to 4), or 0 if no hive may generate here (too close to spawn)
     */
    public static int rollTier(RandomSource random, int x, int z) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ServerLevel overworld = server == null ? null : server.overworld();
        BlockPos spawn = overworld == null ? BlockPos.ZERO : overworld.getSharedSpawnPos();
        // Measure from both the world spawn and the origin: while a new world is still picking its spawn,
        // the spawn position is not final yet and sits near 0, 0.
        double dist = Math.min(Math.hypot(x - spawn.getX(), z - spawn.getZ()), Math.hypot(x, z));
        int radius = InfestationConfig.SPAWN_PROTECTION_RADIUS.get();
        if (dist < radius) return 0;
        long days = overworld == null ? 0 : overworld.getDayTime() / 24000L;
        double score = (dist - radius) / InfestationConfig.TIER_DISTANCE_STEP.get()
                + days / (double) InfestationConfig.TIER_DAY_STEP.get();
        int maxTier = dist < InfestationConfig.NEAR_SPAWN_RADIUS.get() ? InfestationConfig.NEAR_SPAWN_MAX_TIER.get() : 4;
        double base = InfestationConfig.HIGHER_TIER_CHANCE.get();
        int tier = 1;
        for (int t = 2; t <= maxTier; t++) {
            double chance = Math.min(0.85, base + 0.2 * Math.max(0, score - (t - 2)));
            if (random.nextDouble() < chance) tier = t;
            else break;
        }
        return tier;
    }

    /**
     * Whether a tier 4 hive at this core position rises to tier 5 and raises an End city over its walls. Fixed
     * per position, so a natural tier 4 hive and one that grew to tier 4 get the same answer every time.
     */
    public static boolean ascends(BlockPos core) {
        long h = core.asLong() * 0x9E3779B97F4A7C15L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        double roll = (h >>> 11) * 0x1.0p-53;
        return roll < InfestationConfig.TIER5_CHANCE.get();
    }
}
