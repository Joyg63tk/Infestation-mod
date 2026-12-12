package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.block.HiveWallBlock;
import com.joyg63tk.jginfest.hive.plan.Box;
import com.joyg63tk.jginfest.hive.plan.CityPlanner;
import com.joyg63tk.jginfest.hive.plan.HiveGeometry;
import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.hive.plan.PlannedRoom;
import com.joyg63tk.jginfest.hive.plan.PlannedTunnel;
import com.joyg63tk.jginfest.hive.plan.RoomType;
import com.joyg63tk.jginfest.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndRodBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The End city of a tier 5 hive: the hive turned upside down, rising from the ground inside the fortress walls
 * (see {@link CityPlanner}). Its rooms and tunnels are built like the hive's own, with the same resin and
 * chitin, but dressed in End blocks instead of Nether ones. Purpur holds it up: beams and posts cradle every
 * room and run down to the ground, and legs prop up the tunnels. Chitin spikes jut from the roofs, and a tall
 * spire crowns the summit, where the elytra is kept.
 */
public final class HiveEndCity {
    /** Room for the summit's spire above the highest room. */
    public static final int CROWN = 30;
    private static final long SALT = 0x3E9D5C17A04B6F21L;
    /** Purpur legs reach down at most this far. */
    private static final int MAX_LEG = 160;
    /** Spacing of purpur legs under tunnels, in path samples (about 0.4 blocks each). */
    private static final int LEG_EVERY = 16;

    private static final BlockState PILLAR = Blocks.PURPUR_PILLAR.defaultBlockState();
    private static final BlockState PURPUR = Blocks.PURPUR_BLOCK.defaultBlockState();

    public final HivePlan plan;
    public final int groundY;
    public final int radius;
    @Nullable
    private Set<Long> open;
    @Nullable
    private Set<Long> roomOpen;

    private HiveEndCity(HivePlan plan, int groundY) {
        this.plan = plan;
        this.groundY = groundY;
        this.radius = CityPlanner.radius(plan);
    }

    /** The city planned for a hive, from the hive's seed, with its middle at x, z. Null if no layout fits. */
    @Nullable
    public static HiveEndCity plan(long hiveSeed, int x, int groundY, int z) {
        HivePlan plan = CityPlanner.plan(hiveSeed ^ SALT, x, groundY, z);
        return plan == null ? null : new HiveEndCity(plan, groundY);
    }

    /** {radius, height including the crown} of a hive's city, which don't depend on where it stands. */
    public static int[] sizeFor(long hiveSeed) {
        HivePlan plan = CityPlanner.plan(hiveSeed ^ SALT, 0, 0, 0);
        return plan == null ? new int[]{0, 0} : new int[]{CityPlanner.radius(plan), CityPlanner.height(plan, 0) + CROWN};
    }

    public int rooms() {
        return plan.rooms.size();
    }

    public int tunnels() {
        return plan.tunnels.size();
    }

    public Box roomBox(int i) {
        return plan.rooms.get(i).box;
    }

    public Box tunnelBox(int i) {
        return plan.tunnels.get(i).box;
    }

    public boolean contains(int x, int y, int z) {
        if (Math.hypot(x - plan.originX, z - plan.originZ) > radius + 4) return false;
        for (PlannedRoom r : plan.rooms) if (r.box.inflate(3).contains(x, y, z)) return true;
        for (PlannedTunnel t : plan.tunnels) if (t.box.inflate(2).contains(x, y, z)) return true;
        return false;
    }

    /** Every air position inside the city's rooms and tunnels, which tunnel walls must not fill. */
    private Set<Long> openSpace() {
        if (open == null) {
            Set<Long> out = new HashSet<>();
            for (PlannedRoom r : plan.rooms) out.addAll(HiveGeometry.roomShape(r, 4).interior);
            roomOpen = new HashSet<>(out);
            for (PlannedTunnel t : plan.tunnels) {
                PlannedRoom a = plan.rooms.get(t.roomA);
                PlannedRoom b = t.roomB < 0 ? null : plan.rooms.get(t.roomB);
                int depthA = HiveGeometry.corridorDepth(a, t.doorA, 4);
                int depthB = b == null ? 0 : HiveGeometry.corridorDepth(b, t.doorB, 4);
                out.addAll(HiveGeometry.tunnelShape(t, depthA, depthB).tube);
            }
            open = out;
        }
        return open;
    }

