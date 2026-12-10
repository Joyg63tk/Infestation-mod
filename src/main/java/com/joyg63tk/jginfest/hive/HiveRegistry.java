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

        Record(BlockPos core, int tier) {
            this.core = core.immutable();
            this.tier = tier;
            this.visitTier = tier;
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
            t.putLong("Growth", r.growth);
            t.putInt("VisitTier", r.visitTier);
            t.putLong("LastSpread", r.lastSpread);
            t.putLong("LastAttack", r.lastAttack);
            ListTag attackers = new ListTag();
            for (UUID id : r.attackers) attackers.add(NbtUtils.createUUID(id));
            t.put("Attackers", attackers);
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
            r.growth = t.getLong("Growth");
            r.visitTier = Math.max(1, t.getInt("VisitTier"));
            r.lastSpread = t.getLong("LastSpread");
            r.lastAttack = t.contains("LastAttack") ? t.getLong("LastAttack") : r.lastAttack;
            for (Tag id : t.getList("Attackers", Tag.TAG_INT_ARRAY)) r.attackers.add(NbtUtils.loadUUID(id));
            registry.hives.put(r.core, r);
        }
        for (long site : tag.getLongArray("SpreadSites")) registry.spreadSites.add(BlockPos.of(site));
        return registry;
    }
}
