package com.joyg63tk.jginfest.hive.plan;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Voxel shapes for rooms and tunnels. Pure Java and fully deterministic: the same plan always gives the same
 * blocks, which matters because world generation builds each room one chunk at a time.
 * Positions are packed into longs with the same bit layout as Minecraft's BlockPos.asLong.
 */
public final class HiveGeometry {
    private HiveGeometry() {}

    public static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    public static int x(long p) {
        return (int) (p >> 38);
    }

    public static int y(long p) {
        return (int) (p << 52 >> 52);
    }

    public static int z(long p) {
        return (int) (p << 26 >> 38);
    }

    /** A stable pseudo-random number in [0, 1) for a position, independent of iteration order. */
    public static double hash01(long seed, int x, int y, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h = h ^ (h >>> 31);
        return (h >>> 11) * 0x1.0p-53;
    }

    // ---------------------------------------------------------------- rooms

    /** The air inside a room, plus the interior height of each floor column. */
    public static final class RoomShape {
        public final PlannedRoom room;
        public final int width, height, depth;
        public final double rx, rz;
        public final LinkedHashSet<Long> interior = new LinkedHashSet<>();
        /** Floor columns in a stable order, as {x, z, interiorHeight, q*1000} where q is 0 at the centre and 1 at the wall. */
        public final List<int[]> columns = new ArrayList<>();

        RoomShape(PlannedRoom room, int width, int height, int depth) {
            this.room = room;
            this.width = width;
            this.height = height;
            this.depth = depth;
            this.rx = width / 2.0;
            this.rz = depth / 2.0;
        }

        public boolean isInterior(int x, int y, int z) {
            return interior.contains(pack(x, y, z));
        }
    }

    /** Builds the dome-shaped interior of a room. The queen chamber uses its size for the given tier. */
    public static RoomShape roomShape(PlannedRoom room, int tier) {
        int w = room.type == RoomType.QUEEN_CHAMBER ? room.type.widthAt(tier) : room.innerWidth;
        int h = room.type == RoomType.QUEEN_CHAMBER ? room.type.heightAt(tier) : room.innerHeight;
        int d = room.type == RoomType.QUEEN_CHAMBER ? room.type.widthAt(tier) : room.innerDepth;
        w = Math.min(w, room.innerWidth);
        d = Math.min(d, room.innerDepth);
        h = Math.min(h, room.innerHeight);
        RoomShape shape = new RoomShape(room, w, h, d);
        Random rnd = new Random(room.seed);
        double p1 = rnd.nextDouble() * Math.PI * 2, p2 = rnd.nextDouble() * Math.PI * 2;
        int hw = w / 2, hd = d / 2;
        for (int dx = -hw; dx <= hw; dx++) {
            for (int dz = -hd; dz <= hd; dz++) {
                double theta = Math.atan2(dz, dx);
                double wob = 0.88 + 0.03 * (1 + Math.sin(3 * theta + p1)) + 0.03 * (1 + Math.sin(5 * theta + p2));
                double q = Math.sqrt((dx / shape.rx) * (dx / shape.rx) + (dz / shape.rz) * (dz / shape.rz)) / wob;
                if (q > 1.0) continue;
                int colH = Math.max(3, (int) Math.round(h * (0.4 + 0.6 * Math.sqrt(1 - q * q))));
                int x = room.cx + dx, z = room.cz + dz;
                for (int y = room.floorY; y < room.floorY + colH; y++) shape.interior.add(pack(x, y, z));
                shape.columns.add(new int[]{x, z, colH, (int) Math.round(q * 1000)});
            }
        }
        return shape;
    }

    /** How far a tunnel must cut inward from a room's door to reach its interior, for an interior of this width. */
    public static int corridorDepth(int boxWidth, int innerWidth) {
        double half = (boxWidth - 1) / 2.0;
        double r = innerWidth / 2.0;
        return (int) Math.ceil(half - r + 0.12 * r) + 2;
    }

    /** Corridor depth for one end of a tunnel, taking the queen chamber's current size into account. */
    public static int corridorDepth(PlannedRoom room, Door door, int tier) {
        boolean alongX = door.nx() != 0;
        int boxW = alongX ? room.box.maxX() - room.box.minX() + 1 : room.box.maxZ() - room.box.minZ() + 1;
        int inner;
        if (room.type == RoomType.QUEEN_CHAMBER) inner = Math.min(room.type.widthAt(tier), room.innerWidth);
        else inner = alongX ? room.innerWidth : room.innerDepth;
        return corridorDepth(boxW, inner);
    }

