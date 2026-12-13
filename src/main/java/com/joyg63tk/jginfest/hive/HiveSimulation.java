package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.hive.plan.HivePlanner;
import com.joyg63tk.jginfest.hive.plan.PlannerSettings;
import com.joyg63tk.jginfest.registry.ModBlocks;
import com.joyg63tk.jginfest.world.HiveStructure;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Runs hives while nobody is looking. Each dimension has a hive clock that only moves while players are
 * online (by default). Every minute of hive time, discovered hives bank growth and climb tiers, and hives of
 * tier 3 and up spread to new sites. Undiscovered hives stay dormant.
 * <p>
 * An unloaded hive only changes numbers in the {@link HiveRegistry}; its core catches up (queues the new
 * rooms) when its chunks load again. A hive can only gain maxCatchUpTiers tiers between visits. New hives
 * from spreading are built when a player first loads their area, as undiscovered tier 1 hives.
 */
@EventBusSubscriber(modid = Infestation.MODID)
public final class HiveSimulation {
    /** Hive time between simulation steps, in ticks. */
    public static final int STEP = 1200;
    private static final long DAY = 24000;
    /** Spread hives keep at least this far from other hives and sites. */
    private static final int MIN_HIVE_SPACING = 200;
    /** Spread sites are not built while a player is this close, so a hive never appears around someone. */
    private static final int MATERIALISE_CLEARANCE = 64;

