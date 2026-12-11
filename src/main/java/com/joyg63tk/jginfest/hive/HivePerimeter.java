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
 * The surface fortifications of a tier 4 hive: a ring of tall walls around the whole hive, with gated
 * openings of hive doors where the entrances come up, and spire-like towers along the ring. Everything here
 * is worked out from the plan alone, so it never needs saving; the core only remembers what it has built.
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
    private static final int RING_TOWERS = 8;
    private static final int MIN_TOWER_SPACING = 12;

    public final double centerX, centerZ;
    public final int radius;
    /** Wall columns around the ring: {x, z, innerX, innerZ, gate (1/0), index}. */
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
            gateAngles.add(Math.atan2(t.doorB.z() - centerZ, t.doorB.x() - centerX));
        }
        radius = (int) Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, Math.ceil(far + MARGIN)));
        buildColumns();
        placeTowers(plan.seed);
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
            columns.add(new int[]{x, z, ix, iz, isGate(a) ? 1 : 0, columns.size()});
        }
    }

    public boolean isGate(double angle) {
        double half = GATE_WIDTH / 2.0 / radius;
        for (double g : gateAngles) if (Math.abs(wrap(angle - g)) <= half) return true;
        return false;
    }

    private static double wrap(double a) {
        while (a > Math.PI) a -= 2 * Math.PI;
        while (a < -Math.PI) a += 2 * Math.PI;
        return a;
    }

    private void placeTowers(long seed) {
        Random rnd = new Random(seed ^ 0x7A3D91C4B2E5F607L);
        List<Double> angles = new ArrayList<>();
        // Towers flank every gate...
        double flank = (GATE_WIDTH / 2.0 + 4) / radius;
        for (double g : gateAngles) {
            angles.add(g - flank);
            angles.add(g + flank);
        }
        // ...and stand at even steps around the ring.
        double offset = rnd.nextDouble() * 2 * Math.PI;
        for (int i = 0; i < RING_TOWERS; i++) angles.add(offset + i * 2 * Math.PI / RING_TOWERS);
        double r = radius - 0.5;
        for (double a : angles) {
            int x = (int) Math.round(centerX + Math.cos(a) * r);
            int z = (int) Math.round(centerZ + Math.sin(a) * r);
            boolean tooClose = false;
            for (int[] t : towers) if (Math.hypot(t[0] - x, t[1] - z) < MIN_TOWER_SPACING) tooClose = true;
            if (tooClose || isGate(a)) continue;
            towers.add(new int[]{x, z, 24 + rnd.nextInt(9)});
        }
    }

    /** True if the position (by x and z) lies in the wall band, towers included. */
    public boolean inWallBand(int x, int z) {
        double d = dist(x + 0.5, z + 0.5);
        return d >= radius - 5 && d <= radius + 5;
    }
}
