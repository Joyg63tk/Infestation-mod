package com.joyg63tk.jginfest.entity.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Walks a mob along a list of waypoints (from {@link com.joyg63tk.jginfest.hive.HiveRoutes}), pathfinding only
 * to the next one, so long walks through a hive stay cheap. A waypoint the mob can't get closer to is skipped;
 * if it is stuck for good and no player is close enough to see, it hops to the next waypoint.
 */
public final class RouteWalker {
    /** How close counts as having reached a waypoint, horizontally and vertically. */
    private static final double REACH_XZ = 1.8, REACH_Y = 2.5;
    private static final int CHECK_EVERY = 40;
    private static final int STUCK_CHECKS = 3;
    /** No hopping while a player is this close. */
    private static final double HOP_PLAYER_RANGE = 24;

    private final PathfinderMob mob;
    private final List<BlockPos> points = new ArrayList<>();
    private int index;
    private int ticks;
    private int stuckChecks;
    private Vec3 lastCheck = Vec3.ZERO;
    private boolean repath;

    public RouteWalker(PathfinderMob mob) {
        this.mob = mob;
    }

    public void set(List<BlockPos> route) {
        points.clear();
        points.addAll(route);
        index = 0;
        ticks = 0;
        stuckChecks = 0;
        lastCheck = mob.position();
        repath = true;
    }

    public void clear() {
        points.clear();
        index = 0;
    }

    public boolean isEmpty() {
        return points.isEmpty();
    }

    /** True once the last waypoint has been reached (or skipped). */
    public boolean arrived() {
        return index >= points.size();
    }

    /**
     * Moves on along the route.
     *
     * @return true once the last waypoint is reached
     */
    public boolean tick(double speed) {
        if (arrived()) return true;
        BlockPos wp = points.get(index);
        double dx = wp.getX() + 0.5 - mob.getX(), dz = wp.getZ() + 0.5 - mob.getZ(), dy = wp.getY() - mob.getY();
        if (dx * dx + dz * dz < REACH_XZ * REACH_XZ && Math.abs(dy) < REACH_Y) {
            next();
            return arrived();
        }
        if (repath || mob.getNavigation().isDone() || ticks % 60 == 0) {
            mob.getNavigation().moveTo(wp.getX() + 0.5, wp.getY(), wp.getZ() + 0.5, speed);
            repath = false;
        }
        if (++ticks % CHECK_EVERY == 0) {
            if (mob.position().distanceToSqr(lastCheck) < 0.5) stuckChecks++;
            else stuckChecks = 0;
            lastCheck = mob.position();
            if (stuckChecks >= STUCK_CHECKS) unstick(wp);
        }
        return arrived();
    }

    private void next() {
        index++;
        stuckChecks = 0;
        repath = true;
    }

    /** Stuck at a waypoint: hop to it if nobody is watching, otherwise give up on it and head for the next. */
    private void unstick(BlockPos wp) {
        if (mob.level().getNearestPlayer(mob, HOP_PLAYER_RANGE) == null) {
            mob.getNavigation().stop();
            mob.teleportTo(wp.getX() + 0.5, wp.getY(), wp.getZ() + 0.5);
            if (!mob.level().noCollision(mob)) mob.teleportTo(lastCheck.x, lastCheck.y, lastCheck.z);
        }
        next();
    }
}
