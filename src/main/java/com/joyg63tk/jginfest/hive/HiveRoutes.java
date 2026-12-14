package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.hive.plan.Door;
import com.joyg63tk.jginfest.hive.plan.HiveGeometry;
import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.hive.plan.PlannedRoom;
import com.joyg63tk.jginfest.hive.plan.PlannedTunnel;
import net.minecraft.core.BlockPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Finds the way through a hive for its workers from the hive plan, so they never have to pathfind across the
 * whole hive in one go. A route is a list of waypoints: the doorways and the middle of each tunnel on the way,
 * each a short walk from the last.
 * <p>
 * Parts are coded as in the hive core: a room id, or -(tunnel id + 1).
 */
public final class HiveRoutes {
    private HiveRoutes() {}

    /** The built room or tunnel the position lies in, or null if it is in none. */
    public static Integer partAt(HivePlan plan, Set<Integer> built, BlockPos pos) {
        Integer tunnel = null;
        for (int code : built) {
            if (code >= 0) {
                if (plan.rooms.get(code).box.contains(pos.getX(), pos.getY(), pos.getZ())) return code;
            } else if (tunnel == null && plan.tunnels.get(-code - 1).box.contains(pos.getX(), pos.getY(), pos.getZ())) {
                tunnel = code;
            }
        }
        return tunnel;
    }

    public static BlockPos doorPos(Door d) {
        return new BlockPos(d.x(), d.y(), d.z());
    }

    /** Waypoints are at most about this far apart inside a tunnel. */
    private static final double STEP = 14;

    /** A point on a tunnel's curve, {@code s} from 0 (door A) to 1 (door B). */
    public static BlockPos tunnelPoint(PlannedTunnel t, double s) {
        double a = (1 - s) * (1 - s), b = 2 * s * (1 - s), c = s * s;
        return BlockPos.containing(a * t.doorA.x() + b * t.ctrlX + c * t.doorB.x() + 0.5,
                // An entrance's mouth is planned on the top ground block; walkers stand one above it.
                a * t.doorA.y() + b * t.ctrlY + c * t.doorB.y() + (t.entrance ? s : 0) + 0.5,
                a * t.doorA.z() + b * t.ctrlZ + c * t.doorB.z() + 0.5);
    }

    /**
     * Adds the waypoints through a tunnel, door to door, in the direction walked. They lie on the tunnel's own
     * centre line (with its stubs out of each door, and the ramps and landing of a switchback), so every one
     * stands in the open tunnel and never inside its walls.
     */
    public static void walkTunnel(PlannedTunnel t, boolean aToB, List<BlockPos> out) {
        List<double[]> path = HiveGeometry.mainPath(t);
        double[] along = new double[path.size()];
        for (int i = 1; i < path.size(); i++) {
            double[] p = path.get(i - 1), q = path.get(i);
            along[i] = along[i - 1] + Math.sqrt((q[0] - p[0]) * (q[0] - p[0]) + (q[1] - p[1]) * (q[1] - p[1]) + (q[2] - p[2]) * (q[2] - p[2]));
        }
        double total = along[along.length - 1];
        int steps = Math.max(1, (int) Math.ceil(total / STEP));
        for (int i = 0; i <= steps; i++) {
            double wanted = total * i / steps;
            int k = indexAt(along, aToB ? wanted : total - wanted);
            double[] p = path.get(k);
            double s = total > 0 ? along[k] / total : 1;
            // An entrance's mouth is planned on the top ground block; walkers stand one above it.
            out.add(BlockPos.containing(p[0], p[1] + (t.entrance ? s : 0) + 0.5, p[2]));
        }
    }

    /** The first sample at or past {@code wanted} along the path. */
    private static int indexAt(double[] along, double wanted) {
        for (int i = 0; i < along.length; i++) if (along[i] >= wanted - 1e-9) return i;
        return along.length - 1;
    }

    /** Where a worker stands in the middle of a room. */
    public static BlockPos roomCentre(PlannedRoom room) {
        return new BlockPos(room.cx, room.floorY, room.cz);
    }

