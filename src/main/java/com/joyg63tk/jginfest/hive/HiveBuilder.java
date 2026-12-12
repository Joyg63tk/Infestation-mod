package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.HiveWallBlock;
import com.joyg63tk.jginfest.block.ResinCocoonBlock;
import com.joyg63tk.jginfest.block.entity.ResinCocoonBlockEntity;
import com.joyg63tk.jginfest.hive.plan.Door;
import com.joyg63tk.jginfest.hive.plan.HiveGeometry;
import com.joyg63tk.jginfest.hive.plan.HiveGeometry.RoomShape;
import com.joyg63tk.jginfest.hive.plan.HiveGeometry.TunnelShape;
import com.joyg63tk.jginfest.hive.plan.PlannedRoom;
import com.joyg63tk.jginfest.hive.plan.PlannedTunnel;
import com.joyg63tk.jginfest.hive.plan.RoomType;
import com.joyg63tk.jginfest.registry.ModBlocks;
import com.joyg63tk.jginfest.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Turns planned rooms and tunnels into blocks. The same code runs during world generation (one chunk at a
 * time, clipped to that chunk) and at runtime (whole element at once, when a hive grows). To give identical
 * results either way, every random choice comes from the element's own seed or from a position hash, and
 * never depends on what is already in the world; reading the world only decides whether one block is set.
 */
