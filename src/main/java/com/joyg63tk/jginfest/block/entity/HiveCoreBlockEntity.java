package com.joyg63tk.jginfest.block.entity;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.HiveWallBlock;
import com.joyg63tk.jginfest.block.InfrastructureHeartBlock;
import com.joyg63tk.jginfest.entity.HiveQueen;
import com.joyg63tk.jginfest.entity.HiveDweller;
import com.joyg63tk.jginfest.entity.HiveWorker;
import com.joyg63tk.jginfest.registry.ModEntities;
import com.joyg63tk.jginfest.hive.HiveAwake;
import com.joyg63tk.jginfest.hive.InfrastructureType;
import com.joyg63tk.jginfest.registry.ModBlocks;
import com.joyg63tk.jginfest.registry.ModTags;
import com.joyg63tk.jginfest.hive.HiveBuilder;
import com.joyg63tk.jginfest.hive.HiveEndCity;
import com.joyg63tk.jginfest.hive.HiveMaintenance;
import com.joyg63tk.jginfest.hive.HivePerimeter;
import com.joyg63tk.jginfest.hive.HivePlanNbt;
import com.joyg63tk.jginfest.hive.HiveRegistry;
import com.joyg63tk.jginfest.hive.HiveRoutes;
import com.joyg63tk.jginfest.hive.HiveWorkers;
import com.joyg63tk.jginfest.hive.plan.Box;
import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.hive.plan.PlannedRoom;
import com.joyg63tk.jginfest.hive.plan.RoomType;
import com.joyg63tk.jginfest.hive.plan.PlannedTunnel;
import com.joyg63tk.jginfest.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.util.RandomSource;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The hive's memory. It keeps the full tier 4 plan, the current tier and a queue of rooms and tunnels that
 * still have to be built: parts world generation could not reach, and parts added when the hive grows.
 * Queued parts are built a few seconds apart, and only once all of their chunks are loaded.
 * <p>
 * While its chunks are loaded the core does the hive's live work: building, repair and doors. It only does
 * so while the hive is awake (see {@link HiveAwake}). Growth itself is driven by the {@link HiveRegistry}
 * simulation, which runs whether the hive is loaded or not.
 */
public class HiveCoreBlockEntity extends BlockEntity {
    private static final int BUILD_INTERVAL = 40;
    private static final int REPAIR_INTERVAL = 20;
    /** Background repair checks one part every this many repair intervals; damaged parts are checked every interval. */
    private static final int SCAN_EVERY = 5;
    /** Open repair jobs kept per Weaver out in the hive. */
    private static final int JOBS_PER_WEAVER = 3;
    /** A claimed job whose Weaver has not finished it after this many ticks is handed out again. */
    private static final int CLAIM_TIMEOUT = 900;
    /** After this many Weavers have given up on a hole (none could reach it), the hive seals it itself. */
    private static final int MAX_JOB_FAILURES = 2;
    /** Repair intervals between checks of the worker population. */
    private static final int WORKER_CHECK_EVERY = 3;
    /** Loaded hive cores per dimension, so an attack on a hive block can find its hive. */
    private static final Map<ResourceKey<Level>, Set<BlockPos>> LOADED = new ConcurrentHashMap<>();

    @Nullable
    private CompoundTag planTag;
    @Nullable
    private HivePlan plan;
    private int tier = 1;
    /** Queued parts, in build order. A room is its id; a tunnel is -(id + 1). */
    private final List<Integer> queue = new ArrayList<>();
    /** Built parts still to be wrapped in the extra wall layers of a higher tier. */
    private final List<Integer> thickenQueue = new ArrayList<>();
    /** Built parts whose walls and doors still carry an older tier, to be hardened to the current one. */
    private final List<Integer> hardenQueue = new ArrayList<>();
    /** How far the hardening scan got through the first part in hardenQueue, as a block index in its box. */
    private int hardenCursor;
    /** Tier 4 perimeter: wall columns built so far (by index), and towers built so far. */
    private final BitSet perimeterDone = new BitSet();
    private int towersDone;
    private boolean perimeterComplete;
    @Nullable
    private HivePerimeter perimeter;
    /** Tier 5: the hive has risen past the fortress and raises an End city. Its parts stay those of tier 4. */
    private boolean endCity;
    /** Where the End city stands: its middle and ground level, MIN_VALUE until chosen and measured. */
    private int cityX = Integer.MIN_VALUE, cityZ = Integer.MIN_VALUE, cityGround = Integer.MIN_VALUE;
    /** End city progress: the phase (CITY_* below) and the next part in it. */
    private int cityPhase;
    private int cityIndex;
    private boolean cityDone;
    /** {radius, height} of the city, worked out from the plan seed. Not saved. */
    @Nullable
    private int[] citySize;
    @Nullable
    private HiveEndCity city;
    /** The tier the queen chamber was last built at, so growth enlarges it instead of rebuilding it. 0 = not built. */
    private int queenTier;
    /** The queen hatches once, when her chamber is first built. If she dies the hive is sterilized for good. */
    private boolean queenSpawned;
    private boolean sterilized;
    @Nullable
    private UUID queenId;
    private int queenTicks;
    /** Next room or tunnel the background repair looks at, as an index into the built parts. */
    private int repairCursor;
    private int repairTicks;
    /** True while some door opening could not be reached yet (its chunk was unloaded). */
    private boolean closingDoors;

    /** Parts damaged since they were last repaired. Not saved: the background scan finds anything missed. */
    private final Set<Integer> damaged = new LinkedHashSet<>();
    /** Holes waiting for a Weaver, by position. Not saved: the repair scan finds them again. */
    private final Map<BlockPos, RepairJob> repairJobs = new LinkedHashMap<>();
    /** Workers of this hive walking about in the world now. Not saved: workers sign in again when they load. */
    private final Map<HiveWorkers.Kind, Set<UUID>> liveWorkers = new EnumMap<>(HiveWorkers.Kind.class);
    private int workerTicks;
    /** Repair targets per part, worked out once per tier and built set. */
    private final Map<Integer, HiveMaintenance.Targets> targetCache = new HashMap<>();
    private boolean synced;
    /** The room the surface spire rises from, chosen once. -1 = not chosen yet. */
    private int spireRoom = -1;
    /** The tier the spire was last built at. 0 = not built. */
    private int spireTier;
    /** Just above the spire's vent: where aerial defenders will leave the hive. */
    @Nullable
    private BlockPos spireTop;
    /**
     * Ground height under the spire, saved at its first build. It can't be measured again: once built, the
     * spire's own open vent runs down to the shaft door, which would read as ground.
     */
    private int spireGround = Integer.MIN_VALUE;
    @Nullable
    private BlockPos spireHeart;

