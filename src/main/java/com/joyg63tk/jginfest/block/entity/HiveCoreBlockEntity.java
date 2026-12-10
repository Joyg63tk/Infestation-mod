package com.joyg63tk.jginfest.block.entity;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.hive.HiveBuilder;
import com.joyg63tk.jginfest.hive.HiveMaintenance;
import com.joyg63tk.jginfest.hive.HivePlanNbt;
import com.joyg63tk.jginfest.hive.plan.Box;
import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.hive.plan.PlannedRoom;
import com.joyg63tk.jginfest.hive.plan.PlannedTunnel;
import com.joyg63tk.jginfest.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Iterator;
import java.util.List;

/**
 * The hive's memory. It keeps the full tier 4 plan, the current tier and a queue of rooms and tunnels that
 * still have to be built: parts world generation could not reach, and parts added when the hive grows.
 * Queued parts are built a few seconds apart, and only once all of their chunks are loaded.
 * <p>
 * Growth is a stub for now: {@link #grow} is only called from the /jginfest command. Discovery (a player
 * kills a hive member) and food from Foragers and mushroom farms will drive it once mobs exist.
 */
public class HiveCoreBlockEntity extends BlockEntity {
    private static final int BUILD_INTERVAL = 40;
    private static final int REPAIR_INTERVAL = 20;
    /** Blocks patched per second at tiers 1 to 4, before the repairRate config. */
    private static final int[] REPAIR_PER_SECOND = {2, 3, 4, 6};
    /** Loaded hive cores per dimension, so an attack on a hive block can find its hive. */
    private static final Map<ResourceKey<Level>, Set<BlockPos>> LOADED = new ConcurrentHashMap<>();

    @Nullable
    private CompoundTag planTag;
    @Nullable
    private HivePlan plan;
    private int tier = 1;
    /** Queued parts, in build order. A room is its id; a tunnel is -(id + 1). */
    private final List<Integer> queue = new ArrayList<>();
    /** Set once a player has discovered the hive. Not used until mobs exist. */
    private boolean discovered;
    /** Food stockpile that will pay for growth. Not used until mobs exist. */
    private int food;
    /** Next room or tunnel the repair pass looks at, as an index into the built parts. */
    private int repairCursor;
    /** True while some door could not close yet (a player stood in it, or its chunk was unloaded). */
    private boolean closingDoors;

