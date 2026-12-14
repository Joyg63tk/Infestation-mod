package com.joyg63tk.jginfest.hive;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Every hive in a dimension, kept in the world save so hives can be tracked and grown while their chunks
 * are not loaded. The hive core is the source of truth for the plan and what is built; this record holds
 * what the simulation needs: tier, discovery, growth progress and who attacked the hive.
 * <p>
 * It also keeps the dimension's hive clock, which only runs while players are online (by default), and the
 * sites where spreading hives will found new hives once those areas are loaded.
 */
public final class HiveRegistry extends SavedData {
    private static final String NAME = "jginfest_hives";

    public static final class Record {
        public final BlockPos core;
        public int tier;
        public boolean discovered;
        /** The queen was killed: the hive no longer grows, spreads or raids. */
        public boolean sterilized;
        /** Hive time banked towards the next tier, in ticks. */
        public long growth;
        /** The hive's tier when a player was last near it. Unloaded hives grow at most maxCatchUpTiers past it. */
        public int visitTier;
        /** Hive clock time of the last spread (or of reaching tier 3). */
        public long lastSpread;
        /** Game time of the last attack. */
        public long lastAttack = Long.MIN_VALUE / 2;
        /** Players who attacked this hive, for raids. */
        public final Set<UUID> attackers = new LinkedHashSet<>();
        /** How much each attacker has angered this hive. Raids will be launched from it. */
        public final Map<UUID, Integer> grudge = new LinkedHashMap<>();
        /** The hive's structures, by heart position. */
        public final Map<BlockPos, Infrastructure> infrastructure = new LinkedHashMap<>();
        /**
         * Population: how many Weavers, Foragers, Corpse Beetles, Spitters, Lurkers, Swarmlings, Grazers and Repletes the hive has, alive in the world or waiting
         * in the hive while it is not loaded. -1 until first set (a new hive starts with a full brood).
         */
        public int weavers = -1, foragers = -1, corpseBeetles = -1, spitters = -1, lurkers = -1, swarmlings = -1, grazers = -1, repletes = -1;
        /** Hive time banked towards the queen's next replacement worker, in ticks. */
        public long brood;

        /** True if at least one structure of the type stands, or the hive has none of that type yet. */
        public boolean isUp(InfrastructureType type) {
            boolean any = false;
            for (Infrastructure i : infrastructure.values()) {
                if (i.type != type) continue;
                if (i.isUp()) return true;
                any = true;
            }
            return !any;
        }

        /** Growth speed multiplier from the structures that are down. */
        public double growthFactor() {
            double f = 1;
            for (Infrastructure i : infrastructure.values()) if (!i.isUp()) f *= i.type.growthWhileDown;
            return f;
        }

        Record(BlockPos core, int tier) {
            this.core = core.immutable();
            this.tier = tier;
            this.visitTier = tier;
        }
    }

    public static final class Infrastructure {
        public final InfrastructureType type;
        /** Hive clock time when the structure is rebuilt; 0 while it stands. */
        public long downUntil;

        Infrastructure(InfrastructureType type) {
            this.type = type;
        }

        public boolean isUp() {
            return downUntil == 0;
        }
    }

    private final Map<BlockPos, Record> hives = new LinkedHashMap<>();
    private final List<BlockPos> spreadSites = new ArrayList<>();
    /** Hive time in ticks: counts only while hive time passes (see growOnlyWithPlayersOnline). */
    private long clock;

