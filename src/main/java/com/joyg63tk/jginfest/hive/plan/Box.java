package com.joyg63tk.jginfest.hive.plan;

/**
 * An inclusive integer box. Pure Java (no Minecraft classes) so the planner can be tested and previewed
 * outside the game.
 */
public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
    public static Box of(int x0, int y0, int z0, int x1, int y1, int z1) {
        return new Box(Math.min(x0, x1), Math.min(y0, y1), Math.min(z0, z1),
                Math.max(x0, x1), Math.max(y0, y1), Math.max(z0, z1));
    }

    public boolean intersects(Box o) {
        return maxX >= o.minX && minX <= o.maxX && maxY >= o.minY && minY <= o.maxY && maxZ >= o.minZ && minZ <= o.maxZ;
    }

    public Box inflate(int by) {
        return new Box(minX - by, minY - by, minZ - by, maxX + by, maxY + by, maxZ + by);
    }

    public Box encapsulate(Box o) {
        return new Box(Math.min(minX, o.minX), Math.min(minY, o.minY), Math.min(minZ, o.minZ),
                Math.max(maxX, o.maxX), Math.max(maxY, o.maxY), Math.max(maxZ, o.maxZ));
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    public int[] toArray() {
        return new int[]{minX, minY, minZ, maxX, maxY, maxZ};
    }

    public static Box fromArray(int[] a) {
        return new Box(a[0], a[1], a[2], a[3], a[4], a[5]);
    }
}
