package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.hive.plan.PlannedTunnel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChorusFlowerBlock;
import net.minecraft.world.level.block.EndRodBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The End city of a tier 5 hive: a floating end stone island over the middle of the fortress ring, high above
 * its towers, with purpur towers on it and a main tower that holds an elytra. A purpur shaft with a ladder
 * climbs to it from the ground inside the walls, so players have to breach the fortress to reach it.
 * <p>
 * The layout is worked out from the hive plan alone; only the island's height is measured in the world, once,
 * by the core (see {@link #measureTop}).
 */
public final class HiveEndCity {
    /** Island radius in blocks. The fortress ring is at least 40, so the island always sits inside it. */
    public static final int RADIUS = 28;
    public static final int MAIN_HALF = 4, SAT_HALF = 3;
    /** Blocks between tower floors. */
    public static final int STOREY = 6;
    private static final int CHORUS_PLANTS = 10;

    public final int cx, cz;
    /** Main tower storeys. */
    public final int mainStoreys;
    /** Satellite towers: {x, z, storeys}. */
    public final List<int[]> satellites = new ArrayList<>();
    /** Island columns: {x, z, depth below the top}. */
    public final List<int[]> island = new ArrayList<>();
    public final int stalkX, stalkZ;
    public final int maxDepth;
    private final long seed;

    public HiveEndCity(HivePlan plan, HivePerimeter perimeter, int spireX, int spireZ, boolean hasSpire) {
        this.seed = plan.seed ^ 0x3E9D5C17A04B6F21L;
        Random rnd = new Random(seed);
        cx = (int) Math.round(perimeter.centerX);
        cz = (int) Math.round(perimeter.centerZ);
        mainStoreys = 6 + rnd.nextInt(2);
        double s1 = rnd.nextDouble() * 6.3, s2 = rnd.nextDouble() * 6.3;
        int deepest = 0;
        for (int dx = -RADIUS - 4; dx <= RADIUS + 4; dx++) {
            for (int dz = -RADIUS - 4; dz <= RADIUS + 4; dz++) {
                double d = Math.hypot(dx, dz);
                double a = Math.atan2(dz, dx);
                double edge = RADIUS + 2.5 * Math.sin(3 * a + s1) + 1.5 * Math.sin(5 * a + s2);
                if (d > edge) continue;
                double f = d / edge;
                int depth = 2 + (int) ((1 - f * f) * RADIUS * 0.55) + (int) (Math.floorMod((dx * 73856093) ^ (dz * 19349663), 3) / 2);
                deepest = Math.max(deepest, depth);
                island.add(new int[]{cx + dx, cz + dz, depth});
            }
        }
        maxDepth = deepest;
        int count = 4 + rnd.nextInt(2);
        double offset = rnd.nextDouble() * 2 * Math.PI;
        for (int i = 0; i < count; i++) {
            double a = offset + i * 2 * Math.PI / count + (rnd.nextDouble() - 0.5) * 0.3;
            int ring = 16 + rnd.nextInt(3);
            satellites.add(new int[]{cx + (int) Math.round(Math.cos(a) * ring), cz + (int) Math.round(Math.sin(a) * ring), 3 + rnd.nextInt(2)});
        }
        // The climb up: a spot on the ground clear of the fortress towers, the spire and the entrance mounds.
        int bestX = cx + 12, bestZ = cz, best = Integer.MIN_VALUE;
        for (int ring : new int[]{9, 12, 22, 24}) {
            for (int k = 0; k < 32; k++) {
                double a = k * 2 * Math.PI / 32;
                int x = cx + (int) Math.round(Math.cos(a) * ring), z = cz + (int) Math.round(Math.sin(a) * ring);
                if (Math.max(Math.abs(x - cx), Math.abs(z - cz)) <= MAIN_HALF + 2) continue;
                boolean onSatellite = false;
                for (int[] s : satellites) if (Math.max(Math.abs(x - s[0]), Math.abs(z - s[1])) <= SAT_HALF + 2) onSatellite = true;
                if (onSatellite) continue;
                int score = 1000;
                for (int[] t : perimeter.towers)
                    score = Math.min(score, Math.max(Math.abs(x - t[0]), Math.abs(z - t[1])) - HivePerimeter.TOWER_REACH);
                if (hasSpire) score = Math.min(score, Math.max(Math.abs(x - spireX), Math.abs(z - spireZ)) - HiveBuilder.SPIRE_REACH);
                for (PlannedTunnel t : plan.tunnels)
                    if (t.entrance) score = Math.min(score, (int) Math.hypot(x - t.doorB.x(), z - t.doorB.z()) - t.moundRadius);
                if (score > best) {
                    best = score;
                    bestX = x;
                    bestZ = z;
                }
            }
        }
        stalkX = bestX;
        stalkZ = bestZ;
    }

    public int mainHeight() {
        return mainStoreys * STOREY;
    }

    /** Number of build jobs after the island: paths, satellites, main tower, stalk, chorus. */
    public int jobs() {
        return 1 + satellites.size() + 3;
    }

    /** True if every chunk under the island is loaded. */
    public boolean loaded(ServerLevel level) {
        for (int x = (cx - RADIUS - 4) >> 4; x <= (cx + RADIUS + 4) >> 4; x++)
            for (int z = (cz - RADIUS - 4) >> 4; z <= (cz + RADIUS + 4) >> 4; z++)
                if (!level.hasChunk(x, z)) return false;
        return true;
    }

    /**
     * The island's top surface: high enough that its underside clears everything under it (fortress towers,
     * the spire, trees, hills) by a few blocks, and low enough that the main tower fits under the build limit.
     */
    public int measureTop(ServerLevel level) {
        int highest = level.getMinBuildHeight();
        for (int[] c : island) {
            if (Math.floorMod(c[0], 2) != 0 || Math.floorMod(c[1], 2) != 0) continue;
            highest = Math.max(highest, level.getHeight(Heightmap.Types.WORLD_SURFACE, c[0], c[1]) + c[2]);
        }
        int top = highest + 5;
        return Math.min(top, level.getMaxBuildHeight() - mainHeight() - 6);
    }

    public boolean contains(int x, int y, int z, int top) {
        if (Math.abs(x - stalkX) <= 1 && Math.abs(z - stalkZ) <= 1 && y <= top) return true;
        return Math.hypot(x - cx, z - cz) <= RADIUS + 5 && y >= top - maxDepth - 1 && y <= top + mainHeight() + 4;
    }

    // ------------------------------------------------------------------ building

    private static void set(ServerLevel level, int x, int y, int z, BlockState state) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return;
        level.setBlock(new BlockPos(x, y, z), state, Block.UPDATE_CLIENTS);
    }

    public void buildIslandColumn(ServerLevel level, int[] c, int top) {
        BlockState stone = Blocks.END_STONE.defaultBlockState();
        for (int y = top - c[2] + 1; y <= top; y++) set(level, c[0], y, c[1], stone);
    }

    /** End stone brick walks from every satellite tower to the main tower. */
    public void buildPaths(ServerLevel level, int top) {
        BlockState brick = Blocks.END_STONE_BRICKS.defaultBlockState();
        for (int[] s : satellites) {
            int steps = (int) Math.ceil(Math.hypot(s[0] - cx, s[1] - cz)) * 2;
            for (int i = 0; i <= steps; i++) {
                double t = i / (double) steps;
                int x = (int) Math.round(cx + (s[0] - cx) * t), z = (int) Math.round(cz + (s[1] - cz) * t);
                for (int dx = -1; dx <= 1; dx++)
                    for (int dz = -1; dz <= 1; dz++)
                        if (level.getBlockState(new BlockPos(x + dx, top, z + dz)).is(Blocks.END_STONE)) set(level, x + dx, top, z + dz, brick);
            }
        }
    }

    public void buildSatellite(ServerLevel level, int index, int top) {
        int[] s = satellites.get(index);
        Random rnd = new Random(seed + index * 31L);
        tower(level, s[0], s[1], top, SAT_HALF, s[2], rnd);
        int roomFloor = top + (s[2] - 1) * STOREY;
        chest(level, new BlockPos(s[0] + SAT_HALF - 1, roomFloor + 1, s[1] + SAT_HALF - 1), rnd);
    }

    public void buildMain(ServerLevel level, int top) {
        Random rnd = new Random(seed + 977L);
        tower(level, cx, cz, top, MAIN_HALF, mainStoreys, rnd);
        int f = top + (mainStoreys - 1) * STOREY;
        chest(level, new BlockPos(cx - 3, f + 1, cz + 3), rnd);
        chest(level, new BlockPos(cx + 3, f + 1, cz + 3), rnd);
        set(level, cx - 3, f + 1, cz + 1, Blocks.PURPUR_PILLAR.defaultBlockState());
        set(level, cx - 3, f + 2, cz + 1, Blocks.DRAGON_HEAD.defaultBlockState());
        BlockPos barrelPos = new BlockPos(cx - 3, f + 1, cz - 1);
        set(level, barrelPos.getX(), barrelPos.getY(), barrelPos.getZ(), Blocks.BARREL.defaultBlockState());
        if (level.getBlockEntity(barrelPos) instanceof BarrelBlockEntity barrel) {
            List<ItemStack> loot = HiveLoot.rollList(InfestationConfig.END_CITY_LOOT.get(), InfestationConfig.END_CITY_BARREL_ROLLS.get(), rnd);
            for (int i = 0; i < loot.size() && i < barrel.getContainerSize(); i++) barrel.setItem(i, loot.get(i));
        }
        // The prize: an elytra on the east wall of the top room, as in a vanilla End ship.
        ItemFrame frame = new ItemFrame(level, new BlockPos(cx + MAIN_HALF - 1, f + 2, cz), Direction.WEST);
        frame.setItem(new ItemStack(Items.ELYTRA), false);
        level.addFreshEntity(frame);
    }

    /** The shaft up from the ground inside the walls, with a ladder, coming out on the island's top. */
    public void buildStalk(ServerLevel level, int top) {
        // Measured from under the island: from above, the island itself would read as the ground.
        int ground = groundY(level, stalkX, stalkZ, top - maxDepth - 2);
        BlockState wall = Blocks.PURPUR_BLOCK.defaultBlockState();
        BlockState pillar = Blocks.PURPUR_PILLAR.defaultBlockState();
        BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH);
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                set(level, stalkX + dx, ground, stalkZ + dz, Blocks.END_STONE_BRICKS.defaultBlockState());
        for (int y = ground + 1; y <= top; y++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) set(level, stalkX, y, stalkZ, ladder);
                    else if (dx != 0 && dz != 0) set(level, stalkX + dx, y, stalkZ + dz, pillar);
                    else if (dx == 0 && dz == 1 && y <= ground + 2) set(level, stalkX, y, stalkZ + 1, Blocks.AIR.defaultBlockState());
                    else set(level, stalkX + dx, y, stalkZ + dz, wall);
                }
            }
        }
        set(level, stalkX - 1, top + 1, stalkZ - 1, Blocks.END_ROD.defaultBlockState());
        set(level, stalkX + 1, top + 1, stalkZ - 1, Blocks.END_ROD.defaultBlockState());
    }

    public void buildChorus(ServerLevel level, int top) {
        Random rnd = new Random(seed + 4242L);
        int placed = 0;
        for (int attempt = 0; attempt < 80 && placed < CHORUS_PLANTS; attempt++) {
            int[] c = island.get(rnd.nextInt(island.size()));
            if (Math.max(Math.abs(c[0] - cx), Math.abs(c[1] - cz)) <= MAIN_HALF + 4) continue;
            if (Math.max(Math.abs(c[0] - stalkX), Math.abs(c[1] - stalkZ)) <= 4) continue;
            boolean near = false;
            for (int[] s : satellites) if (Math.max(Math.abs(c[0] - s[0]), Math.abs(c[1] - s[1])) <= SAT_HALF + 4) near = true;
            if (near) continue;
            BlockPos ground = new BlockPos(c[0], top, c[1]);
            if (!level.getBlockState(ground).is(Blocks.END_STONE) || !level.isEmptyBlock(ground.above())) continue;
            ChorusFlowerBlock.generatePlant(level, ground.above(), level.getRandom(), 8);
            placed++;
        }
    }

    private void tower(ServerLevel level, int x, int z, int base, int half, int storeys, Random rnd) {
        int height = storeys * STOREY;
        BlockState wall = Blocks.PURPUR_BLOCK.defaultBlockState();
        BlockState pillar = Blocks.PURPUR_PILLAR.defaultBlockState();
        BlockState glass = Blocks.MAGENTA_STAINED_GLASS.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH);
        int ladderZ = z - half + 1;
        // A footing under the walls, so the tower doesn't overhang where the island thins out.
        for (int dx = -half; dx <= half; dx++)
            for (int dz = -half; dz <= half; dz++)
                for (int y = base - 3; y < base; y++) set(level, x + dx, y, z + dz, Blocks.END_STONE_BRICKS.defaultBlockState());
        for (int y = base; y <= base + height; y++) {
            int rel = y - base;
            boolean floor = rel % STOREY == 0;
            for (int dx = -half; dx <= half; dx++) {
                for (int dz = -half; dz <= half; dz++) {
                    boolean edgeX = Math.abs(dx) == half, edgeZ = Math.abs(dz) == half;
                    BlockState state;
                    if (edgeX && edgeZ) state = pillar;
                    else if (edgeX || edgeZ) {
                        boolean door = dz == half && dx == 0 && (rel == 1 || rel == 2);
                        boolean window = !floor && rel % STOREY == 3 && (dx == 0 || dz == 0);
                        state = door ? air : window ? glass : wall;
                    } else if (dx == 0 && z + dz == ladderZ && rel > 0) state = ladder;
                    else state = floor ? wall : air;
                    set(level, x + dx, y, z + dz, state);
                }
            }
        }
        // Lights, and a crenellated top with end rods on the corners.
        for (int s = 0; s < storeys; s++) {
            BlockState rod = Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.DOWN);
            set(level, x - half + 1, base + s * STOREY + STOREY - 1, z + half - 1, rod);
        }
        int roof = base + height;
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                if (Math.abs(dx) != half && Math.abs(dz) != half) continue;
                if (Math.floorMod(dx + dz, 2) == 0) set(level, x + dx, roof + 1, z + dz, wall);
            }
        }
        for (int sx = -1; sx <= 1; sx += 2)
            for (int sz = -1; sz <= 1; sz += 2)
                set(level, x + sx * half, roof + 2, z + sz * half, Blocks.END_ROD.defaultBlockState());
    }

    private static void chest(ServerLevel level, BlockPos pos, Random rnd) {
        level.setBlock(pos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
        RandomizableContainer.setBlockEntityLootTable(level, level.getRandom(), pos, BuiltInLootTables.END_CITY_TREASURE);
    }

    /** The top solid ground block at or below {@code below}, looking past trees and plants. */
    private static int groundY(ServerLevel level, int x, int z, int below) {
        int start = Math.min(below, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, start, z);
        while (p.getY() > level.getMinBuildHeight()) {
            BlockState s = level.getBlockState(p);
            if (s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || !s.blocksMotion()) p.move(0, -1, 0);
            else break;
        }
        return p.getY();
    }

    @Nullable
    public static HiveEndCity of(@Nullable HivePlan plan, @Nullable HivePerimeter perimeter, int spireX, int spireZ, boolean hasSpire) {
        return plan == null || perimeter == null ? null : new HiveEndCity(plan, perimeter, spireX, spireZ, hasSpire);
    }
}
