package com.joyg63tk.jginfest.siege;

import dev.ryanhcode.sable.companion.SableCompanion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The mod's only contact with Sable, the physics library behind Create Aeronautics airships and vehicles, through
 * Sable Companion (bundled in our jar). With Sable installed, a vehicle's blocks live in real chunks of the same
 * level, far away in a "plot"; the vehicle is drawn and collides where it flies. Without Sable, Companion's default
 * implementation answers "no vehicle" to everything, so callers need no special cases.
 * <p>
 * Sable already makes block raycasts, explosions and mob pathfinding take vehicles into account, so a raycast that
 * hits a vehicle returns the block's plot position: {@code getBlockState} and {@code destroyBlock} work on it as is.
 */
public final class SableCompat {
    private SableCompat() {}

    private static SableCompanion api() {
        return SableCompanion.INSTANCE;
    }

    /** True if the block at this (plot) position belongs to a Sable vehicle. */
    public static boolean isVehicleBlock(Level level, BlockPos pos) {
        return api().getContaining(level, pos) != null;
    }

    /** True if the entity stands on, rides in or is carried by a Sable vehicle. */
    public static boolean isOnVehicle(Entity entity) {
        return api().getTrackingOrVehicleSubLevel(entity) != null;
    }

    /** Where a point inside a vehicle's plot is in the world right now; points outside any plot come back unchanged. */
    public static Vec3 toWorld(Level level, Vec3 pos) {
        return api().projectOutOfSubLevel(level, (Position) pos);
    }
}
