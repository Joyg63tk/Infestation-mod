package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.hive.plan.PlannedRoom;
import com.joyg63tk.jginfest.hive.plan.PlannedTunnel;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The surface fortifications of a tier 4 hive: a ring of tall walls around the whole hive, like a city wall,
 * with a few gates of hive doors spread evenly along it and framed by taller gate posts, and spire-like towers
 * inside the ring standing over the hive's rooms (taller where rooms are stacked). The hive's own entrances keep their own doors and sit inside
 * the ring. Everything here is worked out from the plan alone, so it never needs saving; the core only
 * remembers what it has built.
 */
public final class HivePerimeter {
    /** Blocks between the outermost part of the hive and the wall. */
    private static final int MARGIN = 10;
    private static final int MIN_RADIUS = 40, MAX_RADIUS = 200;
    /** Width of a gate along the wall, in blocks. */
    public static final int GATE_WIDTH = 7;
    public static final int GATE_HEIGHT = 7;
    /** Wall height above ground (plus or minus a little, so the top line undulates). */
    public static final int WALL_HEIGHT = 14;
    /** Gates spread evenly around the wall. */
    private static final int GATES = 4;
    /** Gate posts: wall columns this many blocks either side of a gate rise higher to frame it. */
    private static final int POST_WIDTH = 2;
    public static final int POST_EXTRA_HEIGHT = 6;
    /** Tower height over a single room, extra for each room stacked with it, and the cap. */
    private static final int TOWER_BASE_HEIGHT = 20, TOWER_HEIGHT_PER_ROOM = 7, TOWER_MAX_HEIGHT = 48;
    /** Rooms closer than this share a tower; towers never stand closer than this. */
    private static final int MIN_TOWER_SPACING = 12;
    /** Towers keep this far from the wall and the hive's entrance mounds. */
    private static final int TOWER_WALL_CLEARANCE = 12, TOWER_ENTRANCE_CLEARANCE = 8;
    public static final int TOWER_REACH = 6;
    public static final int COLUMN_WALL = 0, COLUMN_GATE = 1, COLUMN_POST = 2;

    public final double centerX, centerZ;
    public final int radius;
    /** Wall columns around the ring: {x, z, innerX, innerZ, kind (COLUMN_*), index}. */
    public final List<int[]> columns = new ArrayList<>();
    /** Towers: {x, z, height}. */
    public final List<int[]> towers = new ArrayList<>();
    private final List<Double> gateAngles = new ArrayList<>();

