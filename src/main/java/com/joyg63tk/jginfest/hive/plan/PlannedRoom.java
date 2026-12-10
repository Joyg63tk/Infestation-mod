package com.joyg63tk.jginfest.hive.plan;

import java.util.ArrayList;
import java.util.List;

/**
 * One room in a hive plan. The box includes the shell. The interior floor is at {@link #floorY}.
 * innerWidth/innerDepth/innerHeight are the planned (largest) interior size; the queen chamber is built
 * smaller at lower tiers inside the space the plan reserved for it.
 */
public final class PlannedRoom {
    public final int id;
    public final RoomType type;
    public final int tier;
    public final long seed;
    public final Box box;
    public final int cx, cz, floorY;
    public final int innerWidth, innerHeight, innerDepth;
    public final List<Door> doors = new ArrayList<>();
    /** Faces in use: 0 north (-z), 1 south (+z), 2 west (-x), 3 east (+x). */
    public final boolean[] usedFaces = new boolean[4];

    public PlannedRoom(int id, RoomType type, int tier, long seed, int cx, int floorY, int cz,
                       int innerWidth, int innerHeight, int innerDepth) {
        this.id = id;
        this.type = type;
        this.tier = tier;
        this.seed = seed;
        this.cx = cx;
        this.cz = cz;
        this.floorY = floorY;
        this.innerWidth = innerWidth;
        this.innerHeight = innerHeight;
        this.innerDepth = innerDepth;
        int hw = (innerWidth - 1) / 2 + RoomType.SHELL;
        int hd = (innerDepth - 1) / 2 + RoomType.SHELL;
        this.box = new Box(cx - hw, floorY - RoomType.SHELL, cz - hd,
                cx + hw, floorY + innerHeight - 1 + RoomType.SHELL, cz + hd);
    }

    public static int[] faceNormal(int face) {
        return switch (face) {
            case 0 -> new int[]{0, -1};
            case 1 -> new int[]{0, 1};
            case 2 -> new int[]{-1, 0};
            default -> new int[]{1, 0};
        };
    }

    public static int faceOf(int nx, int nz) {
        if (nz < 0) return 0;
        if (nz > 0) return 1;
        if (nx < 0) return 2;
        return 3;
    }

    public static int opposite(int face) {
        return face ^ 1;
    }
}