public final class HiveBuilder {
    private static final ResourceKey<LootTable> LARDER_LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.fromNamespaceAndPath("jginfest", "hive/larder"));
    /** Decorations keep this far away from the line between a room's centre and each of its doors. */
    private static final double LANE = 5.0;

    private final WorldGenLevel level;
    private final BoundingBox clip;
    private final int tier;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();

    private final BlockState air = Blocks.AIR.defaultBlockState();
    private final BlockState resin = ModBlocks.HIVE_RESIN.get().defaultBlockState();
    /** Walls carry the hive's tier, which sets how hard they are to break. */
    private final BlockState hardened;
    private final BlockState chitin;
    /** The hive's light source. Kept scarce so hives stay dim. */
    private BlockState light = Blocks.SHROOMLIGHT.defaultBlockState();
    /** Building a tier 5 hive's End city: End theme everywhere, no Nether overgrowth, tunnels walled in the open. */
    private boolean endCity;
    /** In the End city: air that belongs to a room or tunnel and must not be walled over. */
    private java.util.function.LongPredicate openSpace = p -> true;
    /** In the End city: positions inside a room, which tunnels leave alone so room furnishings survive. */
    private java.util.function.LongPredicate roomSpace = p -> false;
    private final BlockState egg = ModBlocks.HIVE_EGG.get().defaultBlockState();
    private final BlockState web = Blocks.COBWEB.defaultBlockState();

    /**
     * @param clip only blocks inside this box are changed (the chunk being generated, or the element's box)
     * @param tier the hive's current tier; decides the queen chamber's size and which loot lists are used
     */
    public HiveBuilder(WorldGenLevel level, BoundingBox clip, int tier) {
        this.level = level;
        this.clip = clip;
        this.tier = Math.max(1, Math.min(4, tier));
        this.hardened = HiveWallBlock.withTier(ModBlocks.HARDENED_RESIN.get().defaultBlockState(), this.tier);
        this.chitin = HiveWallBlock.withTier(ModBlocks.CHITIN_PLATING.get().defaultBlockState(), this.tier);
    }

    /** Players and mobs standing in the build area: no solid block is placed inside them. Empty at world generation. */
    private List<AABB> occupied = List.of();

    /**
     * A builder for a hive that grows while players are around: it never places a solid block inside a player
     * or mob. The gap it leaves is patched by the hive's repair once they move.
     */
    public static HiveBuilder runtime(ServerLevel level, BoundingBox clip, int tier) {
        HiveBuilder builder = new HiveBuilder(level, clip, tier);
        AABB area = new AABB(clip.minX(), clip.minY(), clip.minZ(), clip.maxX() + 1, clip.maxY() + 1, clip.maxZ() + 1);
        List<AABB> boxes = new ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area)) boxes.add(e.getBoundingBox());
        builder.occupied = boxes;
        return builder;
    }

    /**
     * Switches this builder to the End city of a tier 5 hive. {@code openSpace} says which air positions are
     * the inside of the city's rooms and tunnels; tunnel walls go up everywhere else, even in open air.
     */
    public HiveBuilder endCity(java.util.function.LongPredicate openSpace, java.util.function.LongPredicate roomSpace) {
        this.endCity = true;
        this.openSpace = openSpace;
        this.roomSpace = roomSpace;
        this.light = Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState();
        return this;
    }

    private boolean occupied(int x, int y, int z) {
        for (AABB box : occupied) if (box.intersects(x, y, z, x + 1, y + 1, z + 1)) return true;
        return false;
    }

    // ------------------------------------------------------------------ block access

    private boolean canSet(int x, int y, int z) {
        return clip.isInside(x, y, z) && !level.isOutsideBuildHeight(y);
    }

    private void set(int x, int y, int z, BlockState state) {
        if (!canSet(x, y, z)) return;
        cursor.set(x, y, z);
        BlockState current = level.getBlockState(cursor);
        if (current.is(ModBlocks.HIVE_CORE.get()) || current.is(Blocks.BEDROCK)) return;
        if (!occupied.isEmpty() && !state.getCollisionShape(level, cursor).isEmpty() && occupied(x, y, z)) return;
        level.setBlock(cursor, state, Block.UPDATE_CLIENTS);
    }

    private void set(long packed, BlockState state) {
        set(HiveGeometry.x(packed), HiveGeometry.y(packed), HiveGeometry.z(packed), state);
    }

    // ------------------------------------------------------------------ crimson and warped overgrowth

    private static final long OVERGROWTH_SALT = 0x6A09E667F3BCC909L;

    /**
     * Crimson or warped growth creeps through the whole hive in sparse patches. Patches come from a coarse grid
     * over world positions, so one patch can carry on from a room into the tunnel next to it.
     *
     * @return 0 outside a patch, 1 inside a crimson patch, 2 inside a warped patch
     */
    private int overgrowth(int x, int y, int z) {
        if (endCity) return 0;
        double patch = HiveGeometry.hash01(OVERGROWTH_SALT, x >> 2, y >> 2, z >> 2);
        if (patch >= 0.14) return 0;
        return HiveGeometry.hash01(OVERGROWTH_SALT + 1, x >> 3, y >> 3, z >> 3) < 0.5 ? 1 : 2;
    }

    private static BlockState nylium(int kind) {
        return b(kind == 1 ? Blocks.CRIMSON_NYLIUM : Blocks.WARPED_NYLIUM);
    }

    private static BlockState overgrownWall(int kind, double pick) {
        if (kind == 1) return pick < 0.6 ? b(Blocks.NETHER_WART_BLOCK) : b(Blocks.CRIMSON_HYPHAE);
        return pick < 0.6 ? b(Blocks.WARPED_WART_BLOCK) : b(Blocks.WARPED_HYPHAE);
    }

    /** Plants on an open floor block whose ground is nylium: fungus, roots and sprouts, sometimes twisting vines. */
    private void overgrowFloor(int x, int y, int z, double h, int maxVine) {
        BlockState ground = get(x, y - 1, z);
        if (!get(x, y, z).isAir()) return;
        if (ground.is(Blocks.CRIMSON_NYLIUM)) {
            if (h < 0.05) set(x, y, z, b(Blocks.CRIMSON_FUNGUS));
            else if (h < 0.22) set(x, y, z, b(Blocks.CRIMSON_ROOTS));
        } else if (ground.is(Blocks.WARPED_NYLIUM)) {
            if (h < 0.05) set(x, y, z, b(Blocks.WARPED_FUNGUS));
            else if (h < 0.15) set(x, y, z, b(Blocks.WARPED_ROOTS));
            else if (h < 0.25) set(x, y, z, b(Blocks.NETHER_SPROUTS));
            else if (h < 0.28 && maxVine > 0) {
                int len = 1 + (int) ((h - 0.25) / 0.03 * maxVine);
                for (int i = 0; i < len && get(x, y + i, z).isAir(); i++)
                    set(x, y + i, z, b(i == len - 1 || !get(x, y + i + 1, z).isAir() ? Blocks.TWISTING_VINES : Blocks.TWISTING_VINES_PLANT));
            }
        }
    }

    /** Weeping vines hanging from a ceiling block in a crimson patch. */
    private void overgrowCeiling(int x, int y, int z, int maxLen, double h) {
        if (!get(x, y, z).isAir() || !sturdy(x, y + 1, z, Direction.DOWN)) return;
        int len = 1 + (int) (h * maxLen);
        for (int i = 0; i < len; i++) {
            if (!get(x, y - i - 1, z).isAir() && i < len - 1) len = i + 1;
            set(x, y - i, z, b(i == len - 1 ? Blocks.WEEPING_VINES : Blocks.WEEPING_VINES_PLANT));
        }
    }

    private BlockState get(int x, int y, int z) {
        return level.getBlockState(cursor.set(x, y, z));
    }

    // ------------------------------------------------------------------ rooms

    /** Builds a room: carves its dome, seals it with a resin shell, then decorates it by type. */
    public void buildRoom(PlannedRoom room) {
        buildRoom(room, 0);
    }

    /**
     * Builds a room. With {@code oldTier} above 0 the room already stands at that tier's size and is only
     * enlarged: the space it gains is carved and walled, while everything inside the old room (decoration, the
     * core, anything players placed or broke) is left as it is.
     */
    public void buildRoom(PlannedRoom room, int oldTier) {
        RoomShape old = oldTier > 0 ? HiveGeometry.roomShape(room, oldTier) : null;
        RoomShape shape = HiveGeometry.roomShape(room, tier);
        LinkedHashSet<Long> inner = HiveGeometry.shell(shape.interior);
        LinkedHashSet<Long> both = new LinkedHashSet<>(shape.interior);
        both.addAll(inner);
        LinkedHashSet<Long> outer = HiveGeometry.shell(both);
        long seed = room.seed;

        for (long p : shape.interior) if (old == null || !old.interior.contains(p)) set(p, air);
        BlockState outerState = tier >= 3 ? chitin : hardened;
        for (long p : outer) set(p, outerState);
        LinkedHashSet<Long> sealed = new LinkedHashSet<>(both);
        sealed.addAll(outer);
        thicken(sealed, outerState);
        RoomTheme theme = endCity ? RoomTheme.END : RoomTheme.of(room.type, tier);
        for (long p : inner) {
            int x = HiveGeometry.x(p), y = HiveGeometry.y(p), z = HiveGeometry.z(p);
            double h = HiveGeometry.hash01(seed, x, y, z);
            double pick = HiveGeometry.hash01(seed ^ 0x9E3779B97F4A7C15L, x, y, z);
            BlockState state;
            int growth = overgrowth(x, y, z);
            if (shape.isInterior(x, y + 1, z)) {                                                     // floor
                state = growth > 0 && pick < 0.75 ? nylium(growth) : (h < 0.12 ? resin : themeFloor(theme, pick));
            } else if (shape.isInterior(x, y - 1, z)) {                                              // ceiling
                state = h < 0.012 ? light : (growth > 0 && pick < 0.5 ? overgrownWall(growth, pick / 0.5)
                        : (h < 0.1 ? hardened : themeCeiling(theme, pick)));
            } else {                                                                                  // wall
                state = h < 0.006 ? light : (growth > 0 && pick < 0.4 ? overgrownWall(growth, pick / 0.4)
                        : (h < 0.2 ? resin : (h < 0.32 ? hardened : themeWall(theme, pick))));
            }
            set(p, state);
        }

        if (old != null) {
            // The hive evolved and the queen chamber grew: she lays a fresh clutch of brood sacks.
            if (room.type == RoomType.QUEEN_CHAMBER) new Decor(room, shape, theme).broodSacks();
            return;
        }
        Decor d = new Decor(room, shape, theme);
        if (endCity) {
            d.endRoom();
            d.themeDecor();
            if (room.type == RoomType.CISTERN) d.cisternPool();
            return;
        }
        switch (room.type) {
            case QUEEN_CHAMBER -> d.queen();
            case CORE_CHAMBER -> d.core();
            case BROOD_CHAMBER -> d.brood();
            case MUSHROOM_FARM -> d.mushroomFarm();
            case LARDER -> d.larder();
            case GUARD_POST -> d.guardPost();
            case TUNNEL_JUNCTION -> d.junction();
            case GRAZER_PEN -> d.grazerPen();
            case MINERAL_STOCKPILE -> d.mineralStockpile();
            case SCAVENGER_STASH -> d.scavengerStash();
            case CISTERN -> { }
        }
        d.themeDecor();
        // The cistern's basin goes in last, so no decoration ends up floating on the water.
        if (room.type == RoomType.CISTERN) d.cisternPool();
    }

    /** Depth of the cistern's water, below floor level. */
    public static final int CISTERN_DEPTH = 3;
    /** How far from the centre (q, 0 to 1) the cistern's water reaches. */
    private static final double CISTERN_Q = 0.55;

    /** True if the floor column at (x, z) of a cistern room is open water (door lanes stay dry). */
    public static boolean cisternWater(PlannedRoom room, int[] col) {
        return col[3] / 1000.0 < CISTERN_Q && !inLane(room, col[0], col[1]);
    }

    private static boolean inLane(PlannedRoom room, int x, int z) {
        for (Door door : room.doors) {
            double ax = room.cx, az = room.cz, bx = door.x(), bz = door.z();
            double vx = bx - ax, vz = bz - az, len2 = vx * vx + vz * vz;
            double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * vx + (z - az) * vz) / len2));
            double dx = x - (ax + t * vx), dz = z - (az + t * vz);
            if (dx * dx + dz * dz < LANE * LANE) return true;
        }
        return false;
    }

    /** Adds the extra wall layers of this builder's tier around a room that is already built. */
    public void thickenRoom(PlannedRoom room) {
        RoomShape shape = HiveGeometry.roomShape(room, tier);
        LinkedHashSet<Long> sealed = new LinkedHashSet<>(shape.interior);
        sealed.addAll(HiveGeometry.shell(shape.interior));
        sealed.addAll(HiveGeometry.shell(sealed));
        thicken(sealed, tier >= 3 ? chitin : hardened);
    }

    /** Adds the extra wall layers of this builder's tier around a tunnel that is already built. */
    public void thickenTunnel(TunnelShape shape) {
        LinkedHashSet<Long> sealed = new LinkedHashSet<>(shape.tube);
        sealed.addAll(HiveGeometry.shell(shape.tube));
        thicken(sealed, tier >= 3 ? chitin : hardened);
    }

    // ------------------------------------------------------------------ surface spire

    /** Height of the surface spire above ground at tiers 1 to 4. */
    public static final int[] SPIRE_HEIGHT = {8, 13, 19, 34};
    /** Radius of the spire at its base at tiers 1 to 4. */
    private static final int[] SPIRE_RADIUS = {2, 2, 3, 3};
    /** How far the spire and its mound reach from the shaft, at the largest tier. */
    public static final int SPIRE_REACH = 6;

    /**
     * Builds the hive's surface spire over a room. A ventilation shaft rises from the room's ceiling to the
     * surface, sealed at the bottom by a closed hive door, and a tapering resin spire stands on a resin mound
     * with an open vent down its middle. From tier 3 the top opens into a ringed crown: the nest mouth where
     * aerial defenders will come and go. Rebuilding at a higher tier grows the spire over the old one.
     *
     * @param groundY the top solid block above the room
     * @param heart the spire's heart block, set in its body beside the vent; null while the spire is down
     * @return the block just above the vent's mouth, where aerial units leave the spire
     */
    public BlockPos buildSpire(PlannedRoom room, int groundY, long seed, @Nullable BlockState heart) {
        int cx = room.cx, cz = room.cz;
        int roomTop = room.floorY + room.innerHeight - 1;
        BlockState door = HiveWallBlock.withTier(ModBlocks.HIVE_DOOR.get().defaultBlockState(), tier);
        // The shaft: an air vent in a ring of hardened resin, closed off from the room by a hive door.
        for (int y = roomTop + 1; y <= groundY; y++) {
            set(cx, y, cz, y == roomTop + 1 ? door : air);
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++)
                    if (dx != 0 || dz != 0) set(cx + dx, y, cz + dz, hardened);
        }
        int height = SPIRE_HEIGHT[tier - 1];
        int base = SPIRE_RADIUS[tier - 1];
        // The mound: resin spreading over the ground around the spire's foot.
        int mound = base + 2;
        for (int dx = -mound; dx <= mound; dx++) {
            for (int dz = -mound; dz <= mound; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > mound + 0.3 || (dx == 0 && dz == 0)) continue;
                set(cx + dx, groundY, cz + dz, resin);
                if (d <= base + 1.2) set(cx + dx, groundY + 1, cz + dz, resin);
            }
        }
        // The spire: tapers with a slight swell and pinch, chitin ribs every few blocks, open vent in the middle.
        double phase = (seed & 0xFFFF) / 65536.0 * Math.PI * 2;
        boolean crown = tier >= 3;
        for (int h = 1; h <= height; h++) {
            int y = groundY + h;
            double frac = h / (double) (height + 1);
            double r = Math.max(1.0, base * Math.pow(1 - frac, 0.7) + 0.5 + 0.35 * Math.sin(h * 0.9 + phase));
            double vent = 0;
            if (crown && h >= height - 1) {
                r = 2.3;
                vent = 1.0;
            }
            int ri = (int) Math.ceil(r);
            for (int dx = -ri; dx <= ri; dx++) {
                for (int dz = -ri; dz <= ri; dz++) {
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if (d > r) continue;
                    if (d <= vent || (dx == 0 && dz == 0)) {
                        set(cx + dx, y, cz + dz, air);
                        continue;
                    }
                    // The heart is placed last, and never overwritten, so regrowing doesn't count as breaking it.
                    if (heart != null && dx == 1 && dz == 0 && h == 2) continue;
                    boolean outer = d > r - 1.2;
                    set(cx + dx, y, cz + dz, outer && h % 4 == 0 ? chitin : (outer ? hardened : resin));
                }
            }
        }
        int top = groundY + height;
        if (crown) {
            // Chitin spikes curving out and up from the crown.
            int spikes = tier >= 4 ? 8 : 6;
            for (int k = 0; k < spikes; k++) {
                double a = phase + k * Math.PI * 2 / spikes;
                for (int step = 1; step <= 3; step++) {
                    double out = 2.3 + step * 0.8;
                    set(cx + (int) Math.round(Math.cos(a) * out), top - 1 + step, cz + (int) Math.round(Math.sin(a) * out), chitin);
                }
            }
        }
        set(cx, top + 1, cz, air);
        if (heart != null) set(cx + 1, groundY + 2, cz, heart);
        return new BlockPos(cx, top + 1, cz);
    }

    // ------------------------------------------------------------------ tier 4 perimeter

    /**
     * One column of the tier 4 perimeter wall: chitin on the outer face, hardened resin behind it, standing on
     * the natural ground (gaps under it, down to three blocks, are filled; the ground itself is never replaced,
     * so the next column measures the same ground). Gate columns hold hive doors up to the gate's height, and
     * the post columns either side of a gate rise higher with a spike, so the gate reads from afar. The top
     * undulates a little and every few columns carries a chitin spike, so the wall reads as grown, not
     * built. Blocks that hold something (chests, furnaces) are left alone.
     */
    public void buildWallColumn(int x, int z, int ix, int iz, int groundY, int index, int kind) {
        boolean gate = kind == HivePerimeter.COLUMN_GATE, post = kind == HivePerimeter.COLUMN_POST;
        int top = groundY + HivePerimeter.WALL_HEIGHT + (int) Math.round(1.5 * Math.sin(index * 0.11))
                + (post ? HivePerimeter.POST_EXTRA_HEIGHT : 0);
        BlockState door = HiveWallBlock.withTier(ModBlocks.HIVE_DOOR.get().defaultBlockState(), tier);
        for (int y = groundY - 3; y <= groundY; y++) {
            fillUnder(x, y, z, chitin);
            if (ix != x || iz != z) fillUnder(ix, y, iz, hardened);
        }
        for (int y = groundY + 1; y <= top; y++) {
            boolean doorway = gate && y <= groundY + HivePerimeter.GATE_HEIGHT;
            setWall(x, y, z, doorway ? door : chitin);
            if (ix != x || iz != z) setWall(ix, y, iz, doorway ? door : hardened);
        }
        if (post) {
            setWall(x, top + 1, z, chitin);
            setWall(x, top + 2, z, chitin);
        } else if (!gate && index % 4 == 0) {
            setWall(x, top + 1, z, chitin);
            if (index % 8 == 0) setWall(x, top + 2, z, chitin);
        }
    }

    /** Fills open space and fluids only, so foundations prop up the wall without eating into the ground. */
    private void fillUnder(int x, int y, int z, BlockState state) {
        probe.set(x, y, z);
        BlockState current = level.getBlockState(probe);
        if (current.isAir() || current.canBeReplaced() || !current.getFluidState().isEmpty()) set(x, y, z, state);
    }

    private void setWall(int x, int y, int z, BlockState state) {
        probe.set(x, y, z);
        if (level.getBlockEntity(probe) != null) return;
        set(x, y, z, state);
    }

    /**
     * A spire-like tower inside the perimeter wall: solid, tapering, ribbed with chitin, with a ring of spikes
     * at the top. Taller than the wall, so a fortress shows several spires over it on the skyline. Without
     * {@code foundation} nothing goes below ground level, so a tower over a shallow room never fills it in.
     */
    public void buildTower(int cx, int groundY, int cz, int height, long seed, boolean foundation) {
        double phase = (seed & 0xFFFF) / 65536.0 * Math.PI * 2;
        int base = 4;
        for (int h = foundation ? -3 : 1; h <= height; h++) {
            int y = groundY + h;
            double frac = Math.max(0, h) / (double) (height + 1);
            double r = Math.max(1.0, base * Math.pow(1 - frac, 0.6) + 0.5 + 0.4 * Math.sin(h * 0.7 + phase));
            int ri = (int) Math.ceil(r);
            for (int dx = -ri; dx <= ri; dx++) {
                for (int dz = -ri; dz <= ri; dz++) {
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if (d > r) continue;
                    boolean outer = d > r - 1.2;
                    BlockState block = outer && (h % 4 == 0 || d > r - 0.5) ? chitin : hardened;
                    if (h <= 0) fillUnder(cx + dx, y, cz + dz, block);
                    else setWall(cx + dx, y, cz + dz, block);
                }
            }
        }
        int top = groundY + height;
        for (int k = 0; k < 6; k++) {
            double a = phase + k * Math.PI / 3;
            for (int step = 1; step <= 4; step++) {
                double out = 1.5 + step * 0.7;
                setWall(cx + (int) Math.round(Math.cos(a) * out), top - 2 + step, cz + (int) Math.round(Math.sin(a) * out), chitin);
            }
        }
        setWall(cx, top + 1, cz, chitin);
        setWall(cx, top + 2, cz, chitin);
    }

    /** Extra wall layers outside a room or tunnel: one at tier 3, two at tier 4. Interiors keep their size. */
    public static int extraLayers(int tier) {
        return tier >= 4 ? 2 : (tier >= 3 ? 1 : 0);
    }

    /**
     * Wraps {@code inside} (an element's air and walls) in extra layers of wall. A layer only replaces solid
     * ground and fluids: open air may belong to another room or tunnel, and hive blocks are left alone.
     */
    private void thicken(Set<Long> inside, BlockState wall) {
        Set<Long> grown = inside;
        for (int i = 0; i < extraLayers(tier); i++) {
            LinkedHashSet<Long> layer = HiveGeometry.shell(grown);
            for (long p : layer) {
                int x = HiveGeometry.x(p), y = HiveGeometry.y(p), z = HiveGeometry.z(p);
                if (!canSet(x, y, z)) continue;
                BlockState current = get(x, y, z);
                // Water stays: a cistern's basin reaches down into these layers.
                if (current.isAir() || current.is(ModTags.HIVE_BLOCKS) || current.hasBlockEntity() || current.is(Blocks.WATER)) continue;
                set(x, y, z, wall);
            }
            if (i + 1 < extraLayers(tier)) {
                LinkedHashSet<Long> next = new LinkedHashSet<>(grown);
                next.addAll(layer);
                grown = next;
            }
        }
    }

    // ------------------------------------------------------------------ Nether themes

    private static BlockState b(Block block) {
        return block.defaultBlockState();
    }

    /** Picks from blocks by cumulative weight: pairs of (weight, block), weights summing to 1 or less. */
    private static BlockState weighted(double pick, Object... pairs) {
        double acc = 0;
        for (int i = 0; i < pairs.length; i += 2) {
            acc += (Double) pairs[i];
            if (pick < acc) return b((Block) pairs[i + 1]);
        }
        return b((Block) pairs[pairs.length - 1]);
    }

    private BlockState themeFloor(RoomTheme theme, double pick) {
        return switch (theme) {
            case CRIMSON_FOREST -> weighted(pick, 0.85, Blocks.CRIMSON_NYLIUM, 0.15, Blocks.NETHERRACK);
            case WARPED_FOREST -> weighted(pick, 0.85, Blocks.WARPED_NYLIUM, 0.15, Blocks.NETHERRACK);
            case SOUL_SAND_VALLEY -> weighted(pick, 0.5, Blocks.SOUL_SAND, 0.5, Blocks.SOUL_SOIL);
            case BASALT_DELTAS -> weighted(pick, 0.5, Blocks.BASALT, 0.42, Blocks.BLACKSTONE, 0.08, Blocks.MAGMA_BLOCK);
            case NETHER_WASTES -> weighted(pick, 0.8, Blocks.NETHERRACK, 0.12, Blocks.GRAVEL, 0.04, Blocks.MAGMA_BLOCK,
                    0.04, Blocks.NETHER_QUARTZ_ORE);
            case FORTRESS -> weighted(pick, 0.35, Blocks.POLISHED_BLACKSTONE_BRICKS, 0.15, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS,
                    0.3, Blocks.NETHER_BRICKS, 0.15, Blocks.POLISHED_BLACKSTONE, 0.05, Blocks.GILDED_BLACKSTONE);
            case END -> weighted(pick, 0.5, Blocks.END_STONE, 0.3, Blocks.END_STONE_BRICKS, 0.2, Blocks.PURPUR_BLOCK);
        };
    }

    private BlockState themeWall(RoomTheme theme, double pick) {
        return switch (theme) {
            case CRIMSON_FOREST -> weighted(pick, 0.45, Blocks.NETHERRACK, 0.3, Blocks.NETHER_WART_BLOCK, 0.25, Blocks.CRIMSON_HYPHAE);
            case WARPED_FOREST -> weighted(pick, 0.45, Blocks.NETHERRACK, 0.3, Blocks.WARPED_WART_BLOCK, 0.25, Blocks.WARPED_HYPHAE);
            case SOUL_SAND_VALLEY -> weighted(pick, 0.55, Blocks.SOUL_SOIL, 0.25, Blocks.BASALT, 0.12, Blocks.SOUL_SAND, 0.08, Blocks.BONE_BLOCK);
            case BASALT_DELTAS -> weighted(pick, 0.5, Blocks.BASALT, 0.35, Blocks.BLACKSTONE, 0.1, Blocks.POLISHED_BASALT, 0.05, Blocks.MAGMA_BLOCK);
            case NETHER_WASTES -> {
                double debris = 0.002 * (tier - 1);
                if (pick < debris) yield b(Blocks.ANCIENT_DEBRIS);
                yield weighted((pick - debris) / (1 - debris), 0.8, Blocks.NETHERRACK, 0.1, Blocks.NETHER_QUARTZ_ORE, 0.07, Blocks.NETHER_GOLD_ORE,
                        0.03, Blocks.GLOWSTONE);
            }
            case FORTRESS -> weighted(pick, 0.3, Blocks.NETHER_BRICKS, 0.25, Blocks.POLISHED_BLACKSTONE_BRICKS,
                    0.12, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS, 0.1, Blocks.BLACKSTONE, 0.08, Blocks.CHISELED_POLISHED_BLACKSTONE,
                    0.06, Blocks.GILDED_BLACKSTONE, 0.05, Blocks.CRYING_OBSIDIAN, 0.04, Blocks.OBSIDIAN);
            case END -> weighted(pick, 0.55, Blocks.END_STONE, 0.25, Blocks.END_STONE_BRICKS, 0.12, Blocks.PURPUR_BLOCK,
                    0.05, Blocks.PURPUR_PILLAR, 0.03, Blocks.OBSIDIAN);
        };
    }

    private BlockState themeCeiling(RoomTheme theme, double pick) {
        return switch (theme) {
            case CRIMSON_FOREST -> weighted(pick, 0.58, Blocks.NETHER_WART_BLOCK, 0.4, Blocks.NETHERRACK, 0.02, Blocks.SHROOMLIGHT);
            case WARPED_FOREST -> weighted(pick, 0.58, Blocks.WARPED_WART_BLOCK, 0.4, Blocks.NETHERRACK, 0.02, Blocks.SHROOMLIGHT);
            case SOUL_SAND_VALLEY -> weighted(pick, 0.6, Blocks.SOUL_SOIL, 0.4, Blocks.BASALT);
            case BASALT_DELTAS -> weighted(pick, 0.55, Blocks.BASALT, 0.45, Blocks.BLACKSTONE);
            case NETHER_WASTES -> weighted(pick, 0.92, Blocks.NETHERRACK, 0.08, Blocks.GLOWSTONE);
            case FORTRESS -> weighted(pick, 0.5, Blocks.NETHER_BRICKS, 0.4, Blocks.POLISHED_BLACKSTONE_BRICKS, 0.1, Blocks.GOLD_BLOCK);
            case END -> weighted(pick, 0.6, Blocks.END_STONE, 0.25, Blocks.PURPUR_BLOCK, 0.15, Blocks.END_STONE_BRICKS);
        };
    }

    /** Per-room decoration helpers. */
    private final class Decor {
        final PlannedRoom room;
        final RoomShape shape;
        final Random rnd;
        final int floorY;
        final RoomTheme theme;
        /** Pillars and dividers: the theme's sturdy block in place of plain hardened resin. */
        final BlockState accent;

        Decor(PlannedRoom room, RoomShape shape, RoomTheme theme) {
            this.room = room;
            this.shape = shape;
            this.theme = theme;
            this.accent = switch (theme) {
                case CRIMSON_FOREST -> b(Blocks.CRIMSON_STEM);
                case WARPED_FOREST -> b(Blocks.WARPED_STEM);
                case SOUL_SAND_VALLEY, BASALT_DELTAS -> b(Blocks.BASALT);
                case NETHER_WASTES -> hardened;
                case FORTRESS -> b(Blocks.NETHER_BRICKS);
                case END -> b(Blocks.PURPUR_PILLAR);
            };
            this.rnd = new Random(room.seed ^ 0x5DEECE66DL);
            this.floorY = room.floorY;
        }

        double hash(int x, int y, int z, int salt) {
            return HiveGeometry.hash01(room.seed + salt * 0x632BE59BD9B4E019L, x, y, z);
        }

        double q(int[] col) {
            return col[3] / 1000.0;
        }

        boolean inLane(int x, int z) {
            return HiveBuilder.inLane(room, x, z);
        }

        /**
         * The cistern: a basin {@link #CISTERN_DEPTH} deep sunk into the floor and filled with water, with a mud
         * bottom, walled in hardened resin below floor level so it never drains into caves. The surface sits at
         * floor level, so the water has nowhere to flow. Door lanes cross it dry.
         */
        void cisternPool() {
            BlockState water = Blocks.WATER.defaultBlockState();
            java.util.Set<Long> pool = new java.util.HashSet<>();
            for (int[] col : shape.columns) if (cisternWater(room, col)) pool.add(HiveGeometry.pack(col[0], 0, col[1]));
            for (int[] col : shape.columns) {
                int x = col[0], z = col[1];
                if (!pool.contains(HiveGeometry.pack(x, 0, z))) continue;
                for (int y = floorY; y < floorY + 3; y++) if (!get(x, y, z).isAir()) set(x, y, z, air);
                for (int d = 1; d <= CISTERN_DEPTH; d++) {
                    set(x, floorY - d, z, water);
                    for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int nx = x + n[0], nz = z + n[1];
                        if (pool.contains(HiveGeometry.pack(nx, 0, nz))) continue;
                        if (d > 1 || !shape.isInterior(nx, floorY, nz)) set(nx, floorY - d, nz, hardened);
                    }
                }
                set(x, floorY - CISTERN_DEPTH - 1, z, b(hash(x, floorY, z, 140) < 0.3 ? Blocks.CLAY : Blocks.MUD));
                if (hash(x, floorY, z, 141) < 0.05) set(x, floorY - CISTERN_DEPTH, z, b(Blocks.SEAGRASS));
                else if (hash(x, floorY, z, 142) < 0.04) set(x, floorY, z, b(Blocks.LILY_PAD));
            }
            ceilingWebs(0.02);
        }

        /** Floor columns away from the door lanes, within the given band of q (0 centre, 1 wall). */
        List<int[]> free(double qMin, double qMax) {
            List<int[]> out = new ArrayList<>();
            for (int[] col : shape.columns) {
                double q = q(col);
                if (q >= qMin && q <= qMax && !inLane(col[0], col[1])) out.add(col);
            }
            return out;
        }

        @Nullable
        int[] pick(List<int[]> cols) {
            return cols.isEmpty() ? null : cols.get(rnd.nextInt(cols.size()));
        }

        int[] column(int x, int z) {
            for (int[] col : shape.columns) if (col[0] == x && col[1] == z) return col;
            return null;
        }

        void ceilingLights(BlockState light, double chance, int salt) {
            for (int[] col : shape.columns) {
                int top = floorY + col[2];
                if (hash(col[0], top, col[1], salt) >= chance) continue;
                set(col[0], top, col[1], light);
            }
        }

        void ceilingWebs(double chance) {
            for (int[] col : shape.columns) {
                int top = floorY + col[2] - 1;
                if (col[2] >= 4 && hash(col[0], top, col[1], 7) < chance && sturdy(col[0], top + 1, col[1], Direction.DOWN))
                    set(col[0], top, col[1], web);
            }
        }

        /** A rough mound of blocks around a floor column, at most {@code count} blocks. */
        void heap(int cx, int cz, int count, java.util.function.Supplier<BlockState> block) {
            int placed = 0;
            for (int layer = 0; layer < 3 && placed < count; layer++) {
                double radius = 2.2 - layer * 0.8;
                int r = (int) Math.ceil(radius);
                for (int dx = -r; dx <= r && placed < count; dx++) {
                    for (int dz = -r; dz <= r && placed < count; dz++) {
                        if (dx * dx + dz * dz > radius * radius) continue;
                        int x = cx + dx, z = cz + dz, y = floorY + layer;
                        if (!shape.isInterior(x, y, z) || inLane(x, z)) continue;
                        if (layer > 0 && !shape.isInterior(x, y + 1, z)) continue;
                        BlockState state = block.get();
                        set(x, y, z, state);
                        placed++;
                    }
                }
            }
        }

        void cocoon(int x, int z, boolean hanging, Consumer<ResinCocoonBlockEntity> fill) {
            int[] col = column(x, z);
            if (col == null) return;
            int y = hanging ? floorY + col[2] - 1 : floorY;
            if (hanging && col[2] < 5) y = floorY;
            BlockState state = ModBlocks.RESIN_COCOON.get().defaultBlockState()
                    .setValue(ResinCocoonBlock.HANGING, y != floorY);
            if (!canSet(x, y, z)) return;
            set(x, y, z, state);
            if (level.getBlockEntity(cursor.set(x, y, z)) instanceof ResinCocoonBlockEntity cocoon) fill.accept(cocoon);
        }

        void pillar(int x, int z, BlockState state) {
            int[] col = column(x, z);
            if (col == null) return;
            for (int y = floorY; y < floorY + col[2]; y++) set(x, y, z, state);
        }

        // -------------------------------------------------------------- room types

        void queen() {
            double daisQ = 0.22;
            for (int[] col : shape.columns) {
                double q = q(col);
                int x = col[0], z = col[1];
                if (q < daisQ) set(x, floorY, z, theme == RoomTheme.FORTRESS
                        ? (hash(x, floorY, z, 4) < 0.12 ? b(Blocks.GOLD_BLOCK) : b(Blocks.POLISHED_BLACKSTONE_BRICKS)) : hardened);
                else if (theme == RoomTheme.FORTRESS && q < daisQ + 0.04) set(x, floorY, z, b(Blocks.POLISHED_BLACKSTONE_BRICK_SLAB));
                else if (q < daisQ + 0.1 && hash(x, floorY, z, 1) < 0.55) set(x, floorY - 1, z, Blocks.HONEY_BLOCK.defaultBlockState());
                else if (q > 0.38 && q < 0.85 && !inLane(x, z) && hash(x, floorY, z, 2) < 0.16) set(x, floorY, z, egg);
            }
            broodSacks();
            // Hives planned before the queen got her own chamber keep the core here, in room 0.
            if (room.id == 0) coreBlock();
            if (tier >= 3) {
                int pillars = 6;
                for (int i = 0; i < pillars; i++) {
                    double a = i * Math.PI * 2 / pillars + rnd.nextDouble() * 0.3;
                    int x = room.cx + (int) Math.round(Math.cos(a) * shape.rx * 0.62);
                    int z = room.cz + (int) Math.round(Math.sin(a) * shape.rz * 0.62);
                    if (inLane(x, z)) continue;
                    pillar(x, z, accent);
                    if (i % 2 == 0) set(x, floorY + 2, z, light);
                }
            }
            ceilingLights(light, 0.015, 3);
        }

        /** The core chamber: a dais of hardened resin (fortress brick at tier 4) with the core in its carapace. */
        void core() {
            for (int[] col : shape.columns) {
                double q = q(col);
                int x = col[0], z = col[1];
                if (q < 0.45) set(x, floorY, z, theme == RoomTheme.FORTRESS
                        ? (hash(x, floorY, z, 4) < 0.12 ? b(Blocks.GOLD_BLOCK) : b(Blocks.POLISHED_BLACKSTONE_BRICKS)) : hardened);
                else if (q > 0.6 && !inLane(x, z) && hash(x, floorY, z, 2) < 0.1) set(x, floorY, z, egg);
            }
            coreBlock();
            ceilingLights(light, 0.01, 3);
        }

        /** The hive core, sealed in a carapace two blocks thick, below it too, so it cannot be dug out quickly. */
        void coreBlock() {
            set(room.cx, floorY + 1, room.cz, ModBlocks.HIVE_CORE.get().defaultBlockState());
            BlockState carapace = ModBlocks.CORE_CARAPACE.get().defaultBlockState();
            for (int dx = -2; dx <= 2; dx++)
                for (int dy = -2; dy <= 2; dy++)
                    for (int dz = -2; dz <= 2; dz++)
                        if ((dx != 0 || dy != 0 || dz != 0) && dx * dx + dy * dy + dz * dz <= 6)
                            set(room.cx + dx, floorY + 1 + dy, room.cz + dz, carapace);
        }

        /**
         * Brood sacks ring the queen's dais, 2 + 2 per tier. They are laid when the chamber is built and topped
         * back up to the tier's count only when the hive evolves (the chamber is enlarged), never in between.
         * Breaking one drops Worker Pupae.
         */
        void broodSacks() {
            BlockState sack = ModBlocks.BROOD_SACK.get().defaultBlockState();
            List<int[]> ring = free(0.32, 0.5);
            int have = 0;
            for (int[] c : ring) if (get(c[0], floorY, c[1]).is(sack.getBlock())) have++;
            ring.removeIf(c -> {
                BlockState at = get(c[0], floorY, c[1]);
                return !(at.isAir() || at.is(ModBlocks.HIVE_EGG.get()));
            });
            for (int i = have; i < 2 + 2 * tier; i++) {
                int[] c = pick(ring);
                if (c == null) break;
                ring.remove(c);
                set(c[0], floorY, c[1], sack);
            }
        }

        void brood() {
            List<int[]> spots = free(0.0, 0.8);
            int clusters = 3 + rnd.nextInt(3);
            for (int i = 0; i < clusters; i++) {
                int[] c = pick(spots);
                if (c == null) break;
                for (int[] col : spots) {
                    double dx = col[0] - c[0], dz = col[1] - c[1];
                    if (dx * dx + dz * dz <= 5.0 && hash(col[0], floorY, col[1], 10 + i) < 0.7) set(col[0], floorY, col[1], egg);
                }
            }
            ceilingWebs(0.05);
        }

        void mushroomFarm() {
            // Fungus beds: warped nylium with crimson patches, planted with fungi and mushrooms.
            for (int[] col : shape.columns) {
                int x = col[0], z = col[1];
                if (inLane(x, z)) continue;
                boolean crimson = hash(x, 0, z, 20) < 0.3;
                set(x, floorY - 1, z, b(crimson ? Blocks.CRIMSON_NYLIUM : Blocks.WARPED_NYLIUM));
                double h = hash(x, floorY, z, 21);
                if (h < 0.08) set(x, floorY, z, b(Blocks.RED_MUSHROOM));
                else if (h < 0.16) set(x, floorY, z, b(Blocks.BROWN_MUSHROOM));
                else if (h < 0.24) set(x, floorY, z, b(crimson ? Blocks.CRIMSON_FUNGUS : Blocks.WARPED_FUNGUS));
            }
            List<int[]> spots = free(0.25, 0.65);
            int giants = 2 + rnd.nextInt(2);
            for (int i = 0; i < giants; i++) {
                int[] c = pick(spots);
                if (c == null || c[2] < 6) continue;
                hugeFungus(c, rnd.nextBoolean());
            }
            ceilingLights(Blocks.SHROOMLIGHT.defaultBlockState(), 0.015, 22);
        }

        void larder() {
            List<int[]> wall = free(0.55, 0.85);
            int heaps = 3 + rnd.nextInt(3);
            for (int i = 0; i < heaps; i++) {
                int[] c = pick(wall);
                if (c == null) break;
                int count = 4 + rnd.nextInt(6);
                heap(c[0], c[1], count, () -> rnd.nextInt(8) == 0 ? b(Blocks.SHROOMLIGHT) : b(Blocks.NETHER_WART_BLOCK));
            }
            // Nether wart beds on soul sand: the larder's crop.
            for (int[] col : free(0.0, 0.5)) {
                if (hash(col[0], 0, col[1], 30) < 0.3) {
                    set(col[0], floorY - 1, col[1], b(Blocks.SOUL_SAND));
                    int age = (int) (hash(col[0], 1, col[1], 31) * 4);
                    set(col[0], floorY, col[1], Blocks.NETHER_WART.defaultBlockState().setValue(NetherWartBlock.AGE, Math.min(3, age)));
                }
            }
            List<int[]> spots = free(0.3, 0.75);
            int cocoons = 3 + rnd.nextInt(3);
            for (int i = 0; i < cocoons; i++) {
                int[] c = pick(spots);
                long lootSeed = rnd.nextLong();
                if (c == null) continue;
                cocoon(c[0], c[1], false, be -> be.setLootTable(LARDER_LOOT, lootSeed));
            }
        }

        void guardPost() {
            for (int i = 0; i < 4; i++) {
                double a = Math.PI / 4 + i * Math.PI / 2;
                int x = room.cx + (int) Math.round(Math.cos(a) * shape.rx * 0.5);
                int z = room.cz + (int) Math.round(Math.sin(a) * shape.rz * 0.5);
                if (!inLane(x, z)) pillar(x, z, accent);
            }
            for (int[] col : free(0.7, 1.0)) {
                double h = hash(col[0], floorY, col[1], 40);
                if (h < 0.15 && sturdy(col[0], floorY - 1, col[1], Direction.UP)) set(col[0], floorY, col[1], web);
                else if (h < 0.2) set(col[0], floorY, col[1], Blocks.BONE_BLOCK.defaultBlockState());
            }
            ceilingLights(light, 0.02, 41);
        }

        void junction() {
            ceilingWebs(0.12);
            ceilingLights(light, 0.025, 50);
            for (int[] col : free(0.6, 1.0))
                if (hash(col[0], floorY, col[1], 51) < 0.1 && sturdy(col[0], floorY - 1, col[1], Direction.UP)) set(col[0], floorY, col[1], web);
        }

        void grazerPen() {
            // Grazing ground: warped nylium with sprouts and roots (added by the theme pass).
            for (int[] col : shape.columns) {
                if (!inLane(col[0], col[1])) set(col[0], floorY - 1, col[1], b(Blocks.WARPED_NYLIUM));
            }
            // Honeydew pool in the middle.
            for (int[] col : shape.columns) {
                if (q(col) < 0.18) set(col[0], floorY - 1, col[1], Blocks.HONEY_BLOCK.defaultBlockState());
            }
            // Low resin dividers split the pen into stalls.
            for (int[] col : shape.columns) {
                double q = q(col);
                if (q > 0.5 && q < 0.58 && !inLane(col[0], col[1])) set(col[0], floorY, col[1], b(Blocks.WARPED_HYPHAE));
            }
            ceilingLights(light, 0.025, 61);
        }

        void mineralStockpile() {
            List<HiveLoot.Mineral> all = HiveLoot.minerals(tier);
            List<HiveLoot.Mineral> blocks = new ArrayList<>(), items = new ArrayList<>();
            for (HiveLoot.Mineral m : all) (m.isBlock() ? blocks : items).add(m);
            List<int[]> wall = free(0.45, 0.85);
            int heaps = blocks.isEmpty() ? 0 : Math.min(7, 2 + tier + rnd.nextInt(2));
            for (int i = 0; i < heaps; i++) {
                HiveLoot.Mineral m = HiveLoot.pickWeighted(blocks, HiveLoot.Mineral::weight, rnd);
                int[] c = pick(wall);
                if (m == null || c == null) continue;
                int count = m.min() + rnd.nextInt(m.max() - m.min() + 1);
                long heapSeed = rnd.nextLong();
                Random heapRnd = new Random(heapSeed);
                heap(c[0], c[1], count, () -> m.blocks().get(heapRnd.nextInt(m.blocks().size())).defaultBlockState());
            }
            List<int[]> spots = free(0.2, 0.7);
            int cocoons = items.isEmpty() ? 0 : (blocks.isEmpty() ? 4 : 2) + tier / 2 + rnd.nextInt(2);
            for (int i = 0; i < cocoons; i++) {
                int stacks = 1 + rnd.nextInt(3);
                List<ItemStack> contents = new ArrayList<>();
                for (int s = 0; s < stacks; s++) {
                    HiveLoot.Mineral m = HiveLoot.pickWeighted(items, HiveLoot.Mineral::weight, rnd);
                    if (m != null) contents.add(HiveLoot.stackOf(m, rnd));
                }
                int[] c = pick(spots);
                if (c == null) continue;
                cocoon(c[0], c[1], false, be -> contents.forEach(st -> be.addItem(st.copy())));
            }
            ceilingLights(light, 0.015, 70);
        }

        void scavengerStash() {
            List<HiveLoot.LootEntry> tables = HiveLoot.lootTables(tier);
            int[] counts = {3, 4, 6, 8};
            int cocoons = counts[tier - 1] + rnd.nextInt(2);
            List<int[]> spots = free(0.15, 0.8);
            for (int i = 0; i < cocoons; i++) {
                HiveLoot.LootEntry entry = HiveLoot.pickWeighted(tables, HiveLoot.LootEntry::weight, rnd);
                long lootSeed = rnd.nextLong();
                boolean hanging = rnd.nextInt(3) == 0;
                int[] c = pick(spots);
                if (c == null || entry == null) continue;
                cocoon(c[0], c[1], hanging, be -> be.setLootTable(entry.table(), lootSeed));
            }
            for (int[] col : free(0.3, 1.0)) {
                double h = hash(col[0], floorY, col[1], 80);
                if (h < 0.04) set(col[0], floorY, col[1], Blocks.BONE_BLOCK.defaultBlockState());
                else if (h < 0.055) set(col[0], floorY, col[1], Blocks.SKELETON_SKULL.defaultBlockState());
            }
            ceilingWebs(0.07);
            ceilingLights(light, 0.015, 81);
        }

        // -------------------------------------------------------------- Nether theme dressing

        /** Floor column whose floor block is the given block and whose space above is still empty. */
        boolean openOn(int[] col, Block ground) {
            int x = col[0], z = col[1];
            return canSet(x, floorY, z) && get(x, floorY, z).isAir() && get(x, floorY - 1, z).is(ground);
        }

        /** Vegetation, vines and features of the room's Nether biome, added after the room type's own decoration. */
        void themeDecor() {
            // Crimson and warped patches spread through every room, whatever its theme.
            for (int[] col : shape.columns) {
                int x = col[0], z = col[1], top = floorY + col[2] - 1;
                overgrowFloor(x, floorY, z, hash(x, floorY, z, 98), Math.min(4, col[2] - 2));
                if (col[2] >= 4 && overgrowth(x, top + 1, z) == 1 && hash(x, top, z, 97) < 0.12)
                    overgrowCeiling(x, top, z, Math.min(4, col[2] - 3), hash(x, top, z, 96));
            }
            switch (theme) {
                case CRIMSON_FOREST -> {
                    for (int[] col : shape.columns) {
                        if (!openOn(col, Blocks.CRIMSON_NYLIUM)) continue;
                        double h = hash(col[0], floorY, col[1], 100);
                        if (h < 0.04) set(col[0], floorY, col[1], b(Blocks.CRIMSON_FUNGUS));
                        else if (h < 0.16) set(col[0], floorY, col[1], b(Blocks.CRIMSON_ROOTS));
                    }
                    hangingVines(Blocks.WEEPING_VINES, Blocks.WEEPING_VINES_PLANT, 0.06, 101);
                    if (room.type == RoomType.BROOD_CHAMBER) {
                        int[] c = pick(free(0.4, 0.7));
                        if (c != null) hugeFungus(c, false);
                    }
                }
                case WARPED_FOREST -> {
                    for (int[] col : shape.columns) {
                        if (!openOn(col, Blocks.WARPED_NYLIUM)) continue;
                        double h = hash(col[0], floorY, col[1], 110);
                        if (h < 0.04) set(col[0], floorY, col[1], b(Blocks.WARPED_FUNGUS));
                        else if (h < 0.14) set(col[0], floorY, col[1], b(Blocks.WARPED_ROOTS));
                        else if (h < 0.26) set(col[0], floorY, col[1], b(Blocks.NETHER_SPROUTS));
                        else if (h < 0.29 && !inLane(col[0], col[1])) risingVines(col, 112);
                    }
                    for (int[] col : shape.columns) {
                        if (openOn(col, Blocks.CRIMSON_NYLIUM) && hash(col[0], floorY, col[1], 113) < 0.1)
                            set(col[0], floorY, col[1], b(Blocks.CRIMSON_ROOTS));
                    }
                    hangingVines(Blocks.WEEPING_VINES, Blocks.WEEPING_VINES_PLANT, 0.015, 114);
                }
                case SOUL_SAND_VALLEY -> {
                    for (int[] col : shape.columns) {
                        if (inLane(col[0], col[1])) continue;
                        if (openOn(col, Blocks.SOUL_SOIL) && hash(col[0], floorY, col[1], 120) < 0.04)
                            set(col[0], floorY, col[1], b(Blocks.SOUL_FIRE));
                    }
                    // Basalt columns and the bleached ribs of something large.
                    List<int[]> spots = free(0.3, 0.8);
                    int columns = 2 + rnd.nextInt(2);
                    for (int i = 0; i < columns; i++) {
                        int[] c = pick(spots);
                        if (c != null) column(c, b(Blocks.BASALT), 2 + rnd.nextInt(4));
                    }
                    int[] rib = pick(free(0.2, 0.6));
                    if (rib != null) fossil(rib);
                }
                case BASALT_DELTAS -> {
                    for (int[] col : free(0.25, 1.0)) {
                        double h = hash(col[0], floorY, col[1], 130);
                        if (h < 0.03 && get(col[0], floorY, col[1]).isAir()) column(col, b(Blocks.BASALT), 1 + (int) (h * 100));
                    }
                    if (room.type == RoomType.TUNNEL_JUNCTION || room.type == RoomType.QUEEN_CHAMBER) {
                        int pools = room.type == RoomType.QUEEN_CHAMBER ? 2 + rnd.nextInt(2) : rnd.nextInt(2);
                        List<int[]> spots = free(0.4, 0.75);
                        for (int i = 0; i < pools; i++) {
                            int[] c = pick(spots);
                            if (c != null) lavaPool(c);
                        }
                    }
                }
                case NETHER_WASTES -> {
                    for (int[] col : free(0.0, 1.0)) {
                        double h = hash(col[0], floorY, col[1], 140);
                        if (!openOn(col, Blocks.NETHERRACK)) continue;
                        if (h < 0.03) set(col[0], floorY, col[1], b(Blocks.RED_MUSHROOM));
                        else if (h < 0.06) set(col[0], floorY, col[1], b(Blocks.BROWN_MUSHROOM));
                    }
                    int clusters = 1 + rnd.nextInt(3);
                    for (int i = 0; i < clusters; i++) {
                        int[] c = pick(free(0.0, 0.7));
                        if (c != null) glowstoneCluster(c);
                    }
                }
                case END -> endDecor();
                case FORTRESS -> {
                    for (int[] col : free(0.3, 1.0)) {
                        double h = hash(col[0], floorY, col[1], 150);
                        int top = floorY + col[2] - 1;
                        if (h < 0.025 && col[2] >= 6) {
                            int len = 2 + (int) (hash(col[0], top, col[1], 151) * 3);
                            for (int y = top; y > top - len; y--) set(col[0], y, col[1], b(Blocks.CHAIN));
                        } else if (h < 0.035 && get(col[0], floorY, col[1]).isAir()) {
                            set(col[0], floorY, col[1], b(Blocks.POLISHED_BLACKSTONE_BRICK_WALL));
                        } else if (h < 0.045 && get(col[0], floorY, col[1]).isAir()) {
                            set(col[0], floorY, col[1], b(Blocks.NETHER_BRICK_SLAB));
                        } else if (h < 0.05 && get(col[0], floorY, col[1]).isAir()) {
                            set(col[0], floorY, col[1], b(Blocks.BLACKSTONE_SLAB));
                        } else if (h < 0.06 && get(col[0], floorY, col[1]).isAir()) {
                            set(col[0], floorY, col[1], b(Blocks.NETHER_BRICK_FENCE));
                        } else if (h < 0.065 && get(col[0], floorY, col[1]).isAir()) {
                            set(col[0], floorY, col[1], b(Blocks.NETHER_BRICK_STAIRS));
                        } else if (h < 0.07 && get(col[0], floorY, col[1]).isAir()) {
                            set(col[0], floorY, col[1], b(Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS));
                        }
                    }
                    // The fortress keeps a nether wart garden on soul sand, as nether fortresses do.
                    int[] c = pick(free(0.5, 0.8));
                    if (c != null) {
                        for (int[] col : free(0.45, 0.9)) {
                            double dx = col[0] - c[0], dz = col[1] - c[1];
                            if (dx * dx + dz * dz > 4 || !get(col[0], floorY, col[1]).isAir()) continue;
                            set(col[0], floorY - 1, col[1], b(Blocks.SOUL_SAND));
                            set(col[0], floorY, col[1], Blocks.NETHER_WART.defaultBlockState().setValue(NetherWartBlock.AGE, 3));
                        }
                    }
                }
            }
        }

        // -------------------------------------------------------------- End city rooms

        /** What a room of the End city holds, by the type the hive planner gave it. */
        void endRoom() {
            switch (room.type) {
                case CORE_CHAMBER -> vault();
                case QUEEN_CHAMBER -> {
                    for (int[] col : free(0.5, 0.62)) if (hash(col[0], floorY, col[1], 210) < 0.18) pillar(col[0], col[1], accent);
                    endChests(2);
                }
                case SCAVENGER_STASH -> endChests(2 + rnd.nextInt(2));
                case MINERAL_STOCKPILE -> {
                    int heaps = 2 + rnd.nextInt(3);
                    for (int i = 0; i < heaps; i++) {
                        int[] c = pick(free(0.2, 0.75));
                        if (c != null) heap(c[0], c[1], 6 + rnd.nextInt(8),
                                () -> rnd.nextDouble() < 0.25 ? b(Blocks.OBSIDIAN) : rnd.nextDouble() < 0.5 ? b(Blocks.END_STONE) : b(Blocks.PURPUR_BLOCK));
                    }
                    endChests(1);
                }
                case BROOD_CHAMBER, LARDER, MUSHROOM_FARM, GRAZER_PEN -> chorusGarden();
                case GUARD_POST, TUNNEL_JUNCTION -> {
                    for (int[] col : free(0.5, 0.75)) if (hash(col[0], floorY, col[1], 211) < 0.08) pillar(col[0], col[1], accent);
                }
                case CISTERN -> { }
            }
            ceilingLights(light, 0.012, 212);
        }

        /**
         * The summit, where the hive keeps its core underground: the city's prize. An elytra lies on a purpur
         * pedestal ringed with end rods, with a dragon head, End city chests and a barrel of End goods around it.
         */
        void vault() {
            for (int[] col : shape.columns) if (q(col) < 0.3) set(col[0], floorY - 1, col[1], b(Blocks.PURPUR_BLOCK));
            int cx = room.cx, cz = room.cz;
            set(cx, floorY, cz, b(Blocks.PURPUR_PILLAR));
            for (int dx = -1; dx <= 1; dx += 2)
                for (int dz = -1; dz <= 1; dz += 2) set(cx + dx, floorY, cz + dz, b(Blocks.END_ROD));
            if (canSet(cx, floorY + 1, cz)) {
                net.minecraft.world.entity.decoration.ItemFrame frame = new net.minecraft.world.entity.decoration.ItemFrame(
                        level.getLevel(), new BlockPos(cx, floorY + 1, cz), Direction.UP);
                frame.setItem(new ItemStack(net.minecraft.world.item.Items.ELYTRA), false);
                level.addFreshEntity(frame);
            }
            // The vault is small: the lane to its door covers its middle, so its furnishings stand by the walls.
            int[] head = pick(free(0.7, 0.95));
            if (head != null) {
                set(head[0], floorY, head[1], b(Blocks.PURPUR_PILLAR));
                set(head[0], floorY + 1, head[1], b(Blocks.DRAGON_HEAD));
            }
            endChests(2);
            int[] spot = pick(free(0.7, 0.95));
            if (spot != null && canSet(spot[0], floorY, spot[1]) && get(spot[0], floorY, spot[1]).isAir()) {
                set(spot[0], floorY, spot[1], b(Blocks.BARREL));
                if (level.getBlockEntity(cursor.set(spot[0], floorY, spot[1])) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity barrel) {
                    List<ItemStack> loot = HiveLoot.rollList(InfestationConfig.END_CITY_LOOT.get(), InfestationConfig.END_CITY_BARREL_ROLLS.get(), rnd);
                    for (int i = 0; i < loot.size() && i < barrel.getContainerSize(); i++) barrel.setItem(i, loot.get(i));
                }
            }
        }

        /** Chests of End city treasure on free floor spots. */
        void endChests(int count) {
            List<int[]> spots = free(0.55, 0.95);
            for (int i = 0; i < count; i++) {
                int[] c = pick(spots);
                if (c == null || !canSet(c[0], floorY, c[1]) || !get(c[0], floorY, c[1]).isAir()) continue;
                set(c[0], floorY, c[1], b(Blocks.CHEST));
                net.minecraft.world.RandomizableContainer.setBlockEntityLootTable(level, level.getRandom(), new BlockPos(c[0], floorY, c[1]),
                        net.minecraft.world.level.storage.loot.BuiltInLootTables.END_CITY_TREASURE);
            }
        }

        /** End stone underfoot and chorus plants growing toward the ceiling. */
        void chorusGarden() {
            for (int[] col : free(0.15, 0.9)) if (hash(col[0], floorY, col[1], 220) < 0.6) set(col[0], floorY - 1, col[1], b(Blocks.END_STONE));
            int plants = 2 + rnd.nextInt(3);
            List<int[]> spots = free(0.25, 0.7);
            for (int i = 0; i < plants; i++) {
                int[] c = pick(spots);
                if (c == null || c[2] < 6 || !canSet(c[0], floorY, c[1])) continue;
                set(c[0], floorY - 1, c[1], b(Blocks.END_STONE));
                if (!get(c[0], floorY, c[1]).isAir()) continue;
                net.minecraft.world.level.block.ChorusFlowerBlock.generatePlant(level, new BlockPos(c[0], floorY, c[1]), level.getRandom(), 3);
            }
        }

        /** End rods hanging from the ceiling here and there. */
        void endDecor() {
            BlockState rod = Blocks.END_ROD.defaultBlockState().setValue(net.minecraft.world.level.block.EndRodBlock.FACING, Direction.DOWN);
            for (int[] col : shape.columns) {
                int top = floorY + col[2] - 1;
                if (col[2] < 5 || hash(col[0], top, col[1], 230) >= 0.012) continue;
                if (canSet(col[0], top, col[1]) && get(col[0], top, col[1]).isAir() && sturdy(col[0], top + 1, col[1], Direction.DOWN))
                    set(col[0], top, col[1], rod);
            }
        }

        /** Vines hanging from the ceiling: the tip at the bottom, the plant part above it. */
        void hangingVines(Block tip, Block plant, double chance, int salt) {
            for (int[] col : shape.columns) {
                int top = floorY + col[2] - 1;
                if (col[2] < 4 || hash(col[0], top, col[1], salt) >= chance || !sturdy(col[0], top + 1, col[1], Direction.DOWN)) continue;
                if (!get(col[0], top, col[1]).isAir()) continue;
                int len = 1 + (int) (hash(col[0], top, col[1], salt + 1) * Math.min(4, col[2] - 3));
                for (int i = 0; i < len; i++) set(col[0], top - i, col[1], b(i == len - 1 ? tip : plant));
            }
        }

        /** Twisting vines growing up from the floor: the plant part below, the tip on top. */
        void risingVines(int[] col, int salt) {
            int len = 1 + (int) (hash(col[0], floorY, col[1], salt) * Math.min(5, col[2] - 2));
            for (int i = 0; i < len; i++) set(col[0], floorY + i, col[1], b(i == len - 1 ? Blocks.TWISTING_VINES : Blocks.TWISTING_VINES_PLANT));
        }

        /** A huge crimson or warped fungus: stem, a wart-block cap with shroomlights, and vines under a crimson cap. */
        void hugeFungus(int[] c, boolean crimson) {
            if (c[2] < 7) return;
            int stem = Math.min(c[2] - 3, 3 + rnd.nextInt(3));
            BlockState stemState = b(crimson ? Blocks.CRIMSON_STEM : Blocks.WARPED_STEM);
            BlockState wart = b(crimson ? Blocks.NETHER_WART_BLOCK : Blocks.WARPED_WART_BLOCK);
            for (int y = floorY; y < floorY + stem; y++) set(c[0], y, c[1], stemState);
            int capY = floorY + stem;
            for (int dy = 0; dy <= 1; dy++) {
                int r = dy == 0 ? 2 : 1;
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.abs(dx) == r && Math.abs(dz) == r && r > 1) continue;
                        int x = c[0] + dx, y = capY + dy, z = c[1] + dz;
                        if (!shape.isInterior(x, y, z)) continue;
                        set(x, y, z, hash(x, y, z, 160) < 0.07 ? b(Blocks.SHROOMLIGHT) : wart);
                        if (crimson && dy == 0 && (dx != 0 || dz != 0) && hash(x, y, z, 161) < 0.35)
                            set(x, y - 1, z, b(Blocks.WEEPING_VINES));
                    }
                }
            }
        }

        /** A pillar of {@code height} blocks standing on the floor. */
        void column(int[] col, BlockState state, int height) {
            for (int y = floorY; y < floorY + Math.min(height, col[2] - 1); y++) set(col[0], y, col[1], state);
        }

        /** Bone block ribs arching over a floor spot. */
        void fossil(int[] c) {
            boolean alongX = rnd.nextBoolean();
            for (int i = -2; i <= 2; i += 2) {
                for (int s = -1; s <= 1; s += 2) {
                    for (int h = 0; h < 3; h++) {
                        int off = s * (h < 2 ? 2 : 1);
                        int x = c[0] + (alongX ? i : off), z = c[1] + (alongX ? off : i);
                        if (shape.isInterior(x, floorY + h, z) && !inLane(x, z)) set(x, floorY + h, z, b(Blocks.BONE_BLOCK));
                    }
                }
            }
        }

        /** A shallow lava pool sunk into the floor, only where every side is solid floor. */
        void lavaPool(int[] c) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int x = c[0] + dx, z = c[1] + dz;
                    if (Math.abs(dx) + Math.abs(dz) == 2 && hash(x, floorY, z, 170) < 0.5) continue;
                    if (inLane(x, z) || !enclosed(x, z)) continue;
                    set(x, floorY - 1, z, b(Blocks.LAVA));
                }
            }
        }

        /** True if a floor column and its four neighbours are all room floor (so lava there cannot spill out). */
        boolean enclosed(int x, int z) {
            int[][] around = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] o : around) {
                int[] col = column(x + o[0], z + o[1]);
                if (col == null || q(col) > 0.85) return false;
            }
            return true;
        }

        /** A clump of glowstone hanging from the ceiling. */
        void glowstoneCluster(int[] c) {
            int top = floorY + c[2] - 1;
            if (c[2] < 6) return;
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++)
                    for (int dy = 0; dy <= 1; dy++) {
                        int x = c[0] + dx, y = top - dy, z = c[1] + dz;
                        if (dy == 1 && Math.abs(dx) + Math.abs(dz) > 1) continue;
                        if (shape.isInterior(x, y, z) && hash(x, y, z, 180) < 0.8) set(x, y, z, b(Blocks.GLOWSTONE));
                    }
        }
    }

    // ------------------------------------------------------------------ tunnels

    /**
     * Builds a tunnel. Rooms are passed so the tunnel can cut its corridor through each room's shell.
     *
     * @param roomB null for an entrance tunnel
     */
    public void buildTunnel(PlannedTunnel t, PlannedRoom roomA, @Nullable PlannedRoom roomB) {
        int depthA = HiveGeometry.corridorDepth(roomA, t.doorA, tier);
        int depthB = roomB == null ? 0 : HiveGeometry.corridorDepth(roomB, t.doorB, tier);
        TunnelShape shape = HiveGeometry.tunnelShape(t, depthA, depthB);
        if (t.entrance) buildEntranceSurface(t, shape);

        // In the End city the rooms are already furnished: a tunnel only opens the way up to their walls.
        for (long p : shape.tube) if (!(endCity && roomSpace.test(p))) set(p, air);
        RoomShape shapeA = null, shapeB = null;
        for (long p : HiveGeometry.shell(shape.tube)) {
            int x = HiveGeometry.x(p), y = HiveGeometry.y(p), z = HiveGeometry.z(p);
            if (!canSet(x, y, z)) continue;
            BlockState current = get(x, y, z);
            if (endCity) {
                // Never wall over the inside of a room or of another tunnel; anything else gets walled, cobwebs too.
                if (openSpace.test(p)) continue;
            } else if (current.is(Blocks.COBWEB) || current.is(ModBlocks.HIVE_EGG.get()) || current.is(ModBlocks.RESIN_COCOON.get())) continue;
            if (current.isAir() && !(endCity && !openSpace.test(p))) {
                // Walls and ceilings stay open where a cave, a ravine or the open sky crosses the tunnel. The floor
                // is always laid, so a cave cannot leave a gap underfoot, except at the mouth of an entrance and
                // inside the rooms the tunnel joins.
                long above = HiveGeometry.pack(x, y + 1, z);
                boolean floor = shape.tube.contains(above) && (!t.entrance || shape.mainPart.contains(above));
                if (!floor) continue;
                if (shapeA == null) {
                    shapeA = HiveGeometry.roomShape(roomA, tier);
                    shapeB = roomB == null ? null : HiveGeometry.roomShape(roomB, tier);
                }
                if (shapeA.isInterior(x, y, z) || (shapeB != null && shapeB.isInterior(x, y, z))) continue;
            }
            int growth = overgrowth(x, y, z);
            double pick = HiveGeometry.hash01(t.seed ^ 0x9E3779B97F4A7C15L, x, y, z);
            if (shape.tube.contains(HiveGeometry.pack(x, y + 1, z))) set(x, y, z, growth > 0 && pick < 0.75 ? nylium(growth) : resin);
            else {
                double h = HiveGeometry.hash01(t.seed, x, y, z);
                boolean ceiling = shape.tube.contains(HiveGeometry.pack(x, y - 1, z));
                if ((ceiling && h < 0.02) || h < 0.005) set(x, y, z, light);
                else if (growth > 0 && pick < 0.4) set(x, y, z, overgrownWall(growth, pick / 0.4));
                else if (endCity && h < 0.3) set(x, y, z, h < 0.15 ? b(Blocks.END_STONE_BRICKS) : h < 0.24 ? b(Blocks.END_STONE) : b(Blocks.PURPUR_BLOCK));
                else if (tier >= 4 && h < 0.3) set(x, y, z, h < 0.17 ? b(Blocks.NETHER_BRICKS) : b(Blocks.POLISHED_BLACKSTONE_BRICKS));
                else set(x, y, z, hardened);
            }
        }
        // City tunnels hang in the air and run into furnished rooms: no extra layers for them.
        if (extraLayers(tier) > 0 && !endCity) {
            LinkedHashSet<Long> sealed = new LinkedHashSet<>(shape.tube);
            sealed.addAll(HiveGeometry.shell(shape.tube));
            thicken(sealed, tier >= 3 ? chitin : hardened);
        }

        // Plants and vines in the crimson and warped patches (after the shell, so their ground exists).
        for (long p : shape.tube) {
            if (!shape.mainPart.contains(p)) continue;
            int x = HiveGeometry.x(p), y = HiveGeometry.y(p), z = HiveGeometry.z(p);
            if (!canSet(x, y, z) || !canSet(x, y - 1, z) || !canSet(x, y + 1, z)) continue;
            double h = HiveGeometry.hash01(t.seed ^ 0x3C6EF372FE94F82BL, x, y, z);
            if (!shape.tube.contains(HiveGeometry.pack(x, y - 1, z))) overgrowFloor(x, y, z, h, 2);
            else if (!shape.tube.contains(HiveGeometry.pack(x, y + 1, z)) && overgrowth(x, y + 1, z) == 1 && h < 0.12)
                overgrowCeiling(x, y, z, 2, HiveGeometry.hash01(t.seed, x, y, z));
        }

        // Cobwebs sit on solid floor or hang from a solid ceiling, never in open air (such as where an
        // entrance comes out of the ground).
        double webChance = InfestationConfig.TUNNEL_COBWEB_CHANCE.get();
        for (long p : shape.tube) {
            if (!shape.mainPart.contains(p)) continue;
            int x = HiveGeometry.x(p), y = HiveGeometry.y(p), z = HiveGeometry.z(p);
            if (!canSet(x, y, z)) continue;
            boolean floor = !shape.tube.contains(HiveGeometry.pack(x, y - 1, z));
            boolean ceiling = !shape.tube.contains(HiveGeometry.pack(x, y + 1, z));
            boolean edge = !shape.tube.contains(HiveGeometry.pack(x + 1, y, z)) || !shape.tube.contains(HiveGeometry.pack(x - 1, y, z))
                    || !shape.tube.contains(HiveGeometry.pack(x, y, z + 1)) || !shape.tube.contains(HiveGeometry.pack(x, y, z - 1));
            double h = HiveGeometry.hash01(t.seed ^ 0x2545F4914F6CDD1DL, x, y, z);
            boolean onFloor = floor && h < webChance && sturdy(x, y - 1, z, Direction.UP);
            boolean underCeiling = ceiling && edge && h < webChance * 2 && sturdy(x, y + 1, z, Direction.DOWN);
            if (onFloor || underCeiling) set(x, y, z, web);
        }
    }

    /** True if the block at x, y, z has a full, solid face on the given side. */
    private boolean sturdy(int x, int y, int z, Direction face) {
        if (!canSet(x, y, z)) return false;
        probe.set(x, y, z);
        return level.getBlockState(probe).isFaceSturdy(level, probe, face);
    }

    /** Hive resin spread over the ground around an entrance, and a resin mound the tunnel opens through. */
    private void buildEntranceSurface(PlannedTunnel t, TunnelShape shape) {
        Door exit = t.doorB;
        int r = t.resinRadius;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist > r) continue;
                int x = exit.x() + dx, z = exit.z() + dz;
                double chance = 1.0 - Math.pow(dist / r, 1.6) + (HiveGeometry.hash01(t.seed, x, 1, z) - 0.5) * 0.5;
                if (HiveGeometry.hash01(t.seed, x, 0, z) >= chance) continue;
                int ground = groundY(x, exit.y(), z);
                if (ground == Integer.MIN_VALUE) continue;
                set(x, ground, z, resin);
                BlockState above = get(x, ground + 1, z);
                if (!above.isAir() && above.canBeReplaced() && above.getFluidState().isEmpty()) set(x, ground + 1, z, air);
            }
        }
        int m = t.moundRadius;
        for (int dx = -m; dx <= m; dx++) {
            for (int dz = -m; dz <= m; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist > m) continue;
                int x = exit.x() + dx, z = exit.z() + dz;
                int ground = groundY(x, exit.y(), z);
                if (ground == Integer.MIN_VALUE) continue;
                int height = (int) Math.round((m - dist) * 0.9 + HiveGeometry.hash01(t.seed, x, 2, z));
                for (int y = ground + 1; y <= ground + height; y++) {
                    set(x, y, z, HiveGeometry.hash01(t.seed, x, y, z) < 0.3 ? resin : hardened);
                }
            }
        }
    }

    /** Top solid ground of a column near {@code hint}, skipping plants, leaves and logs; MIN_VALUE if water or out of reach. */
    private int groundY(int x, int hint, int z) {
        if (!canSet(x, hint, z)) return Integer.MIN_VALUE;
        for (int y = hint + 8; y >= hint - 8; y--) {
            if (!canSet(x, y, z)) continue;
            BlockState s = get(x, y, z);
            if (s.isAir() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)) continue;
            if (!s.getFluidState().isEmpty()) return Integer.MIN_VALUE;
            if (s.canBeReplaced()) continue;
            return y;
        }
        return Integer.MIN_VALUE;
    }
}
