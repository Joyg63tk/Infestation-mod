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
}