    public HiveCoreBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HIVE_CORE.get(), pos, state);
    }

    /**
     * Sets up a freshly placed hive. {@code pending} lists parts of tier {@code <= tier} still to build. Tier 5
     * builds the tier 4 hive and then raises the End city over it.
     */
    public void initialize(HivePlan plan, int tier, List<Integer> pending) {
        this.plan = plan;
        this.planTag = HivePlanNbt.savePlan(plan);
        this.endCity = tier >= 5;
        this.tier = Math.min(4, tier);
        this.city = null;
        this.cityX = this.cityZ = this.cityGround = Integer.MIN_VALUE;
        this.cityPhase = 0;
        this.cityIndex = 0;
        this.cityDone = false;
        this.queue.clear();
        this.queue.addAll(pending);
        int q = plan.queenIndex();
        this.queenTier = q < 0 || pending.contains(q) ? 0 : tier;
        targetCache.clear();
        if (level instanceof ServerLevel serverLevel) {
            HiveRegistry.Record record = HiveRegistry.get(serverLevel).ensure(worldPosition, displayTier());
            record.tier = displayTier();
            record.visitTier = displayTier();
        }
        setChanged();
    }

    public static List<Integer> allPartsUpTo(HivePlan plan, int tier) {
        List<Integer> out = new ArrayList<>();
        for (PlannedRoom r : plan.rooms) if (r.tier <= tier) out.add(r.id);
        for (PlannedTunnel t : plan.tunnels) if (t.tier <= tier) out.add(-(t.id + 1));
        return out;
    }

    /** The tier the hive's rooms, walls and fortifications are built at: 1 to 4 (a tier 5 hive builds as 4). */
    public int tier() {
        return tier;
    }

    /** The hive's tier as players see it: 1 to 5. */
    public int displayTier() {
        return endCity ? 5 : tier;
    }

    public boolean hasEndCity() {
        return endCity;
    }

    /** End city progress for /jginfest hive info. */
    public String cityStatus() {
        if (!endCity) return "";
        if (cityDone) return "End city built";
        if (!perimeterComplete) return "End city waits for the fortress wall";
        return "End city building, " + CITY_PHASES[Math.min(cityPhase, CITY_PHASES.length - 1)] + " " + cityIndex;
    }

    public int queued() {
        return queue.size();
    }

    @Nullable
    public HivePlan plan() {
        if (plan == null && planTag != null) {
            try {
                plan = HivePlanNbt.loadPlan(planTag);
            } catch (RuntimeException e) {
                Infestation.LOGGER.error("Hive core at {} has an unreadable plan", worldPosition, e);
                planTag = null;
            }
        }
        return plan;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, HiveCoreBlockEntity core) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (!core.synced) core.syncWithRegistry(serverLevel);
        if (!HiveAwake.isAwake(serverLevel, pos)) return;
        long time = level.getGameTime();
        if (time % BUILD_INTERVAL == Math.floorMod(pos.asLong(), BUILD_INTERVAL)) {
            if (!core.queue.isEmpty()) core.buildQueued(serverLevel, 1);
            else if (core.spireTier < core.tier && core.spireUp(serverLevel)) core.buildSpire(serverLevel);
            // The fortress wall goes first at tier 4: it is what players see, hardening old walls is not.
            else if (core.tier >= 4 && !core.perimeterComplete && core.buildPerimeterStep(serverLevel)) { }
            // Tier 5 raises its End city once the fortress stands.
            else if (core.endCity && !core.cityDone && core.perimeterComplete && core.buildCityStep(serverLevel)) { }
            else if (!core.thickenQueue.isEmpty()) core.thickenNext(serverLevel);
            else if (!core.hardenQueue.isEmpty()) core.hardenStep(serverLevel);
        }
        if (time % REPAIR_INTERVAL == Math.floorMod(pos.asLong(), REPAIR_INTERVAL)) {
            core.repairStep(serverLevel);
            core.restoreInfrastructure(serverLevel);
            if (++core.sealTicks % SEAL_EVERY == 0) core.sealQueen(serverLevel);
            if (++core.queenTicks % QUEEN_CHECK_EVERY == 0) core.ensureQueen(serverLevel);
            if (core.closingDoors) core.closeDoors(serverLevel);
            if (++core.workerTicks % WORKER_CHECK_EVERY == 0) core.tendWorkers(serverLevel);
        }
    }

    /**
     * Catches up with the simulation the first time the core ticks after loading: if the hive grew while
     * unloaded, it grows here too and queues the new parts to build.
     */
    private void syncWithRegistry(ServerLevel level) {
        synced = true;
        if (plan() == null) return;
        HiveRegistry.Record record = HiveRegistry.get(level).ensure(worldPosition, displayTier());
        if (record.sterilized) sterilized = true;
        while (displayTier() < record.tier && grow()) { }
        record.tier = displayTier();
        record.visitTier = displayTier();
    }

    /**
     * Builds up to {@code max} queued parts whose chunks are loaded. A tunnel waits until both of its rooms
     * have been built, so a room's shell never seals a tunnel that was cut before it.
     *
     * @return how many parts were built
     */
    public int buildQueued(ServerLevel level, int max) {
        HivePlan plan = plan();
        if (plan == null) {
            queue.clear();
            return 0;
        }
        int built = 0;
        Iterator<Integer> it = queue.iterator();
        while (it.hasNext() && built < max) {
            int code = it.next();
            if (code >= 0) {
                if (code >= plan.rooms.size()) {
                    it.remove();
                    continue;
                }
                PlannedRoom room = plan.rooms.get(code);
                if (!loaded(level, room.box)) continue;
                HiveBuilder builder = HiveBuilder.runtime(level, HivePlanNbt.toBoundingBox(room.box.inflate(HiveBuilder.extraLayers(4))), tier);
                if (room.type == RoomType.QUEEN_CHAMBER) {
                    builder.buildRoom(room, queenTier > 0 && queenTier < tier ? queenTier : 0);
                    queenTier = tier;
                } else {
                    builder.buildRoom(room);
                }
            } else {
                int id = -code - 1;
                if (id >= plan.tunnels.size()) {
                    it.remove();
                    continue;
                }
                PlannedTunnel t = plan.tunnels.get(id);
                if (queue.contains(t.roomA) || (t.roomB >= 0 && queue.contains(t.roomB))) continue;
                if (!loaded(level, t.box)) continue;
                HiveBuilder.runtime(level, HivePlanNbt.toBoundingBox(t.box.inflate(HiveBuilder.extraLayers(4))), tier)
                        .buildTunnel(t, plan.rooms.get(t.roomA), t.roomB >= 0 ? plan.rooms.get(t.roomB) : null);
            }
            it.remove();
            built++;
        }
        if (built > 0) {
            targetCache.clear();
            setChanged();
        }
        return built;
    }

    /** Wraps one already built part in the extra wall layers of the current tier. */
    private void thickenNext(ServerLevel level) {
        HivePlan plan = plan();
        if (plan == null) {
            thickenQueue.clear();
            return;
        }
        for (Iterator<Integer> it = thickenQueue.iterator(); it.hasNext(); ) {
            int code = it.next();
            Box box = code >= 0 ? plan.rooms.get(code).box : plan.tunnels.get(-code - 1).box;
            if (!loaded(level, box)) continue;
            HiveBuilder builder = HiveBuilder.runtime(level, HivePlanNbt.toBoundingBox(box.inflate(HiveBuilder.extraLayers(4))), tier);
            if (code >= 0) builder.thickenRoom(plan.rooms.get(code));
            else builder.thickenTunnel(HiveMaintenance.tunnelShape(plan, plan.tunnels.get(-code - 1), tier));
            it.remove();
            setChanged();
            return;
        }
    }

    // ------------------------------------------------------------------ surface spire

    /**
     * Builds or regrows the surface spire, once all queued parts are built. It rises from the built room
     * (other than the queen chamber) that lies closest to the surface.
     */
    private void buildSpire(ServerLevel level) {
        HivePlan plan = plan();
        if (plan == null) {
            spireTier = 4;
            return;
        }
        if (spireRoom < 0 || spireRoom >= plan.rooms.size()) {
            spireRoom = pickSpireRoom(level, plan);
            if (spireRoom < 0) return;
        }
        PlannedRoom room = plan.rooms.get(spireRoom);
        int reach = HiveBuilder.SPIRE_REACH + 2;
        for (int cx = (room.cx - reach) >> 4; cx <= (room.cx + reach) >> 4; cx++)
            for (int cz = (room.cz - reach) >> 4; cz <= (room.cz + reach) >> 4; cz++)
                if (!level.hasChunk(cx, cz)) return;
        if (spireGround == Integer.MIN_VALUE) spireGround = groundY(level, room.cx, room.cz);
        int ground = spireGround;
        int roomTop = room.floorY + room.innerHeight - 1;
        if (ground <= roomTop + 1) {
            spireTier = tier; // the room is open to the sky already; no spire
            setChanged();
            return;
        }
        BoundingBox clip = new BoundingBox(room.cx - reach, roomTop, room.cz - reach,
                room.cx + reach, ground + HiveBuilder.SPIRE_HEIGHT[3] + 4, room.cz + reach);
        BlockState heart = ModBlocks.INFRASTRUCTURE_HEART.get().defaultBlockState()
                .setValue(InfrastructureHeartBlock.TYPE, InfrastructureType.SPIRE);
        spireTop = HiveBuilder.runtime(level, clip, tier).buildSpire(room, ground, plan.seed, heart);
        spireHeart = new BlockPos(room.cx + 1, ground + 2, room.cz);
        HiveRegistry registry = HiveRegistry.get(level);
        registry.ensure(worldPosition, tier);
        registry.addInfrastructure(worldPosition, spireHeart, InfrastructureType.SPIRE);
        spireTier = tier;
        setChanged();
    }

    private boolean spireUp(ServerLevel level) {
        HiveRegistry.Record record = HiveRegistry.get(level).find(worldPosition);
        return record == null || record.isUp(InfrastructureType.SPIRE);
    }

    /**
     * Rebuilds structures the simulation has brought back but whose heart is still missing in the world.
     * The spire is regrown in full, heart included.
     */
    private void restoreInfrastructure(ServerLevel level) {
        if (spireHeart == null || spireTier == 0) return;
        if (!level.hasChunk(spireHeart.getX() >> 4, spireHeart.getZ() >> 4)) return;
        if (!spireUp(level) || level.getBlockState(spireHeart).is(ModBlocks.INFRASTRUCTURE_HEART.get())) return;
        spireTier = 0;
        callWeaverTo(level, spireHeart);
        setChanged();
    }

    /**
     * For show: when the hive rebuilds a structure while a player is close enough to see it, the nearest Weaver
     * goes out to the site and works there for a while. The rebuild does not wait for it.
     */
    private void callWeaverTo(ServerLevel level, BlockPos site) {
        if (level.getNearestPlayer(site.getX() + 0.5, site.getY() + 0.5, site.getZ() + 0.5, 64, false) == null) return;
        HiveWorker best = null;
        double bestDist = Double.MAX_VALUE;
        for (UUID id : live(HiveWorkers.Kind.WEAVER)) {
            if (!(level.getEntity(id) instanceof HiveWorker w) || !w.isAlive()) continue;
            double d = w.distanceToSqr(site.getX(), site.getY(), site.getZ());
            if (d < bestDist) {
                bestDist = d;
                best = w;
            }
        }
        if (best != null) best.sendOnErrand(site);
    }

    private int pickSpireRoom(ServerLevel level, HivePlan plan) {
        int best = -1;
        int bestDepth = Integer.MAX_VALUE;
        for (int code : builtParts()) {
            if (code <= 0) continue;
            PlannedRoom r = plan.rooms.get(code);
            if (r.type == RoomType.QUEEN_CHAMBER) continue;
            if (!level.hasChunk(r.cx >> 4, r.cz >> 4)) continue;
            int depth = groundY(level, r.cx, r.cz) - (r.floorY + r.innerHeight);
            if (depth < bestDepth) {
                bestDepth = depth;
                best = code;
            }
        }
        return best;
    }

    /**
     * The top natural ground block, looking past trees, plants and the hive's own blocks. The perimeter wall
     * measures with this, so a column next to (or overlapping) one already built stands on the ground, not
     * on top of the wall; it also gives the same answer after a reload mid-build.
     */
    private static int naturalGroundY(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
        while (p.getY() > level.getMinBuildHeight()) {
            BlockState s = level.getBlockState(p);
            if (s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || !s.blocksMotion() || s.is(ModTags.HIVE_BLOCKS)) p.move(0, -1, 0);
            else break;
        }
        return p.getY();
    }

    /** The top solid ground block, looking past trees and plants. */
    private static int groundY(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
        while (p.getY() > level.getMinBuildHeight()) {
            BlockState s = level.getBlockState(p);
            if (s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || !s.blocksMotion()) p.move(0, -1, 0);
            else break;
        }
        return p.getY();
    }

    /** Where aerial defenders spawn: the spire's nest mouth, from tier 3. Null below tier 3 or before the spire stands. */
    @Nullable
    public BlockPos aerialSpawnPoint() {
        if (tier < 3 || spireTier < 3) return null;
        return level instanceof ServerLevel serverLevel && !spireUp(serverLevel) ? null : spireTop;
    }

    /** Wall columns built per step (every two seconds). */
    private static final int PERIMETER_COLUMNS_PER_STEP = 24;

    @Nullable
    public HivePerimeter perimeter() {
        HivePlan plan = plan();
        if (perimeter == null && plan != null) perimeter = new HivePerimeter(plan);
        return perimeter;
    }

    /**
     * Raises the tier 4 fortifications a little at a time: the wall ring first, a few columns per step, then
     * the towers one by one. Columns whose chunks are not loaded are skipped and picked up on a later pass.
     */
    private boolean buildPerimeterStep(ServerLevel level) {
        HivePerimeter p = perimeter();
        if (p == null) {
            perimeterComplete = true;
            return false;
        }
        int built = 0;
        boolean missed = false;
        for (int[] c : p.columns) {
            if (built >= PERIMETER_COLUMNS_PER_STEP) return true;
            if (perimeterDone.get(c[5])) continue;
            if (!level.hasChunk(c[0] >> 4, c[1] >> 4) || !level.hasChunk(c[2] >> 4, c[3] >> 4)) {
                missed = true;
                continue;
            }
            int ground = naturalGroundY(level, c[0], c[1]);
            BoundingBox clip = new BoundingBox(Math.min(c[0], c[2]), ground - 4, Math.min(c[1], c[3]),
                    Math.max(c[0], c[2]), ground + HivePerimeter.WALL_HEIGHT + HivePerimeter.POST_EXTRA_HEIGHT + 6, Math.max(c[1], c[3]));
            HiveBuilder.runtime(level, clip, tier).buildWallColumn(c[0], c[1], c[2], c[3], ground, c[5], c[4]);
            perimeterDone.set(c[5]);
            built++;
            setChanged();
        }
        if (missed) return built > 0;
        if (towersDone < p.towers.size()) {
            int[] t = p.towers.get(towersDone);
            // A tier 5 hive's End city stands here: no tower where it goes.
            if (endCity && cityX == Integer.MIN_VALUE) chooseCityCentre();
            if (underCity(t)) {
                towersDone++;
                setChanged();
                return true;
            }
            for (int cx = (t[0] - 8) >> 4; cx <= (t[0] + 8) >> 4; cx++)
                for (int cz = (t[1] - 8) >> 4; cz <= (t[1] + 8) >> 4; cz++)
                    if (!level.hasChunk(cx, cz)) return built > 0;
            HivePlan plan = plan();
            // The main spire already stands over its room: no tower on top of it.
            if (plan != null && spireRoom >= 0 && spireRoom < plan.rooms.size()) {
                PlannedRoom sr = plan.rooms.get(spireRoom);
                if (Math.hypot(sr.cx - t[0], sr.cz - t[1]) < HiveBuilder.SPIRE_REACH + HivePerimeter.TOWER_REACH + 2) {
                    towersDone++;
                    setChanged();
                    return true;
                }
            }
            int ground = naturalGroundY(level, t[0], t[1]);
            BoundingBox clip = new BoundingBox(t[0] - 8, ground - 4, t[1] - 8, t[0] + 8, ground + t[2] + 6, t[1] + 8);
            // No foundation where a room or tunnel runs close under the tower, so it never fills hive space.
            BoundingBox under = new BoundingBox(t[0] - HivePerimeter.TOWER_REACH, ground - 5, t[1] - HivePerimeter.TOWER_REACH,
                    t[0] + HivePerimeter.TOWER_REACH, ground, t[1] + HivePerimeter.TOWER_REACH);
            boolean foundation = plan == null || !nearBuiltPart(plan, under);
            HiveBuilder.runtime(level, clip, tier).buildTower(t[0], ground, t[1], t[2], plan == null ? 0 : plan.seed + towersDone, foundation);
            towersDone++;
            setChanged();
            return true;
        }
        perimeterComplete = true;
        setChanged();
        return built > 0;
    }

    private boolean nearBuiltPart(HivePlan plan, BoundingBox area) {
        int pad = HiveBuilder.extraLayers(4);
        for (int code : builtParts()) {
            Box box = code >= 0 ? plan.rooms.get(code).box : plan.tunnels.get(-code - 1).box;
            Box b = box.inflate(pad);
            if (b.minX() <= area.maxX() && b.maxX() >= area.minX() && b.minY() <= area.maxY() && b.maxY() >= area.minY()
                    && b.minZ() <= area.maxZ() && b.maxZ() >= area.minZ()) return true;
        }
        return false;
    }

    /** Blocks the hardening scan looks at per step. */
    private static final int HARDEN_BUDGET = 16384;

    /**
     * Raises walls and doors in one part to the hive's tier, a slice of the part's box per call, so old rooms
     * get as hard to break as new ones.
     */
    private void hardenStep(ServerLevel level) {
        HivePlan plan = plan();
        if (plan == null) {
            hardenQueue.clear();
            return;
        }
        int code = hardenQueue.get(0);
        Box box = (code >= 0 ? plan.rooms.get(code).box : plan.tunnels.get(-code - 1).box).inflate(HiveBuilder.extraLayers(4));
        if (!loaded(level, box)) {
            hardenQueue.add(hardenQueue.remove(0)); // try the others first
            hardenCursor = 0;
            return;
        }
        int sx = box.maxX() - box.minX() + 1, sy = box.maxY() - box.minY() + 1, sz = box.maxZ() - box.minZ() + 1;
        long volume = (long) sx * sy * sz;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        long end = Math.min(volume, (long) hardenCursor + HARDEN_BUDGET);
        for (long i = hardenCursor; i < end; i++) {
            int x = box.minX() + (int) (i % sx);
            int z = box.minZ() + (int) ((i / sx) % sz);
            int y = box.minY() + (int) (i / ((long) sx * sz));
            p.set(x, y, z);
            BlockState state = level.getBlockState(p);
            if (state.hasProperty(HiveWallBlock.TIER) && state.getValue(HiveWallBlock.TIER) < tier) {
                level.setBlock(p, state.setValue(HiveWallBlock.TIER, tier), Block.UPDATE_CLIENTS);
            }
        }
        if (end >= volume) {
            hardenQueue.remove(0);
            hardenCursor = 0;
        } else {
            hardenCursor = (int) end;
        }
        setChanged();
    }

    static boolean loaded(ServerLevel level, Box box) {
        box = box.inflate(HiveBuilder.extraLayers(4));
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++)
                if (!level.hasChunk(cx, cz)) return false;
        return true;
    }

    /**
     * Raises the hive one tier: the queen chamber is enlarged, the next tier's rooms and tunnels are queued,
     * tunnels into the queen chamber are cut again through its new walls, and from tier 3 the parts already
     * standing are queued for thicker walls.
     *
     * @return false if the hive is already tier 4 or has no plan
     */
    public boolean grow() {
        HivePlan plan = plan();
        if (plan == null || sterilized) return false;
        if (tier >= 4) return ascend();
        List<Integer> standing = builtParts();
        tier++;
        strengthenQueen();
        int queen = plan.queenIndex();
        if (queen >= 0) {
            queue.remove(Integer.valueOf(queen));
            queue.add(0, queen);
        }
        for (PlannedRoom r : plan.rooms) if (r.tier == tier && !queue.contains(r.id)) queue.add(r.id);
        for (PlannedTunnel t : plan.tunnels) {
            int code = -(t.id + 1);
            boolean touchesQueen = queen >= 0 && (t.roomA == queen || t.roomB == queen);
            if ((t.tier == tier || (t.tier < tier && touchesQueen)) && !queue.contains(code)) queue.add(code);
        }
        if (HiveBuilder.extraLayers(tier) > 0) {
            for (int code : standing) if (code != 0 && !queue.contains(code) && !thickenQueue.contains(code)) thickenQueue.add(code);
        }
        // Walls and doors already standing harden to the new tier.
        for (int code : standing) if (code != 0 && !queue.contains(code) && !hardenQueue.contains(code)) hardenQueue.add(code);
        targetCache.clear();
        if (level instanceof ServerLevel serverLevel) {
            HiveRegistry.Record record = HiveRegistry.get(serverLevel).ensure(worldPosition, tier);
            record.tier = Math.max(record.tier, tier);
            record.visitTier = tier;
            HiveRegistry.get(serverLevel).setDirty();
        }
        setChanged();
        return true;
    }

    /** Tier 4 to 5: nothing changes underground; the End city goes up over the fortress. */
    private boolean ascend() {
        if (endCity) return false;
        endCity = true;
        strengthenQueen();
        if (level instanceof ServerLevel serverLevel) {
            HiveRegistry.Record record = HiveRegistry.get(serverLevel).ensure(worldPosition, 5);
            record.tier = 5;
            record.visitTier = 5;
            HiveRegistry.get(serverLevel).setDirty();
        }
        setChanged();
        return true;
    }

    private static final int CITY_DEMOLISH = 0, CITY_ROOMS = 1, CITY_TUNNELS = 2, CITY_DRESS_ROOMS = 3, CITY_DRESS_TUNNELS = 4, CITY_CHORUS = 5;
    private static final String[] CITY_PHASES = {"clearing towers", "room", "tunnel", "scaffolding room", "scaffolding tunnel", "chorus tree"};
    /** Chorus trees planted per build step. */
    private static final int CHORUS_PER_STEP = 4;

    private int[] citySize() {
        if (citySize == null) {
            HivePlan plan = plan();
            citySize = plan == null ? new int[]{0, 0} : HiveEndCity.sizeFor(plan.seed);
        }
        return citySize;
    }

    /**
     * Picks the city's middle inside the fortress ring: as near the ring's middle as it can be while keeping
     * clear of the hive's spire and its entrance mounds, and inside the wall.
     */
    private void chooseCityCentre() {
        HivePlan plan = plan();
        HivePerimeter p = perimeter();
        if (plan == null || p == null) return;
        int r = citySize()[0];
        boolean hasSpire = spireRoom >= 0 && spireRoom < plan.rooms.size();
        PlannedRoom sr = hasSpire ? plan.rooms.get(spireRoom) : null;
        int bestX = (int) Math.round(p.centerX), bestZ = (int) Math.round(p.centerZ);
        double bestClear = Double.NEGATIVE_INFINITY;
        search:
        for (int ring = 0; ring <= p.radius; ring += 4) {
            int steps = Math.max(1, ring / 2);
            for (int k = 0; k < steps; k++) {
                double a = k * 2 * Math.PI / steps;
                int x = (int) Math.round(p.centerX + Math.cos(a) * ring), z = (int) Math.round(p.centerZ + Math.sin(a) * ring);
                double clear = p.radius - 8 - (ring + r);
                if (sr != null) clear = Math.min(clear, Math.hypot(x - sr.cx, z - sr.cz) - r - HiveBuilder.SPIRE_REACH - 4);
                for (PlannedTunnel t : plan.tunnels)
                    if (t.entrance) clear = Math.min(clear, Math.hypot(x - t.doorB.x(), z - t.doorB.z()) - r - t.moundRadius - 4);
                if (clear > bestClear) {
                    bestClear = clear;
                    bestX = x;
                    bestZ = z;
                }
                if (clear >= 0) break search;
            }
        }
        cityX = bestX;
        cityZ = bestZ;
        setChanged();
    }

    /** True if a fortress tower stands where the End city goes. */
    private boolean underCity(int[] tower) {
        if (!endCity || cityX == Integer.MIN_VALUE) return false;
        return Math.hypot(tower[0] - cityX, tower[1] - cityZ) < citySize()[0] + HivePerimeter.TOWER_REACH + 3;
    }

    @Nullable
    private HiveEndCity city() {
        if (city == null && cityGround != Integer.MIN_VALUE) {
            HivePlan plan = plan();
            if (plan != null) city = HiveEndCity.plan(plan.seed, cityX, cityGround, cityZ);
        }
        return city;
    }

    /**
     * Raises the End city a part at a time: fortress towers standing in its way come down, then its rooms go
     * up, then the tunnels between them, then the purpur scaffolding and spikes. It waits while a part's chunks
     * are unloaded.
     */
    private boolean buildCityStep(ServerLevel level) {
        if (cityX == Integer.MIN_VALUE) {
            chooseCityCentre();
            if (cityX == Integer.MIN_VALUE) {
                cityDone = true;
                return false;
            }
            return true;
        }
        if (cityGround == Integer.MIN_VALUE) {
            if (!level.hasChunk(cityX >> 4, cityZ >> 4)) return false;
            int ground = naturalGroundY(level, cityX, cityZ);
            cityGround = Math.min(ground, level.getMaxBuildHeight() - 2 - citySize()[1]);
            city = null;
            setChanged();
            return true;
        }
        HiveEndCity c = city();
        HivePerimeter p = perimeter();
        if (c == null || p == null) {
            cityDone = true;
            setChanged();
            return false;
        }
        switch (cityPhase) {
            case CITY_DEMOLISH -> {
                while (cityIndex < p.towers.size() && !underCity(p.towers.get(cityIndex))) cityIndex++;
                if (cityIndex >= p.towers.size()) return nextCityPhase();
                int[] t = p.towers.get(cityIndex);
                int reach = HivePerimeter.TOWER_REACH;
                for (int cx = (t[0] - reach) >> 4; cx <= (t[0] + reach) >> 4; cx++)
                    for (int cz = (t[1] - reach) >> 4; cz <= (t[1] + reach) >> 4; cz++)
                        if (!level.hasChunk(cx, cz)) return false;
                int ground = naturalGroundY(level, t[0], t[1]);
                BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
                for (int x = t[0] - reach; x <= t[0] + reach; x++)
                    for (int z = t[1] - reach; z <= t[1] + reach; z++)
                        for (int y = ground + 1; y <= ground + t[2] + 6; y++) {
                            q.set(x, y, z);
                            if (level.getBlockState(q).is(ModTags.HIVE_BLOCKS)) level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                cityIndex++;
            }
            case CITY_ROOMS -> {
                if (cityIndex >= c.rooms()) return nextCityPhase();
                if (!loaded(level, c.roomBox(cityIndex))) return false;
                c.buildRoom(level, cityIndex++);
            }
            case CITY_TUNNELS -> {
                if (cityIndex >= c.tunnels()) return nextCityPhase();
                if (!loaded(level, c.tunnelBox(cityIndex))) return false;
                c.buildTunnel(level, cityIndex++);
            }
            case CITY_DRESS_ROOMS -> {
                if (cityIndex >= c.rooms()) return nextCityPhase();
                if (!loaded(level, c.roomBox(cityIndex))) return false;
                c.dressRoom(level, cityIndex++);
            }
            case CITY_DRESS_TUNNELS -> {
                if (cityIndex >= c.tunnels()) {
                    c.finished();
                    return nextCityPhase();
                }
                if (!loaded(level, c.tunnelBox(cityIndex))) return false;
                c.dressTunnel(level, cityIndex++);
            }
            case CITY_CHORUS -> {
                List<int[]> spots = chorusSpots(c, p);
                if (cityIndex >= spots.size()) {
                    cityDone = true;
                    setChanged();
                    return true;
                }
                for (int k = 0; k < CHORUS_PER_STEP && cityIndex < spots.size(); k++) {
                    int[] s = spots.get(cityIndex);
                    if (!level.hasChunk(s[0] >> 4, s[1] >> 4)) return k > 0;
                    plantChorus(level, s[0], s[1]);
                    cityIndex++;
                }
            }
            default -> cityDone = true;
        }
        setChanged();
        return true;
    }

    /**
     * Where chorus trees grow on the ground inside the fortress ring: scattered over the ring, one per 300
     * square blocks or so, clear of the wall, the towers, the spire and every entrance.
     */
    private List<int[]> chorusSpots(HiveEndCity c, HivePerimeter p) {
        List<int[]> out = new ArrayList<>();
        HivePlan plan = plan();
        if (plan == null) return out;
        java.util.Random rnd = new java.util.Random(plan.seed ^ 0x2C1B3C6D4E5F6A7BL);
        int wanted = (int) Math.min(120, Math.PI * p.radius * p.radius / 300);
        PlannedRoom sr = spireRoom >= 0 && spireRoom < plan.rooms.size() ? plan.rooms.get(spireRoom) : null;
        for (int attempt = 0; attempt < wanted * 4 && out.size() < wanted; attempt++) {
            double a = rnd.nextDouble() * Math.PI * 2, d = Math.sqrt(rnd.nextDouble()) * (p.radius - 9);
            int x = (int) Math.round(p.centerX + Math.cos(a) * d), z = (int) Math.round(p.centerZ + Math.sin(a) * d);
            if (p.inWallBand(x, z) || p.onTower(x, z)) continue;
            if (sr != null && Math.abs(x - sr.cx) <= HiveBuilder.SPIRE_REACH + 2 && Math.abs(z - sr.cz) <= HiveBuilder.SPIRE_REACH + 2) continue;
            boolean blocked = false;
            for (PlannedTunnel t : plan.tunnels)
                if (t.entrance && Math.hypot(x - t.doorB.x(), z - t.doorB.z()) < t.moundRadius + 6) blocked = true;
            for (PlannedTunnel t : c.plan.tunnels)
                if (t.entrance && Math.hypot(x - t.doorB.x(), z - t.doorB.z()) < t.moundRadius + 8) blocked = true;
            for (int[] o : out) if (Math.abs(o[0] - x) < 5 && Math.abs(o[1] - z) < 5) blocked = true;
            // Not in among the city's own rooms, tunnels and supports: a chorus tree spreads up to 8 blocks.
            for (PlannedRoom r : c.plan.rooms)
                if (x >= r.box.minX() - 10 && x <= r.box.maxX() + 10 && z >= r.box.minZ() - 10 && z <= r.box.maxZ() + 10) blocked = true;
            for (PlannedTunnel t : c.plan.tunnels)
                if (!t.entrance && x >= t.box.minX() - 6 && x <= t.box.maxX() + 6 && z >= t.box.minZ() - 6 && z <= t.box.maxZ() + 6) blocked = true;
            if (!blocked) out.add(new int[]{x, z});
        }
        return out;
    }

    /** A chorus tree as on the End's islands, on a patch of End stone laid into the ground. */
    private void plantChorus(ServerLevel level, int x, int z) {
        int ground = naturalGroundY(level, x, z);
        BlockPos base = new BlockPos(x, ground, z);
        BlockState below = level.getBlockState(base);
        if (!below.getFluidState().isEmpty() || !below.blocksMotion()) return;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                if (Math.abs(dx) + Math.abs(dz) == 2 && level.getRandom().nextBoolean()) continue;
                q.set(x + dx, naturalGroundY(level, x + dx, z + dz), z + dz);
                if (level.getBlockState(q).blocksMotion() && !level.getBlockState(q).is(ModTags.HIVE_BLOCKS))
                    level.setBlock(q, Blocks.END_STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        level.setBlock(base, Blocks.END_STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        BlockPos at = base.above();
        BlockState there = level.getBlockState(at);
        if (!there.isAir() && there.canBeReplaced()) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        if (!level.isEmptyBlock(at)) return;
        net.minecraft.world.level.block.ChorusFlowerBlock.generatePlant(level, at, level.getRandom(), 8);
    }

    private boolean nextCityPhase() {
        cityPhase++;
        cityIndex = 0;
        setChanged();
        return true;
    }

    // ------------------------------------------------------------------ upkeep

    /** Rooms and tunnels standing in the world now: those of the current tier and below that are not queued. */
    public List<Integer> builtParts() {
        HivePlan plan = plan();
        List<Integer> out = new ArrayList<>();
        if (plan == null) return out;
        for (int code : allPartsUpTo(plan, tier)) if (!queue.contains(code)) out.add(code);
        return out;
    }

    /**
     * Looks for holes: parts known to be damaged first, and every few seconds one more part in turn, which
     * catches holes made by terrain, other mods or anything else no event reported. Holes become repair jobs
     * for the hive's Weavers; with no Weavers about, nothing gets repaired.
     */
    private void repairStep(ServerLevel level) {
        HivePlan plan = plan();
        if (InfestationConfig.REPAIR_RATE.get() <= 0 || plan == null) return;
        List<Integer> built = builtParts();
        if (built.isEmpty()) return;
        expireJobs(level);
        int weavers = liveWorkers(HiveWorkers.Kind.WEAVER);
        int room = JOBS_PER_WEAVER * weavers - repairJobs.size();
        if (room <= 0) return;
        Integer code = null;
        boolean fromDamage = false;
        damaged.retainAll(built);
        if (!damaged.isEmpty()) {
            code = damaged.iterator().next();
            fromDamage = true;
        } else if (++repairTicks % SCAN_EVERY == 0) {
            repairCursor = Math.floorMod(repairCursor, built.size());
            code = built.get(repairCursor);
        }
        if (code == null) return;
        Box box = code >= 0 ? plan.rooms.get(code).box : plan.tunnels.get(-code - 1).box;
        int found = 0;
        if (loaded(level, box)) {
            Set<Integer> builtSet = new HashSet<>(built);
            final int part = code;
            HiveMaintenance.Targets targets = targetCache.computeIfAbsent(part, c -> HiveMaintenance.targets(plan, tier, c, builtSet));
            for (long[] hole : HiveMaintenance.findMissing(level, targets, room, repairJobs.keySet())) {
                BlockPos pos = BlockPos.of(hole[0]);
                repairJobs.put(pos, new RepairJob(pos, hole[1] == 1));
                found++;
            }
        }
        if (found < room) {
            if (fromDamage) damaged.remove(code);
            else repairCursor++;
        }
    }

    /** A hole in the hive waiting to be sealed by a Weaver. */
    public static final class RepairJob {
        public final BlockPos pos;
        public final boolean floor;
        @Nullable
        UUID claimedBy;
        long claimedAt;
        int failures;

        RepairJob(BlockPos pos, boolean floor) {
            this.pos = pos.immutable();
            this.floor = floor;
        }
    }

    public int repairJobs() {
        return repairJobs.size();
    }

    /** Hands out jobs again whose Weaver vanished or took too long. */
    private void expireJobs(ServerLevel level) {
        long now = level.getGameTime();
        for (RepairJob job : repairJobs.values()) {
            if (job.claimedBy != null && (now - job.claimedAt > CLAIM_TIMEOUT || !(level.getEntity(job.claimedBy) instanceof HiveWorker w) || !w.isAlive()))
                job.claimedBy = null;
        }
    }

    /** The open hole nearest to the Weaver, now reserved for it, or null if there is none. */
    @Nullable
    public RepairJob claimRepairJob(HiveWorker weaver) {
        RepairJob best = null;
        double bestDist = Double.MAX_VALUE;
        for (RepairJob job : repairJobs.values()) {
            if (job.claimedBy != null) continue;
            double d = job.pos.distSqr(weaver.blockPosition());
            if (d < bestDist) {
                bestDist = d;
                best = job;
            }
        }
        if (best != null) {
            best.claimedBy = weaver.getUUID();
            best.claimedAt = weaver.level().getGameTime();
        }
        return best;
    }

    /**
     * A Weaver is done with a job. If it set the block (or the hole is gone) the job ends; if it could not reach
     * the hole the job goes back on the list, and once enough Weavers have failed the hive seals it itself.
     */
    public void finishRepairJob(ServerLevel level, RepairJob job, boolean reached) {
        if (repairJobs.get(job.pos) != job) return;
        job.claimedBy = null;
        if (reached) {
            if (HiveMaintenance.patch(level, job.pos, job.floor, tier))
                level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, job.pos, Block.getId(level.getBlockState(job.pos)));
            repairJobs.remove(job.pos);
            setChanged();
            return;
        }
        if (++job.failures >= MAX_JOB_FAILURES) {
            HiveMaintenance.patch(level, job.pos, job.floor, tier);
            repairJobs.remove(job.pos);
            setChanged();
        }
    }

    /** A Weaver dropped a job it had claimed (it was scared off, or its hive went to sleep): someone else may take it. */
    public void releaseRepairJob(RepairJob job) {
        if (repairJobs.get(job.pos) == job) job.claimedBy = null;
    }

    /** Whether the hole is still waiting to be sealed (another Weaver or the hive may have done it already). */
    public boolean jobOpen(ServerLevel level, RepairJob job) {
        if (repairJobs.get(job.pos) != job) return false;
        if (!HiveMaintenance.needsPatch(level.getBlockState(job.pos))) {
            repairJobs.remove(job.pos);
            return false;
        }
        return true;
    }

    /** Ticks a Weaver takes per block: weaverBuildTicks, slower with a low repairRate or the spire down. */
    public int buildTicks(ServerLevel level) {
        double rate = Math.max(0.05, InfestationConfig.REPAIR_RATE.get());
        double spireFactor = spireUp(level) ? 1.0 : 0.5; // a hive whose spire is down can't breathe well
        return Math.max(1, (int) Math.round(InfestationConfig.WEAVER_BUILD_TICKS.get() / (rate * spireFactor)));
    }

    // ------------------------------------------------------------------ workers

    /** How many workers of a kind this hive has out in the world now. */
    public int liveWorkers(HiveWorkers.Kind kind) {
        Set<UUID> set = liveWorkers.get(kind);
        return set == null ? 0 : set.size();
    }

    private Set<UUID> live(HiveWorkers.Kind kind) {
        return liveWorkers.computeIfAbsent(kind, k -> new LinkedHashSet<>());
    }

    private void prune(ServerLevel level, HiveWorkers.Kind kind) {
        live(kind).removeIf(id -> !(level.getEntity(id) instanceof HiveDweller d) || !((Entity) d).isAlive());
    }

    /**
     * A worker or soldier of this hive loaded with its chunk: it may stay if the hive has room for it in its
     * count, otherwise it was already replaced and leaves (it returns to the hive's count, not dies).
     */
    public boolean adopt(ServerLevel level, Mob mob) {
        if (!(mob instanceof HiveDweller dweller)) return false;
        HiveRegistry.Record record = HiveRegistry.get(level).find(worldPosition);
        if (record == null) return false;
        Set<UUID> set = live(dweller.kind());
        if (set.contains(mob.getUUID())) return true;
        prune(level, dweller.kind());
        if (set.size() >= HiveWorkers.population(record, dweller.kind())) return false;
        if (atLiveCap()) return false;
        set.add(mob.getUUID());
        return true;
    }

    /** Brings the hive's workers and soldiers to life, one of each kind per check, up to the hive's count. */
    private void tendWorkers(ServerLevel level) {
        HivePlan plan = plan();
        if (plan == null) return;
        HiveRegistry.Record record = HiveRegistry.get(level).ensure(worldPosition, displayTier());
        for (HiveWorkers.Kind kind : HiveWorkers.Kind.values()) prune(level, kind);
        for (HiveWorkers.Kind kind : HiveWorkers.Kind.values()) {
            // Soldiers are monsters: on Peaceful they would vanish as soon as they hatched.
            if (kind.isMonster() && level.getDifficulty() == Difficulty.PEACEFUL) continue;
            if (atLiveCap()) return;
            if (liveWorkers(kind) < HiveWorkers.population(record, kind)) hatch(level, plan, kind);
        }
    }

    /**
     * True once the hive has [workers] maxLiveMembers members out in the world: the rest of its count waits
     * inside until some of those die or go back in. Claimed wild arthropods are not hive members here.
     */
    private boolean atLiveCap() {
        int cap = InfestationConfig.MAX_LIVE_MEMBERS.get();
        if (cap <= 0) return false;
        int total = 0;
        for (Set<UUID> set : liveWorkers.values()) total += set.size();
        return total >= cap;
    }

    private void hatch(ServerLevel level, HivePlan plan, HiveWorkers.Kind kind) {
        EntityType<? extends Mob> type = switch (kind) {
            case WEAVER -> ModEntities.WEAVER.get();
            case FORAGER -> ModEntities.FORAGER.get();
            case CORPSE_BEETLE -> ModEntities.CORPSE_BEETLE.get();
            case SPITTER -> ModEntities.SPITTER.get();
            case LURKER -> ModEntities.LURKER.get();
            case SWARMLING -> ModEntities.SWARMLING.get();
            case GRAZER -> ModEntities.GRAZER.get();
            case REPLETE -> ModEntities.REPLETE.get();
        };
        // Livestock only hatches into its own room (a grazer pen, a scavenger stash) once the hive has built one.
        RoomType homeType = kind.homeRoom();
        int room = homeType == null ? randomWorkRoom(level.getRandom()) : randomRoomOf(homeType, level.getRandom());
        if (room < 0) return;
        Mob worker = type.create(level);
        if (!(worker instanceof HiveDweller dweller)) return;
        PlannedRoom home = plan.rooms.get(room);
        BlockPos spot = freeSpot(level, worker, home);
        if (spot == null) return;
        worker.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, level.random.nextFloat() * 360f, 0f);
        worker.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.STRUCTURE, null);
        dweller.bindToHive(worldPosition);
        if (homeType != null && worker instanceof HiveWorker hw) {
            hw.setHome(new BlockPos(home.cx, home.floorY, home.cz), Math.max(2, Math.min(home.innerWidth, home.innerDepth) / 2 - 1));
        }
        live(kind).add(worker.getUUID());
        level.addFreshEntity(worker);
    }

    /** A hive member left the hive for good (a Grazer led away): it no longer counts among those out in the world. */
    public void forget(HiveWorkers.Kind kind, UUID id) {
        live(kind).remove(id);
    }

    /** A random built room of the given type, or -1 if the hive has none yet. */
    public int randomRoomOf(RoomType type, RandomSource random) {
        HivePlan plan = plan();
        if (plan == null) return -1;
        List<Integer> rooms = new ArrayList<>();
        for (int code : builtParts()) {
            if (code > 0 && plan.rooms.get(code).type == type) rooms.add(code);
        }
        return rooms.isEmpty() ? -1 : rooms.get(random.nextInt(rooms.size()));
    }

    /** A random built room workers live in: any but the queen's and the core's. -1 if there is none yet. */
    public int randomWorkRoom(RandomSource random) {
        HivePlan plan = plan();
        if (plan == null) return -1;
        List<Integer> rooms = new ArrayList<>();
        for (int code : builtParts()) {
            if (code <= 0) continue;
            if (plan.rooms.get(code).type == RoomType.QUEEN_CHAMBER) continue;
            rooms.add(code);
        }
        return rooms.isEmpty() ? -1 : rooms.get(random.nextInt(rooms.size()));
    }

    @Nullable
    private static BlockPos freeSpot(ServerLevel level, Mob worker, PlannedRoom room) {
        if (!level.isLoaded(new BlockPos(room.cx, room.floorY, room.cz))) return null;
        for (int r = 0; r <= 3; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    BlockPos pos = new BlockPos(room.cx + dx, room.floorY, room.cz + dz);
                    worker.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                    if (level.noCollision(worker) && !level.getBlockState(pos.below()).isAir()) return pos;
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ worker routes

    /** Waypoints through the hive from one position to another (both inside it). */
    public List<BlockPos> routeTo(BlockPos from, BlockPos to) {
        HivePlan plan = plan();
        if (plan == null) return new ArrayList<>();
        Set<Integer> built = new HashSet<>(builtParts());
        int fromRoom = HiveRoutes.nearestRoom(plan, built, from);
        Integer toPart = HiveRoutes.partAt(plan, built, to);
        if (toPart == null || toPart >= 0) {
            return HiveRoutes.between(plan, built, fromRoom, toPart == null ? HiveRoutes.nearestRoom(plan, built, to) : toPart);
        }
        PlannedTunnel t = plan.tunnels.get(-toPart - 1);
        boolean fromA = t.roomB < 0 || HiveRoutes.doorPos(t.doorA).distSqr(to) <= HiveRoutes.doorPos(t.doorB).distSqr(to);
        int end = fromA ? t.roomA : t.roomB;
        List<BlockPos> out = HiveRoutes.between(plan, built, fromRoom, end);
        if (!out.isEmpty()) out.remove(out.size() - 1);
        List<BlockPos> through = new ArrayList<>();
        HiveRoutes.walkTunnel(t, fromA, through);
        for (BlockPos p : through) {
            out.add(p);
            if (p.distSqr(to) < 64) break;
        }
        return out;
    }

    /** The hive's built entrances. */
    public List<PlannedTunnel> entrances() {
        HivePlan plan = plan();
        if (plan == null) return new ArrayList<>();
        return HiveRoutes.entrances(plan, builtSet());
    }

    /** Waypoints from inside the hive out through an entrance to its mouth. */
    public List<BlockPos> routeOut(BlockPos from, PlannedTunnel entrance) {
        HivePlan plan = plan();
        if (plan == null) return new ArrayList<>();
        Set<Integer> built = new HashSet<>(builtParts());
        return HiveRoutes.outThrough(plan, built, HiveRoutes.nearestRoom(plan, built, from), entrance);
    }

    /** Waypoints from outside the hive in through the entrance nearest to {@code from}, ending in a work room. */
    public List<BlockPos> routeIn(BlockPos from, RandomSource random) {
        HivePlan plan = plan();
        List<PlannedTunnel> entrances = entrances();
        if (plan == null || entrances.isEmpty()) return new ArrayList<>();
        PlannedTunnel e = HiveRoutes.nearestEntrance(entrances, from);
        int room = randomWorkRoom(random);
        return HiveRoutes.inThrough(plan, new HashSet<>(builtParts()), e, room < 0 ? e.roomA : room);
    }

    private Set<Integer> builtCache = Set.of();
    private long builtCacheTick = Long.MIN_VALUE;

    /** The built parts as a set, worked out at most once a tick (workers ask often). */
    private Set<Integer> builtSet() {
        long now = level == null ? 0 : level.getGameTime();
        if (now != builtCacheTick) {
            builtCache = new HashSet<>(builtParts());
            builtCacheTick = now;
        }
        return builtCache;
    }

    /** True if the position is inside one of the hive's built rooms or tunnels. */
    public boolean inside(BlockPos pos) {
        HivePlan plan = plan();
        return plan != null && HiveRoutes.partAt(plan, builtSet(), pos) != null;
    }

    /** A block of the hive was broken or blown up: its part is repaired first. */
    public void markDamaged(BlockPos pos) {
        HivePlan plan = plan();
        if (plan == null) return;
        int pad = HiveBuilder.extraLayers(4);
        for (int code : builtParts()) {
            Box box = code >= 0 ? plan.rooms.get(code).box : plan.tunnels.get(-code - 1).box;
            if (box.inflate(pad).contains(pos.getX(), pos.getY(), pos.getZ())) damaged.add(code);
        }
    }

    /**
     * A player (or an explosion) attacked the hive. The hive counts as discovered and remembers the attacker,
     * whose grudge grows by {@code grudge} (raids will be launched from it); the hive closes its doors (the
     * queen chamber's at every tier, more doorways from tier 2).
     */
    public void onAttacked(ServerLevel level, @Nullable UUID attacker, int grudge) {
        HiveRegistry registry = HiveRegistry.get(level);
        HiveRegistry.Record record = registry.ensure(worldPosition, tier);
        record.discovered = true;
        record.lastAttack = level.getGameTime();
        if (attacker != null) {
            record.attackers.add(attacker);
            record.grudge.merge(attacker, grudge, Integer::sum);
        }
        registry.setDirty();
        if (!InfestationConfig.CLOSE_DOORS.get()) return;
        closeDoors(level);
    }

    /** Repair intervals between checks that the queen chamber's doorways are sealed. */
    private static final int SEAL_EVERY = 10;
    private int sealTicks;
    private transient List<BlockPos> queenDoorCells;
    private transient int queenDoorCellsKey = -1;

    private static final int QUEEN_CHECK_EVERY = 5;

    /** Whether the hive's queen has been killed: it no longer grows, spreads or raids. */
    public boolean sterilized() {
        return sterilized;
    }

    /** "alive", "not hatched yet" or "dead (sterilized)", for the hive info command. */
    public String queenStatus() {
        if (sterilized) return "dead (sterilized)";
        return queenSpawned ? "alive" : "not hatched yet";
    }

    /**
     * Hatches the queen in her chamber once it has been built. She is only ever spawned once: when she dies the
     * hive is sterilized, and if her chunk is merely unloaded she is still there when it loads again.
     */
    private void ensureQueen(ServerLevel level) {
        if (queenSpawned || sterilized || queenTier == 0) return;
        HivePlan plan = plan();
        if (plan == null || plan.queenIndex() < 0) return;
        PlannedRoom room = plan.rooms.get(plan.queenIndex());
        BlockPos centre = new BlockPos(room.cx, room.floorY + 1, room.cz);
        if (!level.isLoaded(centre)) return;
        HiveQueen queen = ModEntities.HIVE_QUEEN.get().create(level);
        if (queen == null) return;
        BlockPos spot = queenSpot(level, queen, room);
        if (spot == null) return;
        queen.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, level.random.nextFloat() * 360f, 0f);
        queen.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.STRUCTURE, null);
        int radius = Math.max(4, (room.type.widthAt(Math.min(4, tier)) - 1) / 2);
        queen.bindToHive(worldPosition, centre, radius, displayTier());
        level.addFreshEntity(queen);
        queenSpawned = true;
        queenId = queen.getUUID();
        setChanged();
    }

    /** A free spot on the chamber floor big enough for her, as close to the middle (her dais) as possible. */
    @Nullable
    private static BlockPos queenSpot(ServerLevel level, HiveQueen queen, PlannedRoom room) {
        int y = room.floorY + 1;
        for (int r = 0; r <= 8; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    queen.setPos(room.cx + dx + 0.5, y, room.cz + dz + 0.5);
                    if (level.noCollision(queen)) return new BlockPos(room.cx + dx, y, room.cz + dz);
                }
            }
        }
        return null;
    }

    /** The hive grew: its queen grows tougher with it, if she is around. */
    private void strengthenQueen() {
        if (queenId != null && level instanceof ServerLevel serverLevel
                && serverLevel.getEntity(queenId) instanceof HiveQueen queen) {
            queen.setHiveTier(displayTier());
        }
    }

    /**
     * The queen of the hive whose core is at {@code core} was killed: the hive is sterilized. It stops growing,
     * spreading and raiding for good, though its workers and livestock carry on. Players nearby are told.
     */
    public static void onQueenKilled(ServerLevel level, BlockPos core, BlockPos where) {
        HiveRegistry registry = HiveRegistry.get(level);
        HiveRegistry.Record record = registry.find(core);
        if (record != null) {
            record.sterilized = true;
            registry.setDirty();
        }
        if (level.isLoaded(core) && level.getBlockEntity(core) instanceof HiveCoreBlockEntity be) {
            be.sterilized = true;
            be.queenSpawned = true;
            be.setChanged();
        }
        Component message = Component.translatable("message.jginfest.queen_killed");
        for (ServerPlayer player : level.players()) {
            if (player.blockPosition().closerThan(where, 96)) player.sendSystemMessage(message);
        }
    }

    /** Keeps the queen chamber sealed: any doorway left empty (a door broken, or never placed) gets a closed door. */
    private void sealQueen(ServerLevel level) {
        HivePlan plan = plan();
        if (plan == null || plan.queenIndex() < 0) return;
        List<Integer> built = builtParts();
        int key = tier * 100003 + built.hashCode();
        if (queenDoorCells == null || queenDoorCellsKey != key) {
            queenDoorCells = new ArrayList<>();
            for (int[] site : HiveMaintenance.queenDoorSites(plan, new HashSet<>(built)))
                queenDoorCells.addAll(HiveMaintenance.doorBlocks(plan, tier, site[0], site[1]));
            queenDoorCellsKey = key;
        }
        if (HiveMaintenance.sealQueen(level, queenDoorCells, tier) > 0) setChanged();
    }

    private void closeDoors(ServerLevel level) {
        HivePlan plan = plan();
        if (plan == null) return;
        closingDoors = !HiveMaintenance.closeDoors(level, plan, tier, new HashSet<>(builtParts()));
        setChanged();
    }

    /**
     * How far the hive reaches from its core, horizontally: out to the far edge of its farthest planned room
     * (built or not yet built), at least 8 blocks.
     */
    public double reachRadius() {
        HivePlan plan = plan();
        double far = 8;
        if (plan == null) return far;
        for (PlannedRoom room : plan.rooms) {
            double dx = room.cx - worldPosition.getX(), dz = room.cz - worldPosition.getZ();
            far = Math.max(far, Math.sqrt(dx * dx + dz * dz) + Math.max(room.innerWidth, room.innerDepth) / 2.0);
        }
        return far;
    }

    /**
     * The loaded hive whose territory holds the position, or null: a hive's territory is every height within
     * {@code margin} blocks of its reach (see {@link #reachRadius}). Where territories overlap the nearest core wins.
     */
    @Nullable
    public static HiveCoreBlockEntity territoryAt(ServerLevel level, BlockPos pos, int margin) {
        HiveCoreBlockEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (HiveCoreBlockEntity core : loadedCores(level)) {
            BlockPos c = core.getBlockPos();
            double dx = pos.getX() - c.getX(), dz = pos.getZ() - c.getZ();
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > 1024 || dist > core.reachRadius() + margin || dist >= bestDist) continue;
            best = core;
            bestDist = dist;
        }
        return best;
    }

    /** True if the position lies in one of this hive's built rooms or tunnels (walls included). */
    public boolean contains(BlockPos pos) {
        HivePlan plan = plan();
        if (plan == null) return false;
        int pad = HiveBuilder.extraLayers(4);
        for (int code : builtParts()) {
            Box box = code >= 0 ? plan.rooms.get(code).box : plan.tunnels.get(-code - 1).box;
            if (box.inflate(pad).contains(pos.getX(), pos.getY(), pos.getZ())) return true;
        }
        if (tier >= 4 && (perimeterComplete || !perimeterDone.isEmpty())) {
            HivePerimeter p = perimeter();
            if (p != null && (p.inWallBand(pos.getX(), pos.getZ()) || p.onTower(pos.getX(), pos.getZ()))
                    && pos.getY() > plan.coreRoom().floorY) return true;
        }
        if (endCity && cityGround != Integer.MIN_VALUE) {
            HiveEndCity c = city();
            if (c != null && c.contains(pos.getX(), pos.getY(), pos.getZ())) return true;
        }
        if (spireTop != null && spireRoom >= 0 && spireRoom < plan.rooms.size()) {
            PlannedRoom room = plan.rooms.get(spireRoom);
            int reach = HiveBuilder.SPIRE_REACH;
            return Math.abs(pos.getX() - room.cx) <= reach && Math.abs(pos.getZ() - room.cz) <= reach
                    && pos.getY() > room.floorY + room.innerHeight - 1 && pos.getY() <= spireTop.getY() + 3;
        }
        return false;
    }

    /** Hive cores loaded in this level. */
    public static List<HiveCoreBlockEntity> loadedCores(ServerLevel level) {
        List<HiveCoreBlockEntity> out = new ArrayList<>();
        for (BlockPos corePos : LOADED.getOrDefault(level.dimension(), Set.of())) {
            if (level.isLoaded(corePos) && level.getBlockEntity(corePos) instanceof HiveCoreBlockEntity core) out.add(core);
        }
        return out;
    }

    /** Hive cores loaded in this level whose hive contains the position. */
    public static List<HiveCoreBlockEntity> coresContaining(ServerLevel level, BlockPos pos) {
        List<HiveCoreBlockEntity> out = new ArrayList<>();
        for (HiveCoreBlockEntity core : loadedCores(level)) {
            if (core.getBlockPos().distManhattan(pos) <= 1024 && core.contains(pos)) out.add(core);
        }
        return out;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) LOADED.computeIfAbsent(level.dimension(), k -> ConcurrentHashMap.newKeySet()).add(worldPosition);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && !level.isClientSide) {
            Set<BlockPos> set = LOADED.get(level.dimension());
            if (set != null) set.remove(worldPosition);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (planTag != null) tag.put("Plan", planTag);
        tag.putInt("Tier", tier);
        tag.putIntArray("Queue", queue.stream().mapToInt(Integer::intValue).toArray());
        tag.putIntArray("ThickenQueue", thickenQueue.stream().mapToInt(Integer::intValue).toArray());
        tag.putIntArray("HardenQueue", hardenQueue.stream().mapToInt(Integer::intValue).toArray());
        tag.putInt("HardenCursor", hardenCursor);
        tag.putLongArray("PerimeterDone", perimeterDone.toLongArray());
        tag.putInt("TowersDone", towersDone);
        tag.putBoolean("PerimeterComplete", perimeterComplete);
        tag.putBoolean("EndCity", endCity);
        if (cityX != Integer.MIN_VALUE) {
            tag.putInt("CityX", cityX);
            tag.putInt("CityZ", cityZ);
        }
        if (cityGround != Integer.MIN_VALUE) tag.putInt("CityGround", cityGround);
        tag.putInt("CityPhase", cityPhase);
        tag.putInt("CityIndex", cityIndex);
        tag.putBoolean("CityDone", cityDone);
        tag.putInt("QueenTier", queenTier);
        tag.putBoolean("QueenSpawned", queenSpawned);
        tag.putBoolean("Sterilized", sterilized);
        if (queenId != null) tag.putUUID("QueenId", queenId);
        tag.putInt("RepairCursor", repairCursor);
        tag.putBoolean("ClosingDoors", closingDoors);
        tag.putInt("SpireRoom", spireRoom);
        tag.putInt("SpireTier", spireTier);
        if (spireTop != null) tag.putLong("SpireTop", spireTop.asLong());
        if (spireGround != Integer.MIN_VALUE) tag.putInt("SpireGround", spireGround);
        if (spireHeart != null) tag.putLong("SpireHeart", spireHeart.asLong());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        planTag = tag.contains("Plan") ? tag.getCompound("Plan") : null;
        plan = null;
        tier = Math.max(1, tag.getInt("Tier"));
        queue.clear();
        for (int code : tag.getIntArray("Queue")) queue.add(code);
        thickenQueue.clear();
        for (int code : tag.getIntArray("ThickenQueue")) thickenQueue.add(code);
        hardenQueue.clear();
        for (int code : tag.getIntArray("HardenQueue")) hardenQueue.add(code);
        hardenCursor = tag.getInt("HardenCursor");
        perimeterDone.clear();
        perimeterDone.or(BitSet.valueOf(tag.getLongArray("PerimeterDone")));
        towersDone = tag.getInt("TowersDone");
        perimeterComplete = tag.getBoolean("PerimeterComplete");
        perimeter = null;
        endCity = tag.getBoolean("EndCity");
        cityX = tag.contains("CityX") ? tag.getInt("CityX") : Integer.MIN_VALUE;
        cityZ = tag.contains("CityZ") ? tag.getInt("CityZ") : Integer.MIN_VALUE;
        cityGround = tag.contains("CityGround") ? tag.getInt("CityGround") : Integer.MIN_VALUE;
        cityPhase = tag.getInt("CityPhase");
        cityIndex = tag.getInt("CityIndex");
        cityDone = tag.getBoolean("CityDone");
        city = null;
        citySize = null;
        // Hives saved before queenTier existed: their queen chamber stands at the current tier unless queued.
        queenTier = tag.contains("QueenTier") ? tag.getInt("QueenTier") : (queue.contains(0) ? 0 : tier);
        queenSpawned = tag.getBoolean("QueenSpawned");
        sterilized = tag.getBoolean("Sterilized");
        queenId = tag.hasUUID("QueenId") ? tag.getUUID("QueenId") : null;
        repairCursor = tag.getInt("RepairCursor");
        closingDoors = tag.getBoolean("ClosingDoors");
        spireRoom = tag.contains("SpireRoom") ? tag.getInt("SpireRoom") : -1;
        spireTier = tag.getInt("SpireTier");
        spireTop = tag.contains("SpireTop") ? BlockPos.of(tag.getLong("SpireTop")) : null;
        if (tag.contains("SpireGround")) spireGround = tag.getInt("SpireGround");
        else if (spireTop != null && spireTier > 0)
            spireGround = spireTop.getY() - 1 - HiveBuilder.SPIRE_HEIGHT[Math.min(4, spireTier) - 1]; // spires from before it was saved
        else spireGround = Integer.MIN_VALUE;
        spireHeart = tag.contains("SpireHeart") ? BlockPos.of(tag.getLong("SpireHeart")) : null;
        // Spires built before hearts existed are regrown once, which adds their heart.
        if (spireHeart == null && spireTier > 0) spireTier = 0;
        targetCache.clear();
        synced = false;
    }
}
