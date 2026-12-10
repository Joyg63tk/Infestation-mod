package com.joyg63tk.jginfest.hive.plan;

/**
 * Inputs for {@link HivePlanner}. Arrays are indexed by tier - 1.
 *
 * @param sizeMultiplier  scales room counts and reach (config: 0.5 to 5)
 * @param roomMin         minimum room count per tier, queen included
 * @param roomMax         maximum room count per tier, queen included
 * @param reach           how far room centres may be from the core, per tier, in blocks
 * @param entrances       number of surface entrances per tier
 * @param minCover        blocks of ground that must stay above every room
 * @param minY            lowest y a room floor may sit at
 * @param surface         returns the y of the top solid block of a column (ignoring water)
 * @param waterSurface    returns the y of the top block of a column counting water; an entrance is only
 *                        opened where this equals {@code surface}, so hives do not flood
 */
public record PlannerSettings(double sizeMultiplier, int[] roomMin, int[] roomMax, int[] reach, int[] entrances,
                              int minCover, int minY, HeightSampler surface,
                              HeightSampler waterSurface) {

    @FunctionalInterface
    public interface HeightSampler {
        int topSolidY(int x, int z);
    }

    public static PlannerSettings defaults(double multiplier, int minY, HeightSampler surface) {
        return new PlannerSettings(multiplier,
                new int[]{8, 15, 25, 35},
                new int[]{12, 22, 35, 45},
                new int[]{56, 80, 112, 144},
                new int[]{1, 2, 3, 4},
                6, minY, surface, surface);
    }
}
