package com.joyg63tk.jginfest.hive.plan;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The custom room planner. It lays out a whole tier 4 hive around the core, tier by tier. The core sits in its
 * own small chamber on the lowest floor, whose only way in is through the queen chamber next to it.
 * <ol>
 *   <li>Pick how many rooms the tier has (scaled by the size multiplier, never fewer than 2 in total).</li>
 *   <li>Queue the room types the tier requires, roll the optional ones, and fill the rest by weight.</li>
 *   <li>Attach each room to a free face of an existing room through a tunnel, rejecting any spot where the
 *       room overlaps another room, a tunnel runs through another room, the room is too close to the
 *       surface, or it is out of the tier's reach.</li>
 *   <li>Add the tier's surface entrances as ramps from the shallowest rooms.</li>
 * </ol>
 * Every room and tunnel remembers its tier, so a hive builds only the part of the plan its tier allows.
 */
public final class HivePlanner {
    private static final int GAP = 3;
    private static final int ATTEMPTS = 48;
    private static final double RAMP_SLOPE = 0.7;
    /**
     * Floors stay within this band around the core's floor. No room goes below the queen chamber, so the
     * queen is always on the lowest floor and the hive builds upward from her.
     */
    private static final int MAX_ABOVE_CORE = 44, MAX_BELOW_CORE = 0;
    /** Floors may rise this far above the core: {@link #MAX_ABOVE_CORE} for a hive, more for a taller layout. */
    private final int maxAboveCore;
    /** Added to the chance of joining a room by a switchback, which stacks rooms over each other. */
    private final double switchbackBonus;
    /** Entrances open from rooms at least this many rooms away from the core, where the hive allows. */
    private static final int MIN_ENTRANCE_HOPS = 3;

    private final PlannerSettings settings;
    private final Random rnd;
    private final HivePlan plan;

    private HivePlanner(PlannerSettings settings, long seed, int x, int y, int z, int maxAboveCore, double switchbackBonus) {
        this.settings = settings;
        this.maxAboveCore = maxAboveCore;
        this.switchbackBonus = switchbackBonus;
        this.rnd = new Random(seed);
        this.plan = new HivePlan(seed, x, y, z);
    }

    /**
     * @param x,y,z the core chamber's floor centre; the core sits on it
     */
    public static HivePlan plan(PlannerSettings settings, long seed, int x, int y, int z) {
        return plan(settings, seed, x, y, z, MAX_ABOVE_CORE, 0);
    }

    /**
     * A plan with floors allowed up to {@code maxAboveCore} over the core and rooms stacked by switchbacks
     * more often, for a taller, more vertical layout.
     */
    public static HivePlan plan(PlannerSettings settings, long seed, int x, int y, int z, int maxAboveCore, double switchbackBonus) {
        HivePlanner p = new HivePlanner(settings, seed, x, y, z, maxAboveCore, switchbackBonus);
        p.run();
        return p.plan;
    }

    private void run() {
        RoomType c = RoomType.CORE_CHAMBER;
        plan.rooms.add(new PlannedRoom(0, c, 1, rnd.nextLong(), plan.originX, plan.originY, plan.originZ,
                c.width, c.height, c.depth));
        placeQueen();
        double mult = settings.sizeMultiplier();
        int previousTarget = 1;
        for (int tier = 1; tier <= 4; tier++) {
            int lo = settings.roomMin()[tier - 1], hi = Math.max(lo, settings.roomMax()[tier - 1]);
            int target = (int) Math.round((lo + rnd.nextInt(hi - lo + 1)) * mult);
            target = Math.max(Math.max(2, target), previousTarget + 1);
            int reach = (int) Math.max(settings.reach()[tier - 1] * mult, 44);
            List<RoomType> queue = roomsForTier(tier, target);
            for (RoomType type : queue) {
                if (!placeRoom(type, tier, reach) && !placeRoom(type, tier, (int) (reach * 1.35))) plan.skippedRooms++;
            }
            int wantEntrances = settings.entrances()[tier - 1];
            int have = 0;
            for (PlannedTunnel t : plan.tunnels) if (t.entrance) have++;
            for (int i = have; i < wantEntrances; i++) placeEntrance(tier);
            previousTarget = plan.rooms.size();
        }
    }

