package com.joyg63tk.jginfest.hive.plan;

/**
 * A tunnel from a door of room A to a door of room B, or, for an entrance, from a door of room A up to the
 * surface (roomB = -1), or a switchback ramp between two floors. The path is: door A, a short straight stub, a curve through the control point, a stub,
 * door B. At each room end the tunnel also cuts a short corridor inward through the room's shell.
 */
public final class PlannedTunnel {
    public final int id;
    public final int tier;
    public final long seed;
    public final int roomA, roomB;
    public final Door doorA, doorB;
    public final int ctrlX, ctrlY, ctrlZ;
    public final int width, height;
    public final boolean entrance;
    /**
     * A switchback joins two floors: from door A a ramp runs out along the face's normal to a flat landing
     * (centred on the control point, at the control point's height), turns, and a second ramp runs back to
     * door B. Both doors face the same way and are offset sideways, so room B sits under (or over) room A.
     */
    public final boolean switchback;
    /** For entrances: radius of the resin mound and of the hive resin patch around the opening. */
    public final int moundRadius, resinRadius;
    public final Box box;

    public PlannedTunnel(int id, int tier, long seed, int roomA, int roomB, Door doorA, Door doorB,
                         int ctrlX, int ctrlY, int ctrlZ, int width, int height, boolean entrance, boolean switchback,
                         int moundRadius, int resinRadius, Box box) {
        this.id = id;
        this.tier = tier;
        this.seed = seed;
        this.roomA = roomA;
        this.roomB = roomB;
        this.doorA = doorA;
        this.doorB = doorB;
        this.ctrlX = ctrlX;
        this.ctrlY = ctrlY;
        this.ctrlZ = ctrlZ;
        this.width = width;
        this.height = height;
        this.entrance = entrance;
        this.switchback = switchback;
        this.moundRadius = moundRadius;
        this.resinRadius = resinRadius;
        this.box = box;
    }
}
