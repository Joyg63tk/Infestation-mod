package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.InfestationConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/**
 * A hive's population of workers and soldiers. The hive counts its Weavers, Foragers and Corpse Beetles in its {@link HiveRegistry} record,
 * whether they are walking about in the world or not (an unloaded or sleeping hive keeps them "inside").
 * The core brings the count to life while the hive is awake; a worker killed for real lowers the count, and
 * the queen lays a replacement every hatchMinutes of hive time until the count is full again.
 * <p>
 * Foragers feed the hive: its growth speed runs from foodBaseline with no Foragers up to full speed with
 * every Forager alive, so killing them slows the hive down until the queen has replaced them.
 */
public final class HiveWorkers {
    public enum Kind {
        WEAVER, FORAGER,
        /** The hive's soldier caste. */
        CORPSE_BEETLE;
    }

    private HiveWorkers() {}

    /** How many workers of a kind a hive of this tier keeps, after the hive size multiplier. */
    public static int wanted(Kind kind, int tier) {
        int base = InfestationConfig.forTier(switch (kind) {
            case WEAVER -> InfestationConfig.WEAVERS_PER_TIER;
            case FORAGER -> InfestationConfig.FORAGERS_PER_TIER;
            case CORPSE_BEETLE -> InfestationConfig.CORPSE_BEETLES_PER_TIER;
        }, tier);
        if (base <= 0) return 0;
        return Math.max(1, (int) Math.round(base * InfestationConfig.SIZE_MULTIPLIER.get()));
    }

    /** The hive's count of a kind of worker. A hive that has never counted them starts with a full brood. */
    public static int population(HiveRegistry.Record record, Kind kind) {
        if (record.weavers < 0) record.weavers = wanted(Kind.WEAVER, record.tier);
        if (record.foragers < 0) record.foragers = wanted(Kind.FORAGER, record.tier);
        if (record.corpseBeetles < 0) record.corpseBeetles = wanted(Kind.CORPSE_BEETLE, record.tier);
        return switch (kind) {
            case WEAVER -> record.weavers;
            case FORAGER -> record.foragers;
            case CORPSE_BEETLE -> record.corpseBeetles;
        };
    }

    private static void set(HiveRegistry.Record record, Kind kind, int value) {
        switch (kind) {
            case WEAVER -> record.weavers = value;
            case FORAGER -> record.foragers = value;
            case CORPSE_BEETLE -> record.corpseBeetles = value;
        }
    }

    /** Growth speed multiplier from food: foodBaseline with no Foragers, 1 with a full set. */
    public static double foodFactor(HiveRegistry.Record record) {
        int wanted = wanted(Kind.FORAGER, record.tier);
        if (wanted <= 0) return 1;
        double base = InfestationConfig.FOOD_BASELINE.get();
        double share = Math.min(1.0, population(record, Kind.FORAGER) / (double) wanted);
        return base + (1 - base) * share;
    }

    /**
     * Runs the queen's brood for {@code ticks} of hive time: one missing worker comes back every hatchMinutes,
     * Foragers first (the hive is hungry), then Corpse Beetles (its guard), then Weavers. A sterilized hive lays
     * no more eggs.
     *
     * @return true if the population changed
     */
    public static boolean breed(HiveRegistry.Record record, long ticks) {
        int weavers = population(record, Kind.WEAVER), foragers = population(record, Kind.FORAGER);
        int beetles = population(record, Kind.CORPSE_BEETLE);
        int wantWeavers = wanted(Kind.WEAVER, record.tier), wantForagers = wanted(Kind.FORAGER, record.tier);
        int wantBeetles = wanted(Kind.CORPSE_BEETLE, record.tier);
        // A hive that shrank its wanted count (config change) keeps the extra workers until they die.
        if (record.sterilized || (weavers >= wantWeavers && foragers >= wantForagers && beetles >= wantBeetles)) {
            record.brood = 0;
            return false;
        }
        long per = Math.max(1, Math.round(InfestationConfig.HATCH_MINUTES.get() * 1200));
        record.brood += ticks;
        boolean changed = false;
        while (record.brood >= per) {
            record.brood -= per;
            if (foragers < wantForagers) set(record, Kind.FORAGER, ++foragers);
            else if (beetles < wantBeetles) set(record, Kind.CORPSE_BEETLE, ++beetles);
            else if (weavers < wantWeavers) set(record, Kind.WEAVER, ++weavers);
            else {
                record.brood = 0;
                break;
            }
            changed = true;
        }
        return changed;
    }

    /** A worker of the hive whose core is at {@code core} died: the hive has one fewer until the queen replaces it. */
    public static void onDied(ServerLevel level, BlockPos core, Kind kind) {
        HiveRegistry registry = HiveRegistry.get(level);
        HiveRegistry.Record record = registry.find(core);
        if (record == null) return;
        set(record, kind, Math.max(0, population(record, kind) - 1));
        registry.setDirty();
    }

    /** The record of the hive whose core is at {@code core}, or null if that hive is gone. */
    @Nullable
    public static HiveRegistry.Record record(ServerLevel level, BlockPos core) {
        return HiveRegistry.get(level).find(core);
    }
}