    /** The room a position is in, or the room nearest to it (by its centre) if it is in a tunnel or outside. */
    public static int nearestRoom(HivePlan plan, Set<Integer> built, BlockPos pos) {
        Integer part = partAt(plan, built, pos);
        if (part != null && part >= 0) return part;
        if (part != null) {
            PlannedTunnel t = plan.tunnels.get(-part - 1);
            if (t.roomB < 0 || doorPos(t.doorA).distSqr(pos) <= doorPos(t.doorB).distSqr(pos)) return t.roomA;
            return t.roomB;
        }
        int best = -1;
        double bestDist = Double.MAX_VALUE;
        for (int code : built) {
            if (code < 0) continue;
            double d = roomCentre(plan.rooms.get(code)).distSqr(pos);
            if (d < bestDist) {
                bestDist = d;
                best = code;
            }
        }
        return best;
    }

    /**
     * Waypoints from room {@code from} to room {@code to} through built tunnels, ending at the centre of
     * {@code to}. Empty if there is no way.
     */
    public static List<BlockPos> between(HivePlan plan, Set<Integer> built, int from, int to) {
        List<BlockPos> out = new ArrayList<>();
        if (from < 0 || to < 0) return out;
        if (from == to) {
            out.add(roomCentre(plan.rooms.get(to)));
            return out;
        }
        int n = plan.rooms.size();
        int[] viaTunnel = new int[n];
        int[] prevRoom = new int[n];
        java.util.Arrays.fill(viaTunnel, Integer.MIN_VALUE);
        ArrayDeque<Integer> open = new ArrayDeque<>();
        open.add(from);
        viaTunnel[from] = -1;
        while (!open.isEmpty() && viaTunnel[to] == Integer.MIN_VALUE) {
            int room = open.poll();
            for (PlannedTunnel t : plan.tunnels) {
                if (t.entrance || t.roomB < 0 || !built.contains(-(t.id + 1))) continue;
                int other = t.roomA == room ? t.roomB : t.roomB == room ? t.roomA : -1;
                if (other < 0 || viaTunnel[other] != Integer.MIN_VALUE || !built.contains(other)) continue;
                viaTunnel[other] = t.id;
                prevRoom[other] = room;
                open.add(other);
            }
        }
        if (viaTunnel[to] == Integer.MIN_VALUE) return out;
        List<Integer> rooms = new ArrayList<>();
        for (int room = to; room != from; room = prevRoom[room]) rooms.add(room);
        Collections.reverse(rooms);
        for (int room : rooms) {
            PlannedTunnel t = plan.tunnels.get(viaTunnel[room]);
            walkTunnel(t, t.roomB == room, out);
        }
        out.add(roomCentre(plan.rooms.get(to)));
        return out;
    }

    /** The built entrances of the hive. */
    public static List<PlannedTunnel> entrances(HivePlan plan, Set<Integer> built) {
        List<PlannedTunnel> out = new ArrayList<>();
        for (PlannedTunnel t : plan.tunnels) if (t.entrance && built.contains(-(t.id + 1))) out.add(t);
        return out;
    }

    /** Waypoints from room {@code from} out through the entrance to its mouth on the surface. */
    public static List<BlockPos> outThrough(HivePlan plan, Set<Integer> built, int from, PlannedTunnel entrance) {
        List<BlockPos> out = new ArrayList<>(between(plan, built, from, entrance.roomA));
        if (out.isEmpty() && from != entrance.roomA) return out;
        if (!out.isEmpty()) out.remove(out.size() - 1); // no need to cross the room's middle
        walkTunnel(entrance, true, out);
        return out;
    }

    /** Waypoints from an entrance's mouth on the surface down into the hive, ending in room {@code to}. */
    public static List<BlockPos> inThrough(HivePlan plan, Set<Integer> built, PlannedTunnel entrance, int to) {
        List<BlockPos> out = new ArrayList<>();
        walkTunnel(entrance, false, out);
        List<BlockPos> rest = between(plan, built, entrance.roomA, to);
        if (rest.isEmpty()) out.add(roomCentre(plan.rooms.get(entrance.roomA)));
        else out.addAll(rest);
        return out;
    }

    /** The entrance whose mouth is closest to a position. */
    public static PlannedTunnel nearestEntrance(List<PlannedTunnel> entrances, BlockPos pos) {
        PlannedTunnel best = null;
        double bestDist = Double.MAX_VALUE;
        for (PlannedTunnel t : entrances) {
            double d = doorPos(t.doorB).distSqr(pos);
            if (d < bestDist) {
                bestDist = d;
                best = t;
            }
        }
        return best;
    }
}