    private int count(RoomType type) {
        int n = 0;
        for (PlannedRoom r : plan.rooms) if (r.type == type) n++;
        return n;
    }

    private List<RoomType> roomsForTier(int tier, int target) {
        List<RoomType> queue = new ArrayList<>();
        int existing = plan.rooms.size();
        for (RoomType t : RoomType.values()) {
            if (t == RoomType.QUEEN_CHAMBER || t == RoomType.CORE_CHAMBER || t.minTier > tier) continue;
            boolean required = tier >= t.requiredFromTier || tier == 4;
            if (required && count(t) == 0) queue.add(t);
            else if (!required && count(t) == 0 && rnd.nextDouble() < t.optionalChance) queue.add(t);
        }
        while (existing + queue.size() < target) {
            int total = 0;
            for (RoomType t : RoomType.values()) if (t.minTier <= tier && t.fillWeight > 0) total += t.fillWeight;
            int pick = rnd.nextInt(total);
            for (RoomType t : RoomType.values()) {
                if (t.minTier > tier || t.fillWeight <= 0) continue;
                pick -= t.fillWeight;
                if (pick < 0) {
                    queue.add(t);
                    break;
                }
            }
        }
        // Required rooms first, so they get the best spots; the rest are shuffled.
        return queue;
    }

    private PlannedRoom pickParent(int tier) {
        List<PlannedRoom> candidates = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        int total = 0;
        for (PlannedRoom r : plan.rooms) {
            int free = 0;
            for (boolean used : r.usedFaces) if (!used) free++;
            if (free == 0) continue;
            int w = r.tier >= tier - 1 ? 3 : 1;
            if (r.type == RoomType.TUNNEL_JUNCTION) w *= 2;
            candidates.add(r);
            weights.add(w);
            total += w;
        }
        if (candidates.isEmpty()) return null;
        int pick = rnd.nextInt(total);
        for (int i = 0; i < candidates.size(); i++) {
            pick -= weights.get(i);
            if (pick < 0) return candidates.get(i);
        }
        return candidates.get(candidates.size() - 1);
    }

    /**
     * The queen chamber goes right next to the core chamber, at tier 1, and then the core chamber is closed to
     * every other room: the only way to the core is through the queen. Its box is reserved at full tier 4 size,
     * since it grows with the hive.
     */
    private void placeQueen() {
        RoomType q = RoomType.QUEEN_CHAMBER;
        PlannedRoom core = plan.rooms.get(0);
        int reach = (int) Math.max(settings.reach()[0] * settings.sizeMultiplier(), 44) * 2;
        for (int attempt = 0; attempt < ATTEMPTS * 2; attempt++) {
            int face = rnd.nextInt(4);
            if (core.usedFaces[face]) continue;
            if (tryTunnel(core, face, q, 1, reach, q.width, q.height, q.depth)) {
                java.util.Arrays.fill(core.usedFaces, true);
                return;
            }
        }
        plan.skippedRooms++;
    }