    public static HiveRegistry get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(HiveRegistry::new, HiveRegistry::load, null), NAME);
    }

    public long clock() {
        return clock;
    }

    public void advanceClock(long ticks) {
        clock += ticks;
        setDirty();
    }

    public Collection<Record> hives() {
        return hives.values();
    }

    @Nullable
    public Record find(BlockPos core) {
        return hives.get(core);
    }

    /** The record for a hive core, created at the core's tier if missing. */
    public Record ensure(BlockPos core, int tier) {
        Record record = hives.get(core);
        if (record == null) {
            record = new Record(core, tier);
            hives.put(record.core, record);
            setDirty();
        }
        return record;
    }

    /** Records a structure's heart for a hive. A structure that is already known keeps its status. */
    public void addInfrastructure(BlockPos core, BlockPos heart, InfrastructureType type) {
        Record record = hives.get(core);
        if (record == null) return;
        Infrastructure existing = record.infrastructure.get(heart);
        if (existing != null && existing.type == type) return;
        record.infrastructure.put(heart.immutable(), new Infrastructure(type));
        setDirty();
    }

    /**
     * A structure's heart was destroyed: the structure is down until the hive rebuilds it.
     *
     * @return the hive it belongs to, or null if the heart belongs to no hive or the structure was down already
     */
    @Nullable
    public Record takeDown(BlockPos heart) {
        for (Record r : hives.values()) {
            Infrastructure i = r.infrastructure.get(heart);
            if (i == null) continue;
            if (!i.isUp()) return null;
            long days = com.joyg63tk.jginfest.InfestationConfig.INFRASTRUCTURE_REBUILD_DAYS.get();
            i.downUntil = Math.max(1, clock + days * 24000L);
            setDirty();
            return r;
        }
        return null;
    }

    /** Brings back structures whose rebuild time has come. Returns true if any came back. */
    public boolean rebuildDue(Record record) {
        boolean any = false;
        for (Infrastructure i : record.infrastructure.values()) {
            if (!i.isUp() && clock >= i.downUntil) {
                i.downUntil = 0;
                any = true;
            }
        }
        if (any) setDirty();
        return any;
    }

    public void remove(BlockPos core) {
        if (hives.remove(core) != null) setDirty();
    }

    public List<BlockPos> spreadSites() {
        return spreadSites;
    }

    public void addSpreadSite(BlockPos pos) {
        spreadSites.add(pos.immutable());
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("Clock", clock);
        ListTag list = new ListTag();
        for (Record r : hives.values()) {
            CompoundTag t = new CompoundTag();
            t.put("Core", NbtUtils.writeBlockPos(r.core));
            t.putInt("Tier", r.tier);
            t.putBoolean("Discovered", r.discovered);
            t.putBoolean("Sterilized", r.sterilized);
            t.putLong("Growth", r.growth);
            t.putInt("VisitTier", r.visitTier);
            t.putLong("LastSpread", r.lastSpread);
            t.putLong("LastAttack", r.lastAttack);
            ListTag attackers = new ListTag();
            for (UUID id : r.attackers) attackers.add(NbtUtils.createUUID(id));
            t.put("Attackers", attackers);
            ListTag grudge = new ListTag();
            for (Map.Entry<UUID, Integer> e : r.grudge.entrySet()) {
                CompoundTag g = new CompoundTag();
                g.putUUID("Player", e.getKey());
                g.putInt("Grudge", e.getValue());
                grudge.add(g);
            }
            t.put("Grudge", grudge);
            ListTag infra = new ListTag();
            for (Map.Entry<BlockPos, Infrastructure> e : r.infrastructure.entrySet()) {
                CompoundTag it = new CompoundTag();
                it.putLong("Pos", e.getKey().asLong());
                it.putString("Type", e.getValue().type.getSerializedName());
                it.putLong("DownUntil", e.getValue().downUntil);
                infra.add(it);
            }
            t.put("Infrastructure", infra);
            t.putInt("Weavers", r.weavers);
            t.putInt("Foragers", r.foragers);
            t.putInt("CorpseBeetles", r.corpseBeetles);
            t.putInt("Spitters", r.spitters);
            t.putInt("Lurkers", r.lurkers);
            t.putInt("Swarmlings", r.swarmlings);
            t.putInt("Grazers", r.grazers);
            t.putInt("Repletes", r.repletes);
            t.putLong("Brood", r.brood);
            list.add(t);
        }
        tag.put("Hives", list);
        long[] sites = new long[spreadSites.size()];
        for (int i = 0; i < sites.length; i++) sites[i] = spreadSites.get(i).asLong();
        tag.put("SpreadSites", new LongArrayTag(sites));
        return tag;
    }

    private static HiveRegistry load(CompoundTag tag, HolderLookup.Provider registries) {
        HiveRegistry registry = new HiveRegistry();
        registry.clock = tag.getLong("Clock");
        for (Tag entry : tag.getList("Hives", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) entry;
            BlockPos core = NbtUtils.readBlockPos(t, "Core").orElse(null);
            if (core == null) continue;
            Record r = new Record(core, Math.max(1, t.getInt("Tier")));
            r.discovered = t.getBoolean("Discovered");
            r.sterilized = t.getBoolean("Sterilized");
            r.growth = t.getLong("Growth");
            r.visitTier = Math.max(1, t.getInt("VisitTier"));
            r.lastSpread = t.getLong("LastSpread");
            r.lastAttack = t.contains("LastAttack") ? t.getLong("LastAttack") : r.lastAttack;
            for (Tag id : t.getList("Attackers", Tag.TAG_INT_ARRAY)) r.attackers.add(NbtUtils.loadUUID(id));
            for (Tag e : t.getList("Grudge", Tag.TAG_COMPOUND)) {
                CompoundTag g = (CompoundTag) e;
                if (g.hasUUID("Player")) r.grudge.put(g.getUUID("Player"), g.getInt("Grudge"));
            }
            for (Tag e : t.getList("Infrastructure", Tag.TAG_COMPOUND)) {
                CompoundTag it = (CompoundTag) e;
                Infrastructure i = new Infrastructure(InfrastructureType.byName(it.getString("Type")));
                i.downUntil = it.getLong("DownUntil");
                r.infrastructure.put(BlockPos.of(it.getLong("Pos")), i);
            }
            r.weavers = t.contains("Weavers") ? t.getInt("Weavers") : -1;
            r.foragers = t.contains("Foragers") ? t.getInt("Foragers") : -1;
            r.corpseBeetles = t.contains("CorpseBeetles") ? t.getInt("CorpseBeetles") : -1;
            r.spitters = t.contains("Spitters") ? t.getInt("Spitters") : -1;
            r.lurkers = t.contains("Lurkers") ? t.getInt("Lurkers") : -1;
            r.swarmlings = t.contains("Swarmlings") ? t.getInt("Swarmlings") : -1;
            r.grazers = t.contains("Grazers") ? t.getInt("Grazers") : -1;
            r.repletes = t.contains("Repletes") ? t.getInt("Repletes") : -1;
            r.brood = t.getLong("Brood");
            registry.hives.put(r.core, r);
        }
        for (long site : tag.getLongArray("SpreadSites")) registry.spreadSites.add(BlockPos.of(site));
        return registry;
    }
}
