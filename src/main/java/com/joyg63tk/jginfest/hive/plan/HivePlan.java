package com.joyg63tk.jginfest.hive.plan;

import java.util.ArrayList;
import java.util.List;

/**
 * The full layout of a hive up to tier 4. Every room and tunnel carries the tier at which it gets built, so
 * a hive that starts small only builds part of the plan and the rest is placed as it grows.
 * Room 0 is always the queen chamber, centred on the hive core.
 */
public final class HivePlan {
    public final long seed;
    public final int originX, originY, originZ;
    public final List<PlannedRoom> rooms = new ArrayList<>();
    public final List<PlannedTunnel> tunnels = new ArrayList<>();
    /** Rooms the planner wanted but could not fit. Only used for debugging and the preview tool. */
    public int skippedRooms;

    public HivePlan(long seed, int originX, int originY, int originZ) {
        this.seed = seed;
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
    }

    public PlannedRoom queen() {
        return rooms.get(0);
    }

    /** Position of the hive core block: centre of the queen chamber, on top of the one-block dais. */
    public int[] corePos() {
        PlannedRoom q = queen();
        return new int[]{q.cx, q.floorY + 1, q.cz};
    }

    public int roomCount(int tier) {
        int n = 0;
        for (PlannedRoom r : rooms) if (r.tier <= tier) n++;
        return n;
    }
}