    private boolean placeRoom(RoomType type, int tier, int reach) {
        int innerW = type.widthAt(tier) + jitterSize();
        int innerD = type.widthAt(tier) + jitterSize();
        int innerH = type.heightAt(tier);
        double switchbackChance = (tier == 1 ? 0.2 : 0.35) + switchbackBonus;
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            PlannedRoom parent = pickParent(tier);
            if (parent == null) return false;
            int face = rnd.nextInt(4);
            if (parent.usedFaces[face]) continue;
            boolean placed = rnd.nextDouble() < switchbackChance
                    ? trySwitchback(parent, face, type, tier, reach, innerW, innerH, innerD)
                    : tryTunnel(parent, face, type, tier, reach, innerW, innerH, innerD);
            if (placed) return true;
        }
        return false;
    }

    /** A room on roughly the same level, joined by a sloping tunnel. */
    private boolean tryTunnel(PlannedRoom parent, int face, RoomType type, int tier, int reach,
                              int innerW, int innerH, int innerD) {
        int[] n = PlannedRoom.faceNormal(face);
        Door doorP = doorOn(parent, face, rnd.nextInt(5) - 2);
        int length = 9 + rnd.nextInt(10);
        int lateral = rnd.nextInt(11) - 5;
        int dy = rnd.nextInt(15) - 5;
        if (parent.floorY + dy > plan.originY + maxAboveCore) dy = -Math.abs(dy);
        if (parent.floorY + dy < plan.originY - MAX_BELOW_CORE) dy = Math.abs(dy);
        // The stubs at each end are flat, so only the middle of the tunnel climbs: keep it under 1 block per step.
        int maxRise = (int) Math.floor((length - 4) * SWITCHBACK_SLOPE);
        dy = Math.max(-maxRise, Math.min(maxRise, dy));
        int cdx = doorP.x() + n[0] * length + (n[0] == 0 ? lateral : 0);
        int cdz = doorP.z() + n[1] * length + (n[1] == 0 ? lateral : 0);
        int floorY = doorP.y() + dy;
        if (floorY < settings.minY()) return false;
        int shift = rnd.nextInt(5) - 2;
        int halfW = (innerW - 1) / 2 + RoomType.SHELL, halfD = (innerD - 1) / 2 + RoomType.SHELL;
        int cx, cz;
        if (n[0] != 0) {
            cx = cdx + n[0] * halfW;
            cz = cdz + shift;
        } else {
            cz = cdz + n[1] * halfD;
            cx = cdx + shift;
        }
        if (Math.hypot(cx - plan.originX, cz - plan.originZ) > reach) return false;
        PlannedRoom child = new PlannedRoom(plan.rooms.size(), type, tier, rnd.nextLong(), cx, floorY, cz,
                innerW, innerH, innerD);
        if (!fits(child.box, -1, -1) || crossesTunnel(child.box) || !underground(child)) return false;
        Door doorC = new Door(cdx, floorY, cdz, -n[0], -n[1]);
        PlannedTunnel tunnel = makeTunnel(tier, parent, child, doorP, doorC, length);
        if (!tunnelClear(tunnel, parent.id, child.id, child.box)) return false;
        commit(parent, face, doorP, child, PlannedRoom.opposite(face), doorC, tunnel);
        return true;
    }

    /** Steepest slope of a switchback ramp: rise per block. Stays under 1 so every step is one block high. */
    private static final double SWITCHBACK_SLOPE = 0.6;

    /**
     * A room on another floor, joined by a switchback: two diagonal ramps with a landing between them, in front
     * of the parent's face. The new room's door faces the same way as the parent's and sits beside it, so the
     * new room ends up under (or over) the parent.
     */
    private boolean trySwitchback(PlannedRoom parent, int face, RoomType type, int tier, int reach,
                                  int innerW, int innerH, int innerD) {
        int[] n = PlannedRoom.faceNormal(face);
        Door doorP = doorOn(parent, face, rnd.nextInt(3) - 1);
        int width = tier >= 3 && rnd.nextInt(3) > 0 ? 7 : 5;
        int height = width == 7 ? 6 : 5;
        boolean down = rnd.nextInt(5) < 2;
        int boxH = innerH + 2 * RoomType.SHELL;
        int floorY = 0;
        if (down) {
            int childTop = parent.box.minY() - GAP - 1 - rnd.nextInt(5);
            floorY = childTop - boxH + 1 + RoomType.SHELL;
            if (floorY < plan.originY - MAX_BELOW_CORE) down = false;
        }
        if (!down) {
            floorY = parent.box.maxY() + GAP + 1 + rnd.nextInt(4) + RoomType.SHELL;
            if (floorY > plan.originY + maxAboveCore) return false;
        }
        if (floorY < settings.minY()) return false;
        // The two ramps run side by side, so the new door is offset sideways by more than a tunnel's width.
        int side = (rnd.nextBoolean() ? 1 : -1) * (width + 3 + rnd.nextInt(3));
        int cdx = doorP.x() + (n[0] == 0 ? side : 0);
        int cdz = doorP.z() + (n[1] == 0 ? side : 0);
        int landingY = (doorP.y() + floorY) / 2;
        int rampLength = (int) Math.ceil(Math.abs(landingY - doorP.y()) / SWITCHBACK_SLOPE) + 3 + rnd.nextInt(3);
        int ctrlX = (doorP.x() + cdx) / 2 + n[0] * rampLength;
        int ctrlZ = (doorP.z() + cdz) / 2 + n[1] * rampLength;
        int shift = rnd.nextInt(5) - 2;
        int halfW = (innerW - 1) / 2 + RoomType.SHELL, halfD = (innerD - 1) / 2 + RoomType.SHELL;
        int cx, cz;
        if (n[0] != 0) {
            cx = cdx - n[0] * halfW;
            cz = cdz + shift;
        } else {
            cz = cdz - n[1] * halfD;
            cx = cdx + shift;
        }
        if (Math.hypot(cx - plan.originX, cz - plan.originZ) > reach) return false;
        PlannedRoom child = new PlannedRoom(plan.rooms.size(), type, tier, rnd.nextLong(), cx, floorY, cz,
                innerW, innerH, innerD);
        if (!fits(child.box, -1, -1) || crossesTunnel(child.box) || !underground(child)) return false;
        Door doorC = new Door(cdx, floorY, cdz, n[0], n[1]);
        int m = width / 2 + 2;
        Box box = pathBox(doorP, doorC, ctrlX, landingY, ctrlZ, width, height)
                .encapsulate(new Box(ctrlX - m, landingY - 2, ctrlZ - m, ctrlX + m, landingY + height + 1, ctrlZ + m))
                .encapsulate(corridorBox(parent, doorP, width, height)).encapsulate(corridorBox(child, doorC, width, height));
        PlannedTunnel ramp = new PlannedTunnel(plan.tunnels.size(), tier, rnd.nextLong(), parent.id, child.id,
                doorP, doorC, ctrlX, landingY, ctrlZ, width, height, false, true, 0, 0, box);
        if (!tunnelClear(ramp, parent.id, child.id, child.box)) return false;
        commit(parent, face, doorP, child, face, doorC, ramp);
        return true;
    }

    private void commit(PlannedRoom parent, int parentFace, Door doorP, PlannedRoom child, int childFace, Door doorC,
                        PlannedTunnel tunnel) {
        parent.usedFaces[parentFace] = true;
        parent.doors.add(doorP);
        child.usedFaces[childFace] = true;
        child.doors.add(doorC);
        plan.rooms.add(child);
        plan.tunnels.add(tunnel);
    }

    private int jitterSize() {
        return 2 * (rnd.nextInt(3) - 1);
    }

    private static Door doorOn(PlannedRoom r, int face, int offset) {
        int[] n = PlannedRoom.faceNormal(face);
        int x, z;
        if (n[0] != 0) {
            x = n[0] > 0 ? r.box.maxX() : r.box.minX();
            z = r.cz + offset;
        } else {
            z = n[1] > 0 ? r.box.maxZ() : r.box.minZ();
            x = r.cx + offset;
        }
        return new Door(x, r.floorY, z, n[0], n[1]);
    }

    private PlannedTunnel makeTunnel(int tier, PlannedRoom ra, PlannedRoom rb, Door da, Door db, int length) {
        int width = tier >= 3 && rnd.nextInt(3) > 0 ? 7 : 5;
        int height = width == 7 ? 6 : 5;
        double mx = (da.x() + db.x()) / 2.0, mz = (da.z() + db.z()) / 2.0;
        double wiggle = (rnd.nextDouble() * 2 - 1) * length * 0.3;
        // Wiggle sideways, across the direction of travel.
        int ctrlX = (int) Math.round(mx + (da.nx() == 0 ? wiggle : 0));
        int ctrlZ = (int) Math.round(mz + (da.nz() == 0 ? wiggle : 0));
        int ctrlY = (da.y() + db.y()) / 2;
        Box box = pathBox(da, db, ctrlX, ctrlY, ctrlZ, width, height)
                .encapsulate(corridorBox(ra, da, width, height)).encapsulate(corridorBox(rb, db, width, height));
        return new PlannedTunnel(plan.tunnels.size(), tier, rnd.nextLong(), ra.id, rb.id, da, db, ctrlX, ctrlY, ctrlZ,
                width, height, false, false, 0, 0, box);
    }

    /** Space taken by the corridor a tunnel cuts into a room, at its deepest (the queen chamber at tier 1). */
    private static Box corridorBox(PlannedRoom room, Door door, int width, int height) {
        int depth = HiveGeometry.corridorDepth(room, door, 1);
        int ix = door.x() - door.nx() * depth, iz = door.z() - door.nz() * depth;
        int m = width / 2 + 2;
        return Box.of(Math.min(ix, door.x()) - m, door.y() - 2, Math.min(iz, door.z()) - m,
                Math.max(ix, door.x()) + m, door.y() + height + 1, Math.max(iz, door.z()) + m);
    }

    private static Box pathBox(Door da, Door db, int cx, int cy, int cz, int width, int height) {
        int m = width / 2 + 2;
        return Box.of(Math.min(Math.min(da.x(), db.x()), cx) - m, Math.min(Math.min(da.y(), db.y()), cy) - 2,
                Math.min(Math.min(da.z(), db.z()), cz) - m,
                Math.max(Math.max(da.x(), db.x()), cx) + m, Math.max(Math.max(da.y(), db.y()), cy) + height + 1,
                Math.max(Math.max(da.z(), db.z()), cz) + m);
    }

    private boolean fits(Box box, int ignoreA, int ignoreB) {
        Box grown = box.inflate(GAP);
        for (PlannedRoom r : plan.rooms) {
            if (r.id == ignoreA || r.id == ignoreB) continue;
            if (r.box.intersects(grown)) return false;
        }
        return true;
    }

    /** True when a new room would cut through a tunnel that is already planned. */
    private boolean crossesTunnel(Box box) {
        Box grown = box.inflate(1);
        for (PlannedTunnel t : plan.tunnels) {
            if (!t.box.intersects(grown)) continue;
            int r = t.width / 2 + 1;
            for (double[] p : HiveGeometry.mainPath(t)) {
                int x = (int) Math.floor(p[0]), y = (int) Math.round(p[1]), z = (int) Math.floor(p[2]);
                if (grown.intersects(new Box(x - r, y - 1, z - r, x + r, y + t.height, z + r))) return true;
            }
        }
        return false;
    }

    private boolean underground(PlannedRoom room) {
        Box b = room.box;
        int[][] cols = {{room.cx, room.cz}, {b.minX(), b.minZ()}, {b.minX(), b.maxZ()}, {b.maxX(), b.minZ()}, {b.maxX(), b.maxZ()}};
        for (int[] c : cols) {
            if (settings.surface().topSolidY(c[0], c[1]) - settings.minCover() < b.maxY()) return false;
        }
        return true;
    }

    /** True when the tunnel's path stays out of every room except the two it joins. */
    private boolean tunnelClear(PlannedTunnel t, int roomA, int roomB, Box extraRoom) {
        int r = t.width / 2 + 1;
        for (double[] p : HiveGeometry.mainPath(t)) {
            int x = (int) Math.floor(p[0]), y = (int) Math.round(p[1]), z = (int) Math.floor(p[2]);
            Box probe = new Box(x - r, y - 1, z - r, x + r, y + t.height, z + r);
            for (PlannedRoom room : plan.rooms) {
                if (room.id == roomA || room.id == roomB) continue;
                if (room.box.intersects(probe)) return false;
            }
            if (extraRoom != null && roomB < 0 && extraRoom.intersects(probe)) return false;
        }
        return true;
    }

    private void placeEntrance(int tier) {
        List<PlannedRoom> candidates = new ArrayList<>();
        for (PlannedRoom r : plan.rooms) {
            if (r.tier > tier || r.type == RoomType.QUEEN_CHAMBER || r.type == RoomType.CORE_CHAMBER) continue;
            candidates.add(r);
        }
        if (candidates.isEmpty()) candidates.add(plan.queen());
        // Keep the queen away from the way in: entrances open from rooms far from her (counted in rooms
        // walked through), and among those from the shallowest, where the ramp is shortest.
        int[] hops = hopsFromQueen();
        int maxHops = 0;
        for (PlannedRoom r : candidates) maxHops = Math.max(maxHops, hops[r.id]);
        int minHops = Math.min(MIN_ENTRANCE_HOPS, maxHops);
        candidates.removeIf(r -> hops[r.id] < minHops);
        // Farthest rooms first, in bands of two hops, shallowest first within a band. (Treating rooms one hop
        // apart as equal is not transitive and made the sort throw for about 1 hive in 650.)
        candidates.sort((a, b) -> hops[a.id] / 2 != hops[b.id] / 2
                ? Integer.compare(hops[b.id] / 2, hops[a.id] / 2)
                : Integer.compare(depthBelowSurface(a), depthBelowSurface(b)));
        int limit = Math.min(candidates.size(), 8);
        for (int i = 0; i < limit; i++) {
            PlannedRoom room = candidates.get(i);
            int start = rnd.nextInt(4);
            for (int k = 0; k < 4; k++) {
                int face = (start + k) % 4;
                if (room.usedFaces[face]) continue;
                if (tryRamp(room, face, tier)) return;
            }
        }
        plan.skippedRooms++;
    }

    /** How many tunnels away from the queen chamber each room is. */
    private int[] hopsFromQueen() {
        int[] hops = new int[plan.rooms.size()];
        java.util.Arrays.fill(hops, Integer.MAX_VALUE / 2);
        hops[0] = 0;
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        queue.add(0);
        while (!queue.isEmpty()) {
            int at = queue.poll();
            for (PlannedTunnel t : plan.tunnels) {
                if (t.entrance) continue;
                int other = t.roomA == at ? t.roomB : t.roomB == at ? t.roomA : -1;
                if (other >= 0 && hops[other] > hops[at] + 1) {
                    hops[other] = hops[at] + 1;
                    queue.add(other);
                }
            }
        }
        return hops;
    }

    private int depthBelowSurface(PlannedRoom r) {
        return settings.surface().topSolidY(r.cx, r.cz) - r.floorY;
    }

    private boolean tryRamp(PlannedRoom room, int face, int tier) {
        int[] n = PlannedRoom.faceNormal(face);
        Door door = doorOn(room, face, rnd.nextInt(3) - 1);
        int maxLen = 140;
        for (int d = 6; d <= maxLen; d++) {
            int x = door.x() + n[0] * d, z = door.z() + n[1] * d;
            double floor = door.y() + d * RAMP_SLOPE;
            int top = settings.surface().topSolidY(x, z);
            if (floor >= top) {
                if (settings.waterSurface().topSolidY(x, z) > top) return false;
                int moundRadius = 2 + tier;
                int resinRadius = (int) Math.round((6 + tier * 5) * Math.sqrt(settings.sizeMultiplier()));
                Door exit = new Door(x, top, z, n[0], n[1]);
                int ctrlX = (door.x() + x) / 2, ctrlZ = (door.z() + z) / 2;
                int ctrlY = (door.y() + top) / 2;
                int width = tier >= 3 ? 7 : 5, height = width == 7 ? 6 : 5;
                int reachOut = Math.max(resinRadius, moundRadius + 3) + 1;
                Box box = pathBox(door, exit, ctrlX, ctrlY, ctrlZ, width, height)
                        .encapsulate(corridorBox(room, door, width, height))
                        .encapsulate(new Box(x - reachOut, top - 10, z - reachOut,
                                x + reachOut, top + moundRadius + 10, z + reachOut));
                PlannedTunnel t = new PlannedTunnel(plan.tunnels.size(), tier, rnd.nextLong(), room.id, -1, door, exit,
                        ctrlX, ctrlY, ctrlZ, width, height, true, false, moundRadius, resinRadius, box);
                if (!tunnelClear(t, room.id, -1, null)) return false;
                room.usedFaces[face] = true;
                room.doors.add(door);
                plan.tunnels.add(t);
                return true;
            }
        }
        return false;
    }
}