    public HiveCoreBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HIVE_CORE.get(), pos, state);
    }

    /** Sets up a freshly placed hive. {@code pending} lists parts of tier {@code <= tier} still to build. */
    public void initialize(HivePlan plan, int tier, List<Integer> pending) {
        this.plan = plan;
        this.planTag = HivePlanNbt.savePlan(plan);
        this.tier = tier;
        this.queue.clear();
        this.queue.addAll(pending);
        setChanged();
    }

    public static List<Integer> allPartsUpTo(HivePlan plan, int tier) {
        List<Integer> out = new ArrayList<>();
        for (PlannedRoom r : plan.rooms) if (r.tier <= tier) out.add(r.id);
        for (PlannedTunnel t : plan.tunnels) if (t.tier <= tier) out.add(-(t.id + 1));
        return out;
    }

    public int tier() {
        return tier;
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
        long time = level.getGameTime();
        if (!core.queue.isEmpty() && time % BUILD_INTERVAL == Math.floorMod(pos.asLong(), BUILD_INTERVAL)) core.buildQueued(serverLevel, 1);
        if (time % REPAIR_INTERVAL == Math.floorMod(pos.asLong(), REPAIR_INTERVAL)) {
            core.repairStep(serverLevel);
            if (core.closingDoors) core.closeDoors(serverLevel);
        }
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

    /** Patches holes in one built room or tunnel; moves on to the next once that one is whole. */
    private void repairStep(ServerLevel level) {
        double rate = InfestationConfig.REPAIR_RATE.get();
        HivePlan plan = plan();
        if (rate <= 0 || plan == null) return;
        List<Integer> built = builtParts();
        if (built.isEmpty()) return;
        repairCursor = Math.floorMod(repairCursor, built.size());
        int code = built.get(repairCursor);
        Box box = code >= 0 ? plan.rooms.get(code).box : plan.tunnels.get(-code - 1).box;
        int budget = Math.max(1, (int) Math.round(REPAIR_PER_SECOND[tier - 1] * rate));
        int placed = loaded(level, box) ? HiveMaintenance.repair(level, plan, tier, code, new HashSet<>(built), budget) : 0;
        if (placed < budget) repairCursor++;
        if (placed > 0) setChanged();
    }

    /** A player attacked the hive. Hives of tier 2 and up seal their tunnels with doors. */
    public void onAttacked(ServerLevel level) {
        if (tier < 2 || !InfestationConfig.CLOSE_DOORS.get()) return;
        closeDoors(level);
    }

    private void closeDoors(ServerLevel level) {
        HivePlan plan = plan();
        if (plan == null) return;
        closingDoors = !HiveMaintenance.closeDoors(level, plan, tier, new HashSet<>(builtParts()));
        setChanged();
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
        return false;
    }

    /** Hive cores loaded in this level whose hive contains the position. */
    public static List<HiveCoreBlockEntity> coresContaining(ServerLevel level, BlockPos pos) {
        List<HiveCoreBlockEntity> out = new ArrayList<>();
        for (BlockPos corePos : LOADED.getOrDefault(level.dimension(), Set.of())) {
            if (corePos.distManhattan(pos) > 1024 || !level.isLoaded(corePos)) continue;
            if (level.getBlockEntity(corePos) instanceof HiveCoreBlockEntity core && core.contains(pos)) out.add(core);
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
                new HiveBuilder(level, HivePlanNbt.toBoundingBox(room.box.inflate(HiveBuilder.extraLayers(4))), tier).buildRoom(room);
            } else {
                int id = -code - 1;
                if (id >= plan.tunnels.size()) {
                    it.remove();
                    continue;
                }
                PlannedTunnel t = plan.tunnels.get(id);
                if (queue.contains(t.roomA) || (t.roomB >= 0 && queue.contains(t.roomB))) continue;
                if (!loaded(level, t.box)) continue;
                new HiveBuilder(level, HivePlanNbt.toBoundingBox(t.box.inflate(HiveBuilder.extraLayers(4))), tier)
                        .buildTunnel(t, plan.rooms.get(t.roomA), t.roomB >= 0 ? plan.rooms.get(t.roomB) : null);
            }
            it.remove();
            built++;
        }
        if (built > 0) setChanged();
        return built;
    }

    static boolean loaded(ServerLevel level, Box box) {
        box = box.inflate(HiveBuilder.extraLayers(4));
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++)
                if (!level.hasChunk(cx, cz)) return false;
        return true;
    }

    /**
     * Raises the hive one tier: the queen chamber is rebuilt bigger, the next tier's rooms and tunnels are
     * queued, and tunnels into the queen chamber are cut again through its new walls.
     *
     * @return false if the hive is already tier 4 or has no plan
     */
    public boolean grow() {
        HivePlan plan = plan();
        if (plan == null || tier >= 4) return false;
        tier++;
        queue.remove(Integer.valueOf(0));
        queue.add(0, 0);
        for (PlannedRoom r : plan.rooms) if (r.tier == tier && !queue.contains(r.id)) queue.add(r.id);
        for (PlannedTunnel t : plan.tunnels) {
            int code = -(t.id + 1);
            boolean touchesQueen = t.roomA == 0 || t.roomB == 0;
            if ((t.tier == tier || (t.tier < tier && touchesQueen)) && !queue.contains(code)) queue.add(code);
        }
        setChanged();
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (planTag != null) tag.put("Plan", planTag);
        tag.putInt("Tier", tier);
        tag.putIntArray("Queue", queue.stream().mapToInt(Integer::intValue).toArray());
        tag.putBoolean("Discovered", discovered);
        tag.putInt("Food", food);
        tag.putInt("RepairCursor", repairCursor);
        tag.putBoolean("ClosingDoors", closingDoors);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        planTag = tag.contains("Plan") ? tag.getCompound("Plan") : null;
        plan = null;
        tier = Math.max(1, tag.getInt("Tier"));
        queue.clear();
        for (int code : tag.getIntArray("Queue")) queue.add(code);
        discovered = tag.getBoolean("Discovered");
        food = tag.getInt("Food");
        repairCursor = tag.getInt("RepairCursor");
        closingDoors = tag.getBoolean("ClosingDoors");
    }
}
