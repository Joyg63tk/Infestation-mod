package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.hive.HiveWorkers;
import net.minecraft.core.BlockPos;

/**
 * A mob that is part of a hive's population: the hive counts it, hatches it while awake and takes it back
 * "inside" while asleep or unloaded. Workers and soldiers are dwellers; the queen is not (she is hatched once).
 */
public interface HiveDweller extends HiveBound {
    /** Which population count of its hive this mob belongs to. */
    HiveWorkers.Kind kind();

    /** Makes this mob one of the hive's; called by the core when it hatches it. */
    void bindToHive(BlockPos core);

    /**
     * Makes this wild arthropod one of the hive's without counting it: a hive claims a wild arthropod that spawns
     * in its territory. A claimed mob belongs to the hive (killing it discovers the hive, hurting it angers the
     * hive, soldiers guard it) but stays out of the hive's population counts, so its death costs the hive nothing
     * and the queen never replaces it. It despawns like any wild mob, and stays out when its hive sleeps.
     */
    void claimForHive(BlockPos core);

    /** True if a hive claimed this mob as a wild arthropod (see {@link #claimForHive}). */
    boolean isClaimed();
}