    /** The 6-connected layer of positions just outside a set: watertight for liquids and walking mobs. */
    public static LinkedHashSet<Long> shell(Set<Long> inside) {
        LinkedHashSet<Long> out = new LinkedHashSet<>();
        for (long p : inside) {
            int x = x(p), y = y(p), z = z(p);
            addIfOutside(out, inside, x + 1, y, z);
            addIfOutside(out, inside, x - 1, y, z);
            addIfOutside(out, inside, x, y + 1, z);
            addIfOutside(out, inside, x, y - 1, z);
            addIfOutside(out, inside, x, y, z + 1);
            addIfOutside(out, inside, x, y, z - 1);
        }
        return out;
    }

    private static void addIfOutside(Set<Long> out, Set<Long> inside, int x, int y, int z) {
        long p = pack(x, y, z);
        if (!inside.contains(p)) out.add(p);
    }

    // ---------------------------------------------------------------- tunnels

    /** Path samples and carved air of a tunnel. */
    public static final class TunnelShape {
        /** Floor-centre samples in block-centre coordinates: {x, y, z, isMainPart (1) or corridor (0)}. */
        public final List<double[]> samples = new ArrayList<>();
        public final LinkedHashSet<Long> tube = new LinkedHashSet<>();
        /** Tube positions outside the rooms, where cobwebs may go. */
        public final Set<Long> mainPart = new HashSet<>();
    }

    /**
     * The tunnel's centre line between its doors only (no corridors into rooms). Used by the planner to keep
     * tunnels out of other rooms.
     */
    public static List<double[]> mainPath(PlannedTunnel t) {
        List<double[]> pts = new ArrayList<>();
        Door a = t.doorA, b = t.doorB;
        if (t.shaft) {
            double wx = t.ctrlX + 0.5, wz = t.ctrlZ + 0.5;
            line(pts, a.x() + 0.5, a.y(), a.z() + 0.5, wx, a.y(), wz);
            line(pts, wx, a.y(), wz, wx, b.y(), wz);
            line(pts, wx, b.y(), wz, b.x() + 0.5, b.y(), b.z() + 0.5);
            return pts;
        }
        double ax = a.x() + 0.5, ay = a.y(), az = a.z() + 0.5;
        double bx = b.x() + 0.5, by = b.y(), bz = b.z() + 0.5;
        double sax = ax + a.nx() * 2, saz = az + a.nz() * 2;
        double sbx = bx + b.nx() * 2, sbz = bz + b.nz() * 2;
        if (t.entrance) {
            // The surface end has no stub: door B's normal is the direction the ramp leaves in.
            sbx = bx - b.nx() * 2;
            sbz = bz - b.nz() * 2;
        }
        line(pts, ax, ay, az, sax, ay, saz);
        double cx = t.ctrlX + 0.5, cy = t.ctrlY, cz = t.ctrlZ + 0.5;
        double len = Math.hypot(sbx - sax, sbz - saz) + Math.abs(by - ay);
        int n = Math.max(2, (int) Math.ceil(len * 2.5));
        for (int i = 0; i <= n; i++) {
            double s = i / (double) n, u = 1 - s;
            pts.add(new double[]{
                    u * u * sax + 2 * u * s * cx + s * s * sbx,
                    u * u * ay + 2 * u * s * cy + s * s * by,
                    u * u * saz + 2 * u * s * cz + s * s * sbz});
        }
        line(pts, sbx, by, sbz, bx, by, bz);
        return pts;
    }

