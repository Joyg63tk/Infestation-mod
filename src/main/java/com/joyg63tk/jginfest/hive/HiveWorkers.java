package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.hive.plan.RoomType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/**
 * A hive's population of workers, soldiers and livestock. The hive counts its Weavers, Foragers, Corpse Beetles,
 * Spitters, Lurkers, Swarmlings, Grazers and Repletes in its {@link HiveRegistry} record,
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
        CORPSE_BEETLE,
        /** Ranged sentries, tier 2 and up. */
        SPITTER,
        /** Ambushers that hide in burrows in the hive's walls. */
        LURKER,
        /** Small, fast hit-and-run biters, dangerous in numbers. New ones need a standing clutch mound. */
        SWARMLING,
        /** Livestock that lives in grazer pens and makes honeydew. */
        GRAZER,
        /** Living storage in scavenger stashes that trades with players. */
        REPLETE;

        /** Hostile kinds: they don't hatch on Peaceful, where they would vanish at once. */
        public boolean isMonster() {
            return this == CORPSE_BEETLE || this == SPITTER || this == LURKER || this == SWARMLING;
        }

        /** The room type this kind lives in, or null for kinds that use any work room. */
        @Nullable
        public RoomType homeRoom() {
            return switch (this) {
                case GRAZER -> RoomType.GRAZER_PEN;
                case REPLETE -> RoomType.SCAVENGER_STASH;
                default -> null;
            };
        }
    }

    /** The order the queen replaces lost hive members in: food first, then guards, builders and the rest. */
    private static final Kind[] BREED_ORDER = {Kind.FORAGER, Kind.CORPSE_BEETLE, Kind.SPITTER, Kind.LURKER, Kind.SWARMLING, Kind.WEAVER, Kind.GRAZER, Kind.REPLETE};

    private HiveWorkers() {}

    /** How many workers of a kind a hive of this tier keeps, after the hive size multiplier. */
    public static int wanted(Kind kind, int tier) {
        int base = InfestationConfig.forTier(switch (kind) {
            case WEAVER -> InfestationConfig.WEAVERS_PER_TIER;
            case FORAGER -> InfestationConfig.FORAGERS_PER_TIER;
            case CORPSE_BEETLE -> InfestationConfig.CORPSE_BEETLES_PER_TIER;
            case SPITTER -> InfestationConfig.SPITTERS_PER_TIER;
            case LURKER -> InfestationConfig.LURKERS_PER_TIER;
            case SWARMLING -> InfestationConfig.SWARMLINGS_PER_TIER;
            case GRAZER -> InfestationConfig.GRAZERS_PER_TIER;
            case REPLETE -> InfestationConfig.REPLETES_PER_TIER;
        }, tier);
        if (base <= 0) return 0;
        return Math.max(1, (int) Math.round(base * InfestationConfig.SIZE_MULTIPLIER.get()));
    }

    /** The hive's count of a kind of worker. A hive that has never counted them starts with a full brood. */
    public static int population(HiveRegistry.Record record, Kind kind) {
        if (record.weavers < 0) record.weavers = wanted(Kind.WEAVER, record.tier);
        if (record.foragers < 0) record.foragers = wanted(Kind.FORAGER, record.tier);
        if (record.corpseBeetles < 0) record.corpseBeetles = wanted(Kind.CORPSE_BEETLE, record.tier);
        if (record.spitters < 0) record.spitters = wanted(Kind.SPITTER, record.tier);
        if (record.lurkers < 0) record.lurkers = wanted(Kind.LURKER, record.tier);
        if (record.swarmlings < 0) record.swarmlings = wanted(Kind.SWARMLING, record.tier);
        if (record.grazers < 0) record.grazers = wanted(Kind.GRAZER, record.tier);
        if (record.repletes < 0) record.repletes = wanted(Kind.REPLETE, record.tier);
        return switch (kind) {
            case WEAVER -> record.weavers;
            case FORAGER -> record.foragers;
            case CORPSE_BEETLE -> record.corpseBeetles;
            case SPITTER -> record.spitters;
            case LURKER -> record.lurkers;
            case SWARMLING -> record.swarmlings;
            case GRAZER -> record.grazers;
            case REPLETE -> record.repletes;
        };
    }

    private static void set(HiveRegistry.Record record, Kind kind, int value) {
        switch (kind) {
            case WEAVER -> record.weavers = value;
            case FORAGER -> record.foragers = value;
            case CORPSE_BEETLE -> record.corpseBeetles = value;
            case SPITTER -> record.spitters = value;
            case LURKER -> record.lurkers = value;
            case SWARMLING -> record.swarmlings = value;
            case GRAZER -> record.grazers = value;
            case REPLETE -> record.repletes = value;
        }
    }

    /**
     * Growth speed multiplier from food: foodBaseline with no Foragers, 1 with a full set. Foragers also milk the
     * hive's Grazers: in a hive that keeps Grazers, grazerFoodShare of what the Foragers bring in is honeydew, so
     * losing Grazers slows growth too.
     */
    public static double foodFactor(HiveRegistry.Record record) {
        int wanted = wanted(Kind.FORAGER, record.tier);
        if (wanted <= 0) return 1;
        double base = InfestationConfig.FOOD_BASELINE.get();
        double share = Math.min(1.0, population(record, Kind.FORAGER) / (double) wanted);
        int wantGrazers = wanted(Kind.GRAZER, record.tier);
        if (wantGrazers > 0) {
            double g = InfestationConfig.GRAZER_FOOD_SHARE.get();
            double grazers = Math.min(1.0, population(record, Kind.GRAZER) / (double) wantGrazers);
            share *= 1 - g + g * grazers;
        }
        return base + (1 - base) * share;
    }

    /**
     * Runs the queen's brood for {@code ticks} of hive time: one missing hive member comes back every hatchMinutes,
     * Foragers first (the hive is hungry), then Corpse Beetles and Spitters (its guard), Weavers, Grazers and Repletes. A
     * sterilized hive lays no more eggs.
     *
     * @return true if the population changed
     */
    public static boolean breed(HiveRegistry.Record record, long ticks) {
        // A hive that shrank its wanted count (config change) keeps the extra members until they die.
        if (record.sterilized || missing(record) == null) {
            record.brood = 0;
            return false;
        }
        long per = Math.max(1, Math.round(InfestationConfig.HATCH_MINUTES.get() * 1200));
        record.brood += ticks;
        boolean changed = false;
        while (record.brood >= per) {
            record.brood -= per;
            Kind kind = missing(record);
            if (kind == null) {
                record.brood = 0;
                break;
            }
            set(record, kind, population(record, kind) + 1);
            changed = true;
        }
        return changed;
    }

    /** The first kind in breeding order the hive has fewer of than it wants, or null if it is full. */
    @Nullable
    private static Kind missing(HiveRegistry.Record record) {
        for (Kind kind : BREED_ORDER) {
            // Swarmlings hatch from the clutch mounds: with every mound down, the queen lays none.
            if (kind == Kind.SWARMLING && !record.isUp(InfrastructureType.CLUTCH_MOUND)) continue;
            if (population(record, kind) < wanted(kind, record.tier)) return kind;
        }
        return null;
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
