package com.joyg63tk.jginfest.hive.plan;

/**
 * A connection point on a room's box face, at the room's floor level. (nx, nz) is the outward face normal.
 */
public record Door(int x, int y, int z, int nx, int nz) {
}