    public HivePerimeter(HivePlan plan) {
        double sx = 0, sz = 0;
        int n = 0;
        for (PlannedRoom r : plan.rooms) {
            sx += r.cx;
            sz += r.cz;
            n++;
        }
        centerX = n == 0 ? plan.originX : sx / n;
        centerZ = n == 0 ? plan.originZ : sz / n;
        double far = 0;
        for (PlannedRoom r : plan.rooms) {
            far = Math.max(far, dist(r.box.minX(), r.box.minZ()));
            far = Math.max(far, dist(r.box.maxX(), r.box.maxZ()));
            far = Math.max(far, dist(r.box.minX(), r.box.maxZ()));
            far = Math.max(far, dist(r.box.maxX(), r.box.minZ()));
        }
        for (PlannedTunnel t : plan.tunnels) {
            if (!t.entrance) continue;
            far = Math.max(far, dist(t.doorB.x(), t.doorB.z()) + t.moundRadius);
        }
        radius = (int) Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, Math.ceil(far + MARGIN)));
        Random rnd = new Random(plan.seed ^ 0x7A3D91C4B2E5F607L);
        double offset = rnd.nextDouble() * 2 * Math.PI;
        for (int i = 0; i < GATES; i++) gateAngles.add(wrap(offset + i * 2 * Math.PI / GATES));
        buildColumns();
        placeTowers(plan, rnd);
    }

    private double dist(double x, double z) {
        return Math.hypot(x - centerX, z - centerZ);
    }

    private void buildColumns() {
        Set<Long> seen = new LinkedHashSet<>();
        int steps = (int) Math.ceil(2 * Math.PI * radius * 2);
        for (int i = 0; i < steps; i++) {
            double a = i * 2 * Math.PI / steps;
            int x = (int) Math.round(centerX + Math.cos(a) * radius);
            int z = (int) Math.round(centerZ + Math.sin(a) * radius);
            int ix = (int) Math.round(centerX + Math.cos(a) * (radius - 1));
            int iz = (int) Math.round(centerZ + Math.sin(a) * (radius - 1));
            long key = ((long) x << 32) ^ (z & 0xFFFFFFFFL) ^ ((long) ix * 31 + iz) * 0x9E3779B97F4A7C15L;
            if (!seen.add(key)) continue;
            int kind = isGate(a, 0) ? COLUMN_GATE : isGate(a, POST_WIDTH) ? COLUMN_POST : COLUMN_WALL;
            columns.add(new int[]{x, z, ix, iz, kind, columns.size()});
        }
    }

    /** True if the angle falls within a gate opening widened by {@code extra} blocks on each side. */
    private boolean isGate(double angle, int extra) {
        double half = (GATE_WIDTH / 2.0 + extra) / radius;
        for (double g : gateAngles) if (Math.abs(wrap(angle - g)) <= half) return true;
        return false;
    }

    private static double wrap(double a) {
        while (a > Math.PI) a -= 2 * Math.PI;
        while (a < -Math.PI) a += 2 * Math.PI;
        return a;
    }

    /**
     * Raises a tower on the surface over every room, so the skyline maps the hive below like the spires of a
     * walled city. Rooms stacked over each other (or nearly so) share one tower, which grows taller with every
     * room under it.
     */
    private void placeTowers(HivePlan plan, Random rnd) {
        List<int[]> stacks = new ArrayList<>(); // {sumX, sumZ, rooms, minX, minZ, maxX, maxZ}
        for (PlannedRoom room : plan.rooms) {
            int[] into = null;
            for (int[] st : stacks) {
                boolean overlaps = room.box.minX() <= st[5] && room.box.maxX() >= st[3]
                        && room.box.minZ() <= st[6] && room.box.maxZ() >= st[4];
                if (overlaps || Math.hypot(room.cx - st[0] / (double) st[2], room.cz - st[1] / (double) st[2]) < MIN_TOWER_SPACING) {
                    into = st;
                    break;
                }
            }
            if (into == null) {
                stacks.add(new int[]{room.cx, room.cz, 1, room.box.minX(), room.box.minZ(), room.box.maxX(), room.box.maxZ()});
            } else {
                into[0] += room.cx;
                into[1] += room.cz;
                into[2]++;
                into[3] = Math.min(into[3], room.box.minX());
                into[4] = Math.min(into[4], room.box.minZ());
                into[5] = Math.max(into[5], room.box.maxX());
                into[6] = Math.max(into[6], room.box.maxZ());
            }
        }
        for (int[] st : stacks) {
            int x = Math.round(st[0] / (float) st[2]);
            int z = Math.round(st[1] / (float) st[2]);
            if (!clearForTower(plan, x, z)) continue;
            int height = Math.min(TOWER_MAX_HEIGHT, TOWER_BASE_HEIGHT + TOWER_HEIGHT_PER_ROOM * (st[2] - 1) + rnd.nextInt(5));
            towers.add(new int[]{x, z, height});
        }
    }

    private boolean clearForTower(HivePlan plan, int x, int z) {
        for (int[] t : towers) if (Math.hypot(t[0] - x, t[1] - z) < MIN_TOWER_SPACING) return false;
        if (dist(x, z) > radius - TOWER_WALL_CLEARANCE) return false;
        for (PlannedTunnel t : plan.tunnels)
            if (t.entrance && Math.hypot(t.doorB.x() - x, t.doorB.z() - z) < t.moundRadius + TOWER_ENTRANCE_CLEARANCE + TOWER_REACH)
                return false;
        return true;
    }

    /** True if the position (by x and z) lies on one of the towers inside the ring. */
    public boolean onTower(int x, int z) {
        for (int[] t : towers) if (Math.abs(t[0] - x) <= TOWER_REACH && Math.abs(t[1] - z) <= TOWER_REACH) return true;
        return false;
    }

    /** True if the position (by x and z) lies in the wall band, gate posts included. */
    public boolean inWallBand(int x, int z) {
        double d = dist(x + 0.5, z + 0.5);
        return d >= radius - 5 && d <= radius + 5;
    }
}
