package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.block.HiveDoorBlock;
import com.joyg63tk.jginfest.block.HiveWallBlock;
import com.joyg63tk.jginfest.hive.plan.Door;
import com.joyg63tk.jginfest.hive.plan.HiveGeometry;
import com.joyg63tk.jginfest.hive.plan.HiveGeometry.RoomShape;
import com.joyg63tk.jginfest.hive.plan.HiveGeometry.TunnelShape;
import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.hive.plan.PlannedRoom;
import com.joyg63tk.jginfest.hive.plan.PlannedTunnel;
import com.joyg63tk.jginfest.hive.plan.RoomType;
import com.joyg63tk.jginfest.registry.ModBlocks;
import com.joyg63tk.jginfest.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What a hive does to keep itself whole: it patches holes in the walls, floors and ceilings of its built
 * rooms and tunnels, and when attacked it seals tunnels with hive doors. Everything is worked out from the
 * hive's plan, so a hole made by a player, a cave or another mod's terrain looks the same.
 * <p>
 * The core finds the holes and hands them to its Weavers as repair jobs (see {@link #findMissing}); a
 * Weaver walks to the hole and sets the block with {@link #patch}.
 */
public final class HiveMaintenance {
    private HiveMaintenance() {}

    public static TunnelShape tunnelShape(HivePlan plan, PlannedTunnel t, int tier) {
        PlannedRoom a = plan.rooms.get(t.roomA);
        int depthA = HiveGeometry.corridorDepth(a, t.doorA, tier);
        int depthB = t.roomB >= 0 ? HiveGeometry.corridorDepth(plan.rooms.get(t.roomB), t.doorB, tier) : 0;
        return HiveGeometry.tunnelShape(t, depthA, depthB);
    }

    /**
     * The wall, floor and ceiling blocks of one built room or tunnel that must be there, worked out once and
     * kept by the hive core until the hive changes.
     *
     * @param positions packed positions
     * @param floor     for each position, whether it is a floor (patched with hive resin) or a wall
     */
    public record Targets(long[] positions, boolean[] floor) {}

    /**
     * @param element a room id, or -(tunnel id + 1)
     * @param built   the built elements, in the same coding
     */
    public static Targets targets(HivePlan plan, int tier, int element, Set<Integer> built) {
        List<long[]> targets = new ArrayList<>(); // {pos, isFloor}
        Set<Long> keepOpen = new HashSet<>();
        if (element >= 0) {
            PlannedRoom room = plan.rooms.get(element);
            RoomShape shape = HiveGeometry.roomShape(room, tier);
            keepOpen.addAll(shape.interior);
            for (PlannedTunnel t : plan.tunnels) {
                if ((t.roomA == element || t.roomB == element) && built.contains(-(t.id + 1)))
                    keepOpen.addAll(tunnelShape(plan, t, tier).tube);
            }
            // A cistern's basin is meant to hold water: never patch it with resin.
            if (room.type == RoomType.CISTERN) {
                for (int[] col : shape.columns) {
                    if (!HiveBuilder.cisternWater(room, col)) continue;
                    for (int d = 1; d <= HiveBuilder.CISTERN_DEPTH + 1; d++)
                        keepOpen.add(HiveGeometry.pack(col[0], room.floorY - d, col[1]));
                }
            }
            LinkedHashSet<Long> inner = HiveGeometry.shell(shape.interior);
            LinkedHashSet<Long> both = new LinkedHashSet<>(shape.interior);
            both.addAll(inner);
            for (long p : inner) targets.add(new long[]{p, shape.isInterior(HiveGeometry.x(p), HiveGeometry.y(p) + 1, HiveGeometry.z(p)) ? 1 : 0});
            for (long p : HiveGeometry.shell(both)) targets.add(new long[]{p, 0});
        } else {
            PlannedTunnel t = plan.tunnels.get(-element - 1);
            TunnelShape shape = tunnelShape(plan, t, tier);
            keepOpen.addAll(shape.tube);
            keepOpen.addAll(HiveGeometry.roomShape(plan.rooms.get(t.roomA), tier).interior);
            if (t.roomB >= 0) keepOpen.addAll(HiveGeometry.roomShape(plan.rooms.get(t.roomB), tier).interior);
            for (PlannedTunnel o : plan.tunnels) {
                if (o != t && built.contains(-(o.id + 1)) && o.box.intersects(t.box)) keepOpen.addAll(tunnelShape(plan, o, tier).tube);
            }
            int mouth = t.moundRadius + 3;
            for (long p : HiveGeometry.shell(shape.tube)) {
                int x = HiveGeometry.x(p), y = HiveGeometry.y(p), z = HiveGeometry.z(p);
                // The mouth of an entrance stays open to the surface.
                if (t.entrance && Math.abs(x - t.doorB.x()) <= mouth && Math.abs(z - t.doorB.z()) <= mouth && y >= t.doorB.y() - 1) continue;
                targets.add(new long[]{p, shape.tube.contains(HiveGeometry.pack(x, y + 1, z)) ? 1 : 0});
            }
        }
        List<long[]> kept = new ArrayList<>();
        for (long[] target : targets) if (!keepOpen.contains(target[0])) kept.add(target);
        long[] positions = new long[kept.size()];
        boolean[] floor = new boolean[kept.size()];
        for (int i = 0; i < kept.size(); i++) {
            positions[i] = kept.get(i)[0];
            floor[i] = kept.get(i)[1] == 1;
        }
        return new Targets(positions, floor);
    }

    /**
     * Patches up to {@code budget} missing blocks among the targets.
     *
     * @return how many blocks were placed
     */
    public static int repair(ServerLevel level, Targets targets, int tier, int budget) {
        BlockState floor = ModBlocks.HIVE_RESIN.get().defaultBlockState();
        BlockState wall = HiveWallBlock.withTier(ModBlocks.HARDENED_RESIN.get().defaultBlockState(), tier);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int placed = 0;
        long[] positions = targets.positions();
        for (int i = 0; i < positions.length && placed < budget; i++) {
            long p = positions[i];
            cursor.set(HiveGeometry.x(p), HiveGeometry.y(p), HiveGeometry.z(p));
            if (!level.isLoaded(cursor)) continue;
            BlockState current = level.getBlockState(cursor);
            if (!needsPatch(current)) continue;
            if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(cursor)).isEmpty()) continue;
            level.setBlock(cursor, targets.floor()[i] ? floor : wall, Block.UPDATE_ALL);
            placed++;
        }
        return placed;
    }

    /**
     * Finds up to {@code max} missing blocks among the targets, skipping those already in {@code skip}.
     *
     * @return {packed position, 1 if floor else 0} for each
     */
    public static List<long[]> findMissing(ServerLevel level, Targets targets, int max, Set<BlockPos> skip) {
        List<long[]> out = new ArrayList<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        long[] positions = targets.positions();
        for (int i = 0; i < positions.length && out.size() < max; i++) {
            long p = positions[i];
            cursor.set(HiveGeometry.x(p), HiveGeometry.y(p), HiveGeometry.z(p));
            if (!level.isLoaded(cursor) || skip.contains(cursor)) continue;
            if (!needsPatch(level.getBlockState(cursor))) continue;
            out.add(new long[]{cursor.asLong(), targets.floor()[i] ? 1 : 0});
        }
        return out;
    }

    /**
     * Sets one repair block: hive resin for a floor, hardened resin at the hive's tier for a wall. Nothing is
     * placed if the hole was already filled or something is standing in it.
     *
     * @return true if the block was placed
     */
    public static boolean patch(ServerLevel level, BlockPos pos, boolean isFloor, int tier) {
        if (!level.isLoaded(pos) || !needsPatch(level.getBlockState(pos))) return false;
        if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) return false;
        BlockState state = isFloor ? ModBlocks.HIVE_RESIN.get().defaultBlockState()
                : HiveWallBlock.withTier(ModBlocks.HARDENED_RESIN.get().defaultBlockState(), tier);
        level.setBlock(pos, state, Block.UPDATE_ALL);
        return true;
    }

    /** Open space, plants, snow, fluids and the like: anything a wall could stand in. Player-placed solid blocks stay. */
    public static boolean needsPatch(BlockState state) {
        if (state.is(ModTags.HIVE_BLOCKS)) return false;
        return state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty();
    }

    // ------------------------------------------------------------------ doors

    /**
     * Doors a hive of this tier puts up: {tunnel, which end (0 = A, 1 = B)}. The queen chamber has doors on
     * every tunnel at every tier; entrances get them from tier 2, the treasure stash from tier 3, and every
     * tunnel end at tier 4.
     */
    public static List<int[]> doorSites(HivePlan plan, int tier, Set<Integer> built) {
        List<int[]> sites = new ArrayList<>();
        for (PlannedTunnel t : plan.tunnels) {
            if (!built.contains(-(t.id + 1))) continue;
            if (t.entrance) {
                if (tier >= 2) sites.add(new int[]{t.id, 0});
                continue;
            }
            if (tier >= 4) {
                sites.add(new int[]{t.id, 0});
                sites.add(new int[]{t.id, 1});
                continue;
            }
            PlannedRoom a = plan.rooms.get(t.roomA), b = plan.rooms.get(t.roomB);
            if (isQueen(a) || (tier >= 3 && isKeyRoom(a))) sites.add(new int[]{t.id, 0});
            if (isQueen(b) || (tier >= 3 && isKeyRoom(b))) sites.add(new int[]{t.id, 1});
        }
        return sites;
    }

    /** The queen chamber's doors: the queen's end of every built tunnel into her chamber. */
    public static List<int[]> queenDoorSites(HivePlan plan, Set<Integer> built) {
        List<int[]> sites = new ArrayList<>();
        for (PlannedTunnel t : plan.tunnels) {
            if (t.entrance || !built.contains(-(t.id + 1))) continue;
            if (isQueen(plan.rooms.get(t.roomA))) sites.add(new int[]{t.id, 0});
            if (isQueen(plan.rooms.get(t.roomB))) sites.add(new int[]{t.id, 1});
        }
        return sites;
    }

    /**
     * Fills any empty opening in the queen chamber's doorways with a closed door, so her chamber is always
     * sealed (members pass through doors anyway). Doors already there, open or closed, are left as they are.
     *
     * @return how many door blocks were placed
     */
    public static int sealQueen(ServerLevel level, List<BlockPos> cells, int tier) {
        BlockState closed = HiveWallBlock.withTier(ModBlocks.HIVE_DOOR.get().defaultBlockState(), tier);
        int placed = 0;
        for (BlockPos pos : cells) {
            if (!level.isLoaded(pos)) continue;
            BlockState current = level.getBlockState(pos);
            if (current.getBlock() instanceof HiveDoorBlock || !(current.isAir() || current.canBeReplaced())) continue;
            if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) continue;
            level.setBlock(pos, closed, Block.UPDATE_ALL);
            placed++;
        }
        return placed;
    }

    private static boolean isQueen(PlannedRoom room) {
        return room.type == RoomType.QUEEN_CHAMBER;
    }

    private static boolean isKeyRoom(PlannedRoom room) {
        return room.type == RoomType.QUEEN_CHAMBER || room.type == RoomType.SCAVENGER_STASH;
    }

    /** The tunnel blocks in the plane of a door: the opening where the tunnel leaves the room's box. */
    public static List<BlockPos> doorBlocks(HivePlan plan, int tier, int tunnelId, int end) {
        PlannedTunnel t = plan.tunnels.get(tunnelId);
        Door d = end == 0 ? t.doorA : t.doorB;
        List<BlockPos> out = new ArrayList<>();
        for (long p : tunnelShape(plan, t, tier).tube) {
            int x = HiveGeometry.x(p), y = HiveGeometry.y(p), z = HiveGeometry.z(p);
            boolean inPlane = d.nx() != 0 ? x == d.x() && Math.abs(z - d.z()) <= t.width : z == d.z() && Math.abs(x - d.x()) <= t.width;
            if (inPlane && y >= d.y() - 1 && y <= d.y() + t.height + 1) out.add(new BlockPos(x, y, z));
        }
        return out;
    }

    /**
     * Closes every door of the hive. Empty openings are first filled with open (invisible) door blocks; then a
     * ripple starting in the middle of each opening closes them one after another.
     *
     * @return true if every opening was reached (none had its chunk unloaded)
     */
    public static boolean closeDoors(ServerLevel level, HivePlan plan, int tier, Set<Integer> built) {
        BlockState open = HiveWallBlock.withTier(ModBlocks.HIVE_DOOR.get().defaultBlockState(), tier).setValue(HiveDoorBlock.OPEN, true);
        boolean complete = true;
        for (int[] site : doorSites(plan, tier, built)) {
            List<BlockPos> cells = doorBlocks(plan, tier, site[0], site[1]);
            BlockPos seed = null;
            double best = Double.MAX_VALUE;
            PlannedTunnel t = plan.tunnels.get(site[0]);
            Door d = site[1] == 0 ? t.doorA : t.doorB;
            for (BlockPos pos : cells) {
                if (!level.isLoaded(pos)) {
                    complete = false;
                    continue;
                }
                BlockState current = level.getBlockState(pos);
                boolean door = current.getBlock() instanceof HiveDoorBlock;
                if (!door && (current.isAir() || current.canBeReplaced())) {
                    level.setBlock(pos, open, Block.UPDATE_ALL);
                    door = true;
                    current = open;
                }
                if (!door || !current.getValue(HiveDoorBlock.OPEN)) continue;
                double dist = pos.distToCenterSqr(d.x() + 0.5, d.y() + t.height / 2.0, d.z() + 0.5);
                if (dist < best) {
                    best = dist;
                    seed = pos;
                }
            }
            if (seed != null) HiveDoorBlock.startRipple(level, seed, 1);
        }
        return complete;
    }
}
