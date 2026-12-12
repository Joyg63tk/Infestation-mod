package com.joyg63tk.jginfest.hive.plan;

import java.util.List;

/**
 * Plans the End city of a tier 5 hive: a hive turned upside down, rising from the ground instead of sinking
 * into it. It is planned as an ordinary hive under a flat, imaginary surface (taller than a hive is allowed to
 * be, with more rooms stacked by switchbacks) and then mirrored: the surface entrances become the city's ways
 * in at ground level, and the core chamber, the deepest room, becomes the city's summit.
 * <p>
 * Rooms keep their floors at the bottom: each floor point is mirrored, so tunnels still meet their doors and
 * keep their slopes. Mirroring can push a tall room into a short one above it, so a plan whose rooms or
 * tunnels collide after the flip is thrown away and the next seed tried.
 */
public final class CityPlanner {
    /** How far above the summit's floor the city's floors may reach, before mirroring (a hive allows 44). */
    public static final int MAX_RISE = 72;
    /** The imaginary surface sits this far above the core's floor. Mirrored, it is the city's ground level. */
    public static final int SURFACE = MAX_RISE + 4;
    private static final double SWITCHBACK_BONUS = 0.3;
    private static final int TRIES = 24;

    private CityPlanner() {}

    public static PlannerSettings settings() {
        PlannerSettings.HeightSampler flat = (x, z) -> SURFACE;
        return new PlannerSettings(1.0,
                new int[]{6, 11, 16, 22},
                new int[]{8, 14, 20, 26},
                new int[]{44, 44, 48, 52},
                new int[]{1, 1, 2, 3},
                -8, -1000, flat, flat);
    }

    /**
     * Plans the city with its ground level at {@code groundY} and its middle at x, z.
     *
     * @return the plan, or null if no seed gave a plan that survives mirroring
     */
    public static HivePlan plan(long seed, int x, int groundY, int z) {
        PlannerSettings settings = settings();
        for (int i = 0; i < TRIES; i++) {
            long s = seed + i * 0x9E3779B97F4A7C15L;
            HivePlan raw = HivePlanner.plan(settings, s, 0, 0, 0, MAX_RISE, SWITCHBACK_BONUS);
            HivePlan city = mirror(raw, x, groundY + SURFACE, z);
            if (!valid(city)) continue;
            pruneEntrances(city);
            return city;
        }
        return null;
    }

    /** Longest ramp kept from a room down to the ground, so the city's ways in don't run far out. */
    private static final int MAX_ENTRANCE_RUN = 40;

    /** Drops long entrance ramps, keeping at least the shortest one. */
    private static void pruneEntrances(HivePlan plan) {
        PlannedTunnel shortest = null;
        double best = Double.MAX_VALUE;
        for (PlannedTunnel t : plan.tunnels) {
            if (!t.entrance) continue;
            double run = Math.hypot(t.doorA.x() - t.doorB.x(), t.doorA.z() - t.doorB.z());
            if (run < best) {
                best = run;
                shortest = t;
            }
        }
        PlannedTunnel keep = shortest;
        plan.tunnels.removeIf(t -> t.entrance && t != keep && Math.hypot(t.doorA.x() - t.doorB.x(), t.doorA.z() - t.doorB.z()) > MAX_ENTRANCE_RUN);
    }

    /** The city's reach from its middle, in blocks, at the widest. */
    public static int radius(HivePlan plan) {
        double far = 0;
        for (PlannedRoom r : plan.rooms) far = Math.max(far, reach(plan, r.box));
        for (PlannedTunnel t : plan.tunnels) if (!t.entrance) far = Math.max(far, reach(plan, t.box));
        for (PlannedTunnel t : plan.tunnels)
            if (t.entrance) far = Math.max(far, Math.hypot(t.doorB.x() - plan.originX, t.doorB.z() - plan.originZ) + t.moundRadius);
        return (int) Math.ceil(far);
    }

    private static double reach(HivePlan plan, Box b) {
        double dx = Math.max(Math.abs(b.minX() - plan.originX), Math.abs(b.maxX() - plan.originX));
        double dz = Math.max(Math.abs(b.minZ() - plan.originZ), Math.abs(b.maxZ() - plan.originZ));
        return Math.hypot(dx, dz);
    }

    /** Highest block the city's rooms reach, above its ground level. */
    public static int height(HivePlan plan, int groundY) {
        int top = groundY;
        for (PlannedRoom r : plan.rooms) top = Math.max(top, r.box.maxY());
        return top - groundY;
    }

    /** Mirrors every y through the plane halfway between 0 and {@code m} (y becomes m - y) and moves x, z. */
    static HivePlan mirror(HivePlan raw, int dx, int m, int dz) {
        HivePlan out = new HivePlan(raw.seed, raw.originX + dx, m - raw.originY, raw.originZ + dz);
        for (PlannedRoom r : raw.rooms) {
            PlannedRoom n = new PlannedRoom(r.id, r.type, r.tier, r.seed, r.cx + dx, m - r.floorY, r.cz + dz,
                    r.innerWidth, r.innerHeight, r.innerDepth);
            for (Door d : r.doors) n.doors.add(door(d, dx, m, dz));
            System.arraycopy(r.usedFaces, 0, n.usedFaces, 0, 4);
            out.rooms.add(n);
        }
        for (PlannedTunnel t : raw.tunnels) {
            Box b = t.box;
            int shift = t.height - 1;
            Box box = new Box(b.minX() + dx, m - b.maxY() + shift, b.minZ() + dz, b.maxX() + dx, m - b.minY() + shift, b.maxZ() + dz);
            out.tunnels.add(new PlannedTunnel(t.id, t.tier, t.seed, t.roomA, t.roomB, door(t.doorA, dx, m, dz),
                    door(t.doorB, dx, m, dz), t.ctrlX + dx, m - t.ctrlY, t.ctrlZ + dz, t.width, t.height, t.entrance,
                    t.switchback, t.moundRadius, t.resinRadius, box));
        }
        out.skippedRooms = raw.skippedRooms;
        return out;
    }

    private static Door door(Door d, int dx, int m, int dz) {
        return new Door(d.x() + dx, m - d.y(), d.z() + dz, d.nx(), d.nz());
    }

    /** True if no two rooms touch and every tunnel stays out of the rooms it doesn't join. */
    static boolean valid(HivePlan plan) {
        List<PlannedRoom> rooms = plan.rooms;
        for (int i = 0; i < rooms.size(); i++)
            for (int j = i + 1; j < rooms.size(); j++)
                if (rooms.get(i).box.inflate(1).intersects(rooms.get(j).box)) return false;
        for (PlannedTunnel t : plan.tunnels) {
            int r = t.width / 2 + 1;
            for (double[] p : HiveGeometry.mainPath(t)) {
                int x = (int) Math.floor(p[0]), y = (int) Math.round(p[1]), z = (int) Math.floor(p[2]);
                Box probe = new Box(x - r, y - 1, z - r, x + r, y + t.height, z + r);
                for (PlannedRoom room : rooms) {
                    if (room.id == t.roomA || room.id == t.roomB) continue;
                    if (room.box.intersects(probe)) return false;
                }
            }
        }
        return true;
    }
}
