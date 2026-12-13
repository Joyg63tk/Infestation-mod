package com.joyg63tk.jginfest.entity;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/** A mob that belongs to a hive: the hive whose core is at {@link #hiveCore()}. */
public interface HiveBound {
    /** The core of the mob's hive, or null for a mob with no hive (from a spawn egg, or its hive was destroyed). */
    @Nullable
    BlockPos hiveCore();
}