    /** The open-space set is only needed while building. */
    public void finished() {
        open = null;
        roomOpen = null;
    }

    private HiveBuilder builder(ServerLevel level, Box box) {
        Set<Long> space = openSpace();
        Set<Long> rooms = roomOpen;
        BoundingBox clip = new BoundingBox(box.minX(), Math.max(level.getMinBuildHeight(), box.minY()), box.minZ(),
                box.maxX(), Math.min(level.getMaxBuildHeight() - 1, box.maxY()), box.maxZ());
        return HiveBuilder.runtime(level, clip, 4).endCity(space::contains, rooms::contains);
    }

    public void buildRoom(ServerLevel level, int i) {
        PlannedRoom room = plan.rooms.get(i);
        builder(level, room.box.inflate(3)).buildRoom(room);
    }

    public void buildTunnel(ServerLevel level, int i) {
        PlannedTunnel t = plan.tunnels.get(i);
        PlannedRoom a = plan.rooms.get(t.roomA);
        PlannedRoom b = t.roomB < 0 ? null : plan.rooms.get(t.roomB);
        builder(level, t.box.inflate(3)).buildTunnel(t, a, b);
    }

    // ------------------------------------------------------------------ purpur scaffolding and spikes

    private static void putAir(ServerLevel level, BlockPos.MutableBlockPos p, int x, int y, int z, BlockState state) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return;
        p.set(x, y, z);
        if (!level.getBlockState(p).isAir()) return;
        level.setBlock(p, state, Block.UPDATE_CLIENTS);
    }

    /** True where a tendril may grow: air or something soft like grass, never fluids. */
    private static boolean open(ServerLevel level, BlockPos.MutableBlockPos p, int x, int y, int z) {
        if (y <= level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return false;
        BlockState s = level.getBlockState(p.set(x, y, z));
        return (s.isAir() || s.canBeReplaced()) && s.getFluidState().isEmpty();
    }

    private static void place(ServerLevel level, BlockPos.MutableBlockPos p, int x, int y, int z, BlockState state) {
        if (open(level, p, x, y, z)) level.setBlock(p.set(x, y, z), state, Block.UPDATE_CLIENTS);
    }

    /**
     * A purpur tendril, grown one block at a time from x, y, z, down ({@code dy} -1) to the ground or up
     * ({@code dy} 1) for {@code length} blocks. It never runs straight: some coil in a widening spiral, others
     * zigzag, jerking sideways every few blocks. Every sideways move also fills the block it moves from, so
     * the tendril stays one connected piece. A downward tendril ends in a spread of roots.
     */
    private static void tendril(ServerLevel level, BlockPos.MutableBlockPos p, int x, int y, int z, int dy, int length, Random rnd) {
        boolean spiral = rnd.nextBoolean();
        double angle = rnd.nextDouble() * Math.PI * 2, turn = (rnd.nextBoolean() ? 1 : -1) * (0.35 + rnd.nextDouble() * 0.3);
        int ox = 0, oz = 0, zigX = rnd.nextBoolean() ? 1 : -1, zigZ = rnd.nextBoolean() ? 1 : -1, nextJerk = 2 + rnd.nextInt(3);
        for (int i = 0; i < length; i++) {
            int yy = y + dy * i;
            int nx, nz;
            if (spiral) {
                double r = Math.min(2.6, 0.4 * i) + 0.015 * i;
                angle += turn;
                nx = (int) Math.round(Math.cos(angle) * r);
                nz = (int) Math.round(Math.sin(angle) * r);
            } else {
                nx = ox;
                nz = oz;
                if (i >= nextJerk) {
                    nextJerk = i + 2 + rnd.nextInt(4);
                    if (Math.abs(ox + zigX) > 3 || rnd.nextInt(4) == 0) zigX = -zigX;
                    if (Math.abs(oz + zigZ) > 3 || rnd.nextInt(4) == 0) zigZ = -zigZ;
                    if (rnd.nextBoolean()) nx += zigX;
                    else nz += zigZ;
                }
            }
            // It starts inside the beams it hangs from; past them, anything solid ends it.
            if (i >= 3 && !open(level, p, x + nx, yy, z + nz)) {
                if (dy < 0) roots(level, p, x + ox, yy + 1, z + oz, rnd);
                else place(level, p, x + ox, yy, z + oz, Blocks.END_ROD.defaultBlockState());
                return;
            }
            // Step sideways one axis at a time, filling the corner, so no gap opens between the blocks.
            while (ox != nx || oz != nz) {
                place(level, p, x + ox, yy, z + oz, PURPUR);
                if (ox != nx) ox += Integer.signum(nx - ox);
                else oz += Integer.signum(nz - oz);
            }
            place(level, p, x + ox, yy, z + oz, PILLAR);
        }
        if (dy > 0) place(level, p, x + ox, y + length, z + oz, Blocks.END_ROD.defaultBlockState());
    }

    /** Where a tendril meets the ground: a few purpur roots splayed over it. */
    private static void roots(ServerLevel level, BlockPos.MutableBlockPos p, int x, int y, int z, Random rnd) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (rnd.nextInt(3) == 0) continue;
            int len = 1 + rnd.nextInt(2);
            for (int k = 1; k <= len; k++) place(level, p, x + d.getStepX() * k, y, z + d.getStepZ() * k, PURPUR);
        }
    }

    /** A purpur leg from y down to the ground, twisting as it goes. */
    private static void leg(ServerLevel level, BlockPos.MutableBlockPos p, int x, int y, int z, Random rnd) {
        tendril(level, p, x, y, z, -1, MAX_LEG, rnd);
    }

    /** A beam under a room's floor from one point to another, sagging and rising in a slow wave. */
    private static void beam(ServerLevel level, BlockPos.MutableBlockPos p, int x0, int z0, int x1, int z1, int y, Random rnd) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(z1 - z0));
        double phase = rnd.nextDouble() * Math.PI * 2;
        int prev = Integer.MIN_VALUE;
        for (int k = 0; k <= steps; k++) {
            int x = x0 + (steps == 0 ? 0 : (x1 - x0) * k / steps), z = z0 + (steps == 0 ? 0 : (z1 - z0) * k / steps);
            int yy = y - (int) Math.round(Math.abs(Math.sin(k * 0.45 + phase)) * 2);
            if (prev != Integer.MIN_VALUE)
                for (int fill = Math.min(prev, yy) + 1; fill < Math.max(prev, yy); fill++) putAir(level, p, x, fill, z, PURPUR);
            if (prev != Integer.MIN_VALUE && prev != yy) putAir(level, p, x, prev, z, PURPUR);
            putAir(level, p, x, yy, z, PURPUR);
            prev = yy;
        }
    }

    /**
     * Purpur cradles the room: beams under its floor, corner posts from the ground up its sides, and legs
     * under its middle. Then chitin spikes break through its roof, and the summit gets its spire.
     */
    public void dressRoom(ServerLevel level, int i) {
        PlannedRoom room = plan.rooms.get(i);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        Box b = room.box;
        int under = room.floorY - RoomType.SHELL - 1;
        int x0 = b.minX() + 1, x1 = b.maxX() - 1, z0 = b.minZ() + 1, z1 = b.maxZ() - 1;
        Random rnd = new Random(room.seed ^ 0x51AB7E0F3C2D9A41L);
        beam(level, p, x0, z0, x1, z0, under, rnd);
        beam(level, p, x0, z1, x1, z1, under, rnd);
        beam(level, p, x0, z0, x0, z1, under, rnd);
        beam(level, p, x1, z0, x1, z1, under, rnd);
        beam(level, p, x0, z0, x1, z1, under, rnd);
        beam(level, p, x0, z1, x1, z0, under, rnd);
        int shoulder = room.floorY + room.innerHeight * 2 / 3;
        for (int[] c : new int[][]{{x0, z0}, {x0, z1}, {x1, z0}, {x1, z1}}) {
            leg(level, p, c[0], under - 1, c[1], rnd);
            // Up the room's side, coiling, and ending in an end rod.
            tendril(level, p, c[0], under, c[1], 1, shoulder - under, rnd);
        }
        leg(level, p, room.cx, under - 1, room.cz, rnd);
        leg(level, p, (x0 + room.cx) / 2, under - 1, (z0 + room.cz) / 2, rnd);
        leg(level, p, (x1 + room.cx) / 2, under - 1, (z1 + room.cz) / 2, rnd);

        if (room.id == 0) crown(level, p, room.cx, room.floorY + room.innerHeight + RoomType.SHELL, room.cz, 18 + rnd.nextInt(9), rnd);
        List<int[]> columns = HiveGeometry.roomShape(room, 4).columns;
        int spikes = 2 + rnd.nextInt(4);
        for (int k = 0; k < spikes && !columns.isEmpty(); k++) {
            int[] col = columns.get(rnd.nextInt(columns.size()));
            if (col[3] > 700) continue;
            spike(level, p, col[0], room.floorY + col[2] + RoomType.SHELL, col[1], 4 + rnd.nextInt(8), rnd);
        }
    }

    /** Legs under a tunnel, every few blocks along it, wherever it hangs in the air. */
    public void dressTunnel(ServerLevel level, int i) {
        PlannedTunnel t = plan.tunnels.get(i);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        List<double[]> path = HiveGeometry.mainPath(t);
        for (int k = LEG_EVERY / 2; k < path.size(); k += LEG_EVERY) {
            double[] pt = path.get(k);
            int x = (int) Math.floor(pt[0]), y = (int) Math.round(pt[1]) - 2, z = (int) Math.floor(pt[2]);
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir()) continue;
            leg(level, p, x, y, z, new Random(t.seed + k));
        }
    }

    private static BlockState chitin() {
        return HiveWallBlock.withTier(ModBlocks.CHITIN_PLATING.get().defaultBlockState(), 4);
    }

    /** A jagged spike: a chitin core leaning a little as it rises, purpur bands, a thick base. */
    private static void spike(ServerLevel level, BlockPos.MutableBlockPos p, int x, int y, int z, int height, Random rnd) {
        BlockState chitin = chitin();
        double lx = (rnd.nextDouble() - 0.5) * 0.5, lz = (rnd.nextDouble() - 0.5) * 0.5;
        for (int h = 0; h < height; h++) {
            int cx = x + (int) Math.round(lx * h), cz = z + (int) Math.round(lz * h);
            putAir(level, p, cx, y + h, cz, h % 4 == 2 ? PURPUR : chitin);
            if (h < height / 3)
                for (Direction d : Direction.Plane.HORIZONTAL) putAir(level, p, cx + d.getStepX(), y + h, cz + d.getStepZ(), chitin);
        }
    }

    /** The summit's spire: wide at the base, narrowing in jagged steps, ribbed with purpur, an end rod on top. */
    private static void crown(ServerLevel level, BlockPos.MutableBlockPos p, int x, int y, int z, int height, Random rnd) {
        BlockState chitin = chitin();
        double phase = rnd.nextDouble() * Math.PI * 2;
        for (int h = 0; h < height; h++) {
            double frac = h / (double) height;
            double r = Math.max(0.6, 3.2 * Math.pow(1 - frac, 0.8) + 0.6 * Math.sin(h * 1.3 + phase));
            int ri = (int) Math.ceil(r);
            for (int dx = -ri; dx <= ri; dx++) {
                for (int dz = -ri; dz <= ri; dz++) {
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if (d > r) continue;
                    putAir(level, p, x + dx, y + h, z + dz, h % 5 == 3 && d > r - 1.2 ? PURPUR : chitin);
                }
            }
        }
        for (int k = 0; k < 4; k++) {
            double a = phase + k * Math.PI / 2;
            int base = y + height / 3 + k * 2;
            for (int step = 1; step <= 5; step++) {
                double out = 2.5 + step * 0.8;
                putAir(level, p, x + (int) Math.round(Math.cos(a) * out), base + step, z + (int) Math.round(Math.sin(a) * out), chitin);
            }
        }
        putAir(level, p, x, y + height, z, Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.UP));
    }
}