    private static void line(List<double[]> pts, double x0, double y0, double z0, double x1, double y1, double z1) {
        double len = Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0));
        int n = Math.max(1, (int) Math.ceil(len * 2.5));
        for (int i = 0; i <= n; i++) {
            double s = i / (double) n;
            pts.add(new double[]{x0 + (x1 - x0) * s, y0 + (y1 - y0) * s, z0 + (z1 - z0) * s});
        }
    }

    /**
     * Full tunnel shape: inward corridor at A, the main path, inward corridor at B (or, for an entrance, a
     * short run out of the ground so the opening is not walled in by the mound).
     */
    public static TunnelShape tunnelShape(PlannedTunnel t, int depthA, int depthB) {
        TunnelShape shape = new TunnelShape();
        Door a = t.doorA, b = t.doorB;
        List<double[]> corridorA = new ArrayList<>();
        line(corridorA, a.x() + 0.5 - a.nx() * depthA, a.y(), a.z() + 0.5 - a.nz() * depthA, a.x() + 0.5, a.y(), a.z() + 0.5);
        List<double[]> corridorB = new ArrayList<>();
        if (t.entrance) {
            int ext = t.moundRadius + 2;
            line(corridorB, b.x() + 0.5, b.y(), b.z() + 0.5, b.x() + 0.5 + b.nx() * ext, b.y(), b.z() + 0.5 + b.nz() * ext);
        } else {
            line(corridorB, b.x() + 0.5, b.y(), b.z() + 0.5, b.x() + 0.5 - b.nx() * depthB, b.y(), b.z() + 0.5 - b.nz() * depthB);
        }
        for (double[] p : corridorA) addSample(shape, p, false, t);
        for (double[] p : mainPath(t)) addSample(shape, p, true, t);
        for (double[] p : corridorB) addSample(shape, p, t.entrance, t);
        if (t.shaft) addShaftWell(shape, t);
        return shape;
    }

    /** Radius of a shaft's well. */
    public static final double SHAFT_RADIUS = 3.5;

    /**
     * Carves the round well of a shaft and leaves a spiral stair standing against its wall: a ledge ring just
     * under the upper door, then one step down every 45 degrees. The open middle is a drop straight down.
     */
    private static void addShaftWell(TunnelShape shape, PlannedTunnel t) {
        double wx = t.ctrlX + 0.5, wz = t.ctrlZ + 0.5, r = SHAFT_RADIUS;
        Door upper = t.doorA.y() >= t.doorB.y() ? t.doorA : t.doorB;
        int top = Math.max(t.doorA.y(), t.doorB.y()), bottom = Math.min(t.doorA.y(), t.doorB.y());
        int x0 = (int) Math.floor(wx - r), x1 = (int) Math.floor(wx + r);
        int z0 = (int) Math.floor(wz - r), z1 = (int) Math.floor(wz + r);
        for (int y = bottom; y < top + t.height; y++) {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    double dx = x + 0.5 - wx, dz = z + 0.5 - wz;
                    if (dx * dx + dz * dz > r * r) continue;
                    long key = pack(x, y, z);
                    shape.tube.add(key);
                    shape.mainPart.add(key);
                }
            }
        }
        // The stair starts under the upper door, which sits back along the door's normal from the well.
        double start = Math.atan2(-upper.nz(), -upper.nx());
        double inner = r - 1.9;
        for (int y = bottom; y <= top - 1; y++) {
            int k = (top - 1) - y;
            double from = start + k * Math.PI / 4;
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    double dx = x + 0.5 - wx, dz = z + 0.5 - wz;
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if (d > r || d < inner) continue;
                    boolean solid = k == 0; // full ledge ring under the upper door
                    if (!solid) {
                        double diff = Math.atan2(dz, dx) - from;
                        diff = ((diff % (2 * Math.PI)) + 2 * Math.PI) % (2 * Math.PI);
                        solid = diff < Math.PI / 3;
                    }
                    if (solid) {
                        long key = pack(x, y, z);
                        shape.tube.remove(key);
                        shape.mainPart.remove(key);
                    }
                }
            }
        }
    }

    private static void addSample(TunnelShape shape, double[] p, boolean main, PlannedTunnel t) {
        shape.samples.add(new double[]{p[0], p[1], p[2], main ? 1 : 0});
        double r = t.width / 2.0;
        int floor = (int) Math.round(p[1]);
        int x0 = (int) Math.floor(p[0] - r), x1 = (int) Math.floor(p[0] + r);
        int z0 = (int) Math.floor(p[2] - r), z1 = (int) Math.floor(p[2] + r);
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                double dx = x + 0.5 - p[0], dz = z + 0.5 - p[2];
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > r) continue;
                int h = d > r - 1 ? t.height - 1 : t.height;
                for (int y = floor; y < floor + h; y++) {
                    long key = pack(x, y, z);
                    shape.tube.add(key);
                    if (main) shape.mainPart.add(key);
                }
            }
        }
    }
}