    private HiveSimulation() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        boolean timePasses = server.getPlayerList().getPlayerCount() > 0 || !InfestationConfig.GROW_ONLY_WITH_PLAYERS_ONLINE.get();
        int tick = server.getTickCount();
        for (ServerLevel level : server.getAllLevels()) {
            HiveRegistry registry = HiveRegistry.get(level);
            if (tick % 20 == 0) HiveAwake.update(level);
            if (tick % 100 == 50 && !registry.spreadSites().isEmpty()) materialiseSpreadSites(level, registry);
            if (!timePasses || registry.hives().isEmpty()) continue;
            registry.advanceClock(1);
            if (registry.clock() % STEP == 0) step(level, registry);
        }
    }

    /** Advances the hive clock by {@code ticks}, in whole simulation steps (used by the test command). */
    public static void simulate(ServerLevel level, long ticks) {
        HiveRegistry registry = HiveRegistry.get(level);
        for (long t = 0; t < ticks; t += STEP) {
            registry.advanceClock(STEP);
            step(level, registry);
        }
    }

    private static void step(ServerLevel level, HiveRegistry registry) {
        boolean simulateUnloaded = InfestationConfig.SIMULATE_UNLOADED_HIVES.get();
        int maxCatchUp = InfestationConfig.MAX_CATCH_UP_TIERS.get();
        List<HiveRegistry.Record> records = new ArrayList<>(registry.hives());
        for (HiveRegistry.Record record : records) {
            registry.rebuildDue(record);
            // The queen replaces lost workers, discovered or not (a dormant hive still has its workers about).
            HiveWorkers.breed(record, STEP);
            // Undiscovered hives lie dormant; a hive whose queen was killed never grows or spreads again.
            if (!record.discovered || record.sterilized) continue;
            HiveCoreBlockEntity core = loadedCore(level, record.core);
            if (core != null) {
                record.tier = Math.max(record.tier, core.displayTier());
                record.visitTier = record.tier;
            }
            boolean active = core != null || simulateUnloaded;
            if (record.tier < maxTier(record) && active && (core != null || record.tier < record.visitTier + maxCatchUp)) {
                record.growth += Math.round(STEP * record.growthFactor() * HiveWorkers.foodFactor(record));
                long need = daysForTier(record.tier) * DAY;
                if (record.growth >= need) {
                    record.growth -= need;
                    record.tier++;
                    if (core != null) core.grow();
                    announceEvolution(level, record);
                    if (record.tier == 3) record.lastSpread = registry.clock();
                }
            }
            long interval = InfestationConfig.SPREAD_INTERVAL_DAYS.get() * DAY;
            if (record.tier >= 3 && active && registry.clock() - record.lastSpread >= interval) {
                record.lastSpread = registry.clock();
                BlockPos site = pickSpreadSite(level, registry, record.core);
                if (site != null) registry.addSpreadSite(site);
            }
        }
        registry.setDirty();
    }

    /** Every player on the server hears it when a hive grows: the danger is rising somewhere. */
    private static void announceEvolution(ServerLevel level, HiveRegistry.Record record) {
        if (!InfestationConfig.ANNOUNCE_HIVE_EVOLUTION.get()) return;
        MutableComponent message = Component.translatable("message.jginfest.hive_evolved." + Math.min(5, record.tier));
        if (InfestationConfig.ANNOUNCE_HIVE_LOCATION.get()) {
            int x = Math.round(record.core.getX() / 100f) * 100, z = Math.round(record.core.getZ() / 100f) * 100;
            message.append(Component.translatable("message.jginfest.hive_evolved.location", x, z));
        }
        level.getServer().getPlayerList().broadcastSystemMessage(message.withStyle(ChatFormatting.DARK_PURPLE), false);
    }

    /** Tier 4 is the top for most hives; the share picked by tier5Chance go on to tier 5 and its End city. */
    private static int maxTier(HiveRegistry.Record record) {
        return HiveTiering.ascends(record.core) ? 5 : 4;
    }

    private static long daysForTier(int tier) {
        List<? extends Integer> days = InfestationConfig.DAYS_PER_TIER.get();
        if (days.isEmpty()) return 3;
        return Math.max(1, days.get(Math.min(tier - 1, days.size() - 1)));
    }

    @Nullable
    private static HiveCoreBlockEntity loadedCore(ServerLevel level, BlockPos pos) {
        if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return null;
        return level.getBlockEntity(pos) instanceof HiveCoreBlockEntity core ? core : null;
    }

    @Nullable
    private static BlockPos pickSpreadSite(ServerLevel level, HiveRegistry registry, BlockPos parent) {
        RandomSource random = level.getRandom();
        int min = InfestationConfig.SPREAD_MIN_DISTANCE.get();
        int max = Math.max(min, InfestationConfig.SPREAD_MAX_DISTANCE.get());
        BlockPos spawn = level.getSharedSpawnPos();
        int protection = InfestationConfig.SPAWN_PROTECTION_RADIUS.get();
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double dist = min + random.nextDouble() * (max - min);
            int x = parent.getX() + (int) Math.round(Math.cos(angle) * dist);
            int z = parent.getZ() + (int) Math.round(Math.sin(angle) * dist);
            if (!level.getWorldBorder().isWithinBounds(x, z)) continue;
            if (Math.hypot(x - spawn.getX(), z - spawn.getZ()) < protection) continue;
            if (tooClose(registry, x, z)) continue;
            return new BlockPos(x, 0, z);
        }
        return null;
    }

    private static boolean tooClose(HiveRegistry registry, int x, int z) {
        long minSq = (long) MIN_HIVE_SPACING * MIN_HIVE_SPACING;
        for (HiveRegistry.Record r : registry.hives()) {
            long dx = r.core.getX() - x, dz = r.core.getZ() - z;
            if (dx * dx + dz * dz < minSq) return true;
        }
        for (BlockPos s : registry.spreadSites()) {
            long dx = s.getX() - x, dz = s.getZ() - z;
            if (dx * dx + dz * dz < minSq) return true;
        }
        return false;
    }

    /**
     * Builds the hives waiting at spread sites whose area is loaded and that no player is standing near.
     * The plan is seeded from the site, so a site that has to wait plans the same hive next time.
     */
    private static void materialiseSpreadSites(ServerLevel level, HiveRegistry registry) {
        for (Iterator<BlockPos> it = registry.spreadSites().iterator(); it.hasNext(); ) {
            BlockPos site = it.next();
            int x = site.getX(), z = site.getZ();
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            if (playerNear(level, x, z)) continue;
            BlockPos surface = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, site).below();
            if (!level.getFluidState(surface).isEmpty()) {
                it.remove();
                registry.setDirty();
                continue;
            }
            int ground = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
            int minY = level.getMinBuildHeight() + 8;
            int floorY = Math.max(minY + 4, ground - 52);
            PlannerSettings settings = HiveStructure.settings(minY,
                    (px, pz) -> level.hasChunk(px >> 4, pz >> 4) ? level.getHeight(Heightmap.Types.OCEAN_FLOOR, px, pz) - 1 : ground,
                    (px, pz) -> level.hasChunk(px >> 4, pz >> 4) ? level.getHeight(Heightmap.Types.WORLD_SURFACE, px, pz) - 1 : ground);
            HivePlan plan = HivePlanner.plan(settings, level.getSeed() ^ site.asLong(), x, floorY, z);
            int[] c = plan.corePos();
            BlockPos corePos = new BlockPos(c[0], c[1], c[2]);
            if (!level.hasChunk(corePos.getX() >> 4, corePos.getZ() >> 4)) continue;
            it.remove();
            registry.setDirty();
            level.setBlock(corePos, ModBlocks.HIVE_CORE.get().defaultBlockState(), Block.UPDATE_ALL);
            if (level.getBlockEntity(corePos) instanceof HiveCoreBlockEntity core) {
                core.initialize(plan, 1, HiveCoreBlockEntity.allPartsUpTo(plan, 1));
                Infestation.LOGGER.debug("A spreading hive founded a new hive at {}", corePos);
            }
            return; // one new hive per pass
        }
    }

    private static boolean playerNear(ServerLevel level, int x, int z) {
        for (var player : level.players()) {
            double dx = player.getX() - x, dz = player.getZ() - z;
            if (dx * dx + dz * dz < (double) MATERIALISE_CLEARANCE * MATERIALISE_CLEARANCE) return true;
        }
        return false;
    }
}
