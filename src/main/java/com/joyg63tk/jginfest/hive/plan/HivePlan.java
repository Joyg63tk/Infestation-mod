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

    /**
     * The room holding the hive core: always room 0, on the lowest floor. In hives planned before the queen
     * got her own chamber, this is the queen chamber itself.
     */
    public PlannedRoom coreRoom() {
        return rooms.get(0);
    }

    /** Index of the queen chamber, or -1 if the planner found no room for it. */
    public int queenIndex() {
        for (PlannedRoom r : rooms) if (r.type == RoomType.QUEEN_CHAMBER) return r.id;
        return -1;
    }

    /** The queen chamber, or the core room if there is none. */
    public PlannedRoom queen() {
        int q = queenIndex();
        return rooms.get(q < 0 ? 0 : q);
    }

    /** Position of the hive core block: centre of the core room, on top of the one-block dais. */
    public int[] corePos() {
        PlannedRoom c = coreRoom();
        return new int[]{c.cx, c.floorY + 1, c.cz};
    }

    public int roomCount(int tier) {
        int n = 0;
        for (PlannedRoom r : rooms) if (r.tier <= tier) n++;
        return n;
    }
}
