package com.joyg63tk.jginfest.world;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.entity.HiveDweller;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Spawns wild arthropods around players, so they meet arthropods far from any hive. Two lists from the
 * [wild_spawns] config drive it:
 * <ul>
 *   <li>the day list (passive arthropods and low-danger hostiles), on ground open to the sky while it is day;</li>
 *   <li>the dark list, wherever vanilla would let a monster spawn: the surface at night and caves at any time.</li>
 * </ul>
 * Entries unlock with in-game days and distance from world spawn, like hive tiers, so dangerous kinds show up
 * later and farther out. Each list has its own cap counted around each player.
 * <p>
 * A wild arthropod that spawns inside a loaded hive's territory is claimed by that hive, once, at spawn (see
 * {@link HiveDweller#claimForHive}); otherwise it stays wild for good and never looks for a hive.
 */
@EventBusSubscriber(modid = Infestation.MODID)
public final class WildArthropodSpawner {
    /** How far above and below the player dark spawns look for a spot, so cave spawns land near the player. */
    private static final int DARK_SEARCH_HEIGHT = 32;
    /** Spots tried per attempt before giving up until the next one. */
    private static final int SPOT_TRIES = 6;
    /** How far the members of a group spread from its first member. */
    private static final int GROUP_SPREAD = 4;

    private WildArthropodSpawner() {}

    /** One parsed list entry. */
    record Entry(EntityType<?> type, int weight, int minGroup, int maxGroup, long minDay, int minDistance) {}

    private static final EntryList DAY = new EntryList("dayEntries");
    private static final EntryList DARK = new EntryList("darkEntries");

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!InfestationConfig.WILD_SPAWNS.get() || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;
        int interval = InfestationConfig.WILD_INTERVAL.get();
        if (level.getGameTime() % interval != 0) return;
        if (!InfestationConfig.WILD_DIMENSIONS.get().contains(level.dimension().location().toString())) return;

        List<Entry> day = DAY.get(InfestationConfig.WILD_DAY_ENTRIES.get());
        List<Entry> dark = DARK.get(InfestationConfig.WILD_DARK_ENTRIES.get());
        boolean isDay = level.isDay();
        RandomSource random = level.getRandom();
        for (ServerPlayer player : List.copyOf(level.players())) {
            if (player.isSpectator()) continue;
            if (isDay && !day.isEmpty() && random.nextDouble() < InfestationConfig.WILD_DAY_CHANCE.get()) {
                trySpawn(level, player, day, InfestationConfig.WILD_DAY_CAP.get(), false);
            }
            if (!dark.isEmpty() && random.nextDouble() < InfestationConfig.WILD_DARK_CHANCE.get()) {
                int cap = isDay ? InfestationConfig.WILD_CAVE_CAP.get() : InfestationConfig.WILD_NIGHT_CAP.get();
                trySpawn(level, player, dark, cap, true);
            }
        }
    }

    /** One spawn attempt from a list around a player: picks a spot, an unlocked entry, and spawns its group. */
    private static void trySpawn(ServerLevel level, ServerPlayer player, List<Entry> list, int cap, boolean dark) {
        if (cap <= 0 || nearbyCount(level, player, list) >= cap) return;
        RandomSource random = level.getRandom();
        for (int i = 0; i < SPOT_TRIES; i++) {
            BlockPos spot = pickSpot(level, player, random, dark);
            if (spot == null) continue;
            Entry entry = pick(level, spot, list, random);
            if (entry == null) return; // nothing unlocked here yet
            spawnGroup(level, spot, entry, dark, random);
            return;
        }
    }

    /** Wild arthropods of a list's kinds near the player: hive members still in their hive's count don't count. */
    private static int nearbyCount(ServerLevel level, ServerPlayer player, List<Entry> list) {
        Set<EntityType<?>> types = new HashSet<>();
        for (Entry e : list) types.add(e.type());
        double r = InfestationConfig.WILD_CAP_RADIUS.get();
        return level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(r, r, r),
                m -> types.contains(m.getType()) && isWild(m)).size();
    }

    private static boolean isWild(Mob mob) {
        return !(mob instanceof HiveDweller d) || d.hiveCore() == null || d.isClaimed();
    }

    /** A random spot around the player that suits the list, or null. */
    @Nullable
    private static BlockPos pickSpot(ServerLevel level, ServerPlayer player, RandomSource random, boolean dark) {
        int minDist = InfestationConfig.WILD_MIN_DISTANCE.get();
        int maxDist = Math.max(minDist + 1, InfestationConfig.WILD_MAX_DISTANCE.get());
        double angle = random.nextDouble() * Math.PI * 2;
        double dist = minDist + random.nextDouble() * (maxDist - minDist);
        int x = Mth.floor(player.getX() + Math.cos(angle) * dist);
        int z = Mth.floor(player.getZ() + Math.sin(angle) * dist);
        if (!level.hasChunkAt(new BlockPos(x, 0, z))) return null;
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos pos;
        if (!dark) {
            pos = new BlockPos(x, surface, z);
            if (!level.canSeeSky(pos)) return null;
        } else {
            int py = player.getBlockY();
            int low = Math.max(level.getMinBuildHeight() + 1, py - DARK_SEARCH_HEIGHT);
            int high = Math.min(surface, py + DARK_SEARCH_HEIGHT);
            if (high < low) return null;
            pos = new BlockPos(x, low + random.nextInt(high - low + 1), z);
            pos = floorBelow(level, pos, 8);
            if (pos == null) return null;
        }
        if (tooCloseToPlayer(level, pos, minDist)) return null;
        return pos;
    }

    /** The first air spot standing on ground at or below {@code pos}, looking down at most {@code depth} blocks. */
    @Nullable
    private static BlockPos floorBelow(ServerLevel level, BlockPos pos, int depth) {
        BlockPos.MutableBlockPos p = pos.mutable();
        for (int i = 0; i <= depth && p.getY() > level.getMinBuildHeight(); i++, p.move(0, -1, 0)) {
            if (level.getBlockState(p).isAir() && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) {
                return p.immutable();
            }
        }
        return null;
    }

    private static boolean tooCloseToPlayer(ServerLevel level, BlockPos pos, int minDist) {
        double min = (double) minDist * minDist;
        for (ServerPlayer p : level.players()) {
            if (!p.isSpectator() && p.distanceToSqr(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5) < min) return true;
        }
        return false;
    }

    /** A weighted pick among the entries unlocked at this spot (by days and distance from world spawn), or null. */
    @Nullable
    private static Entry pick(ServerLevel level, BlockPos spot, List<Entry> list, RandomSource random) {
        long days = level.getServer().overworld().getDayTime() / 24000L;
        BlockPos spawn = level.getSharedSpawnPos();
        double fromSpawn = Math.hypot(spot.getX() - spawn.getX(), spot.getZ() - spawn.getZ());
        boolean peaceful = level.getDifficulty() == Difficulty.PEACEFUL;
        List<Entry> open = new ArrayList<>();
        int total = 0;
        for (Entry e : list) {
            if (e.minDay() > days || e.minDistance() > fromSpawn) continue;
            if (peaceful && e.type().getCategory() == MobCategory.MONSTER) continue;
            open.add(e);
            total += e.weight();
        }
        if (total <= 0) return null;
        int roll = random.nextInt(total);
        for (Entry e : open) {
            roll -= e.weight();
            if (roll < 0) return e;
        }
        return null;
    }

    /** Spawns a group of the entry's kind around {@code spot}. A hive whose territory holds the spot claims them all. */
    private static void spawnGroup(ServerLevel level, BlockPos spot, Entry entry, boolean dark, RandomSource random) {
        int size = entry.minGroup() + (entry.maxGroup() > entry.minGroup() ? random.nextInt(entry.maxGroup() - entry.minGroup() + 1) : 0);
        HiveCoreBlockEntity claimer = InfestationConfig.WILD_CLAIM.get()
                ? HiveCoreBlockEntity.territoryAt(level, spot, InfestationConfig.WILD_CLAIM_MARGIN.get()) : null;
        for (int i = 0; i < size; i++) {
            BlockPos pos = i == 0 ? spot : groupSpot(level, spot, random);
            if (pos == null || !spotOk(level, pos, entry.type(), dark)) continue;
            Entity entity = entry.type().create(level);
            if (!(entity instanceof Mob mob)) {
                if (entity != null) entity.discard();
                return;
            }
            mob.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360f, 0f);
            if (!mob.checkSpawnObstruction(level)) {
                mob.discard();
                continue;
            }
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.NATURAL, null);
            if (claimer != null && mob instanceof HiveDweller dweller) dweller.claimForHive(claimer.getBlockPos());
            level.addFreshEntityWithPassengers(mob);
        }
    }

    @Nullable
    private static BlockPos groupSpot(ServerLevel level, BlockPos spot, RandomSource random) {
        BlockPos p = spot.offset(random.nextInt(GROUP_SPREAD * 2 + 1) - GROUP_SPREAD, 2, random.nextInt(GROUP_SPREAD * 2 + 1) - GROUP_SPREAD);
        return floorBelow(level, p, 4);
    }

    /** Ground the kind fits on, with no fluid, and dark enough for a monster when it is a dark spawn. */
    private static boolean spotOk(ServerLevel level, BlockPos pos, EntityType<?> type, boolean dark) {
        if (!SpawnPlacementTypes.ON_GROUND.isSpawnPositionOk(level, pos, type)) return false;
        if (!level.noCollision(type.getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5))) return false;
        if (dark) return Monster.isDarkEnoughToSpawn(level, pos, level.getRandom());
        return level.canSeeSky(pos);
    }

    /** A config list, parsed again only when the config value changes. */
    private static final class EntryList {
        private final String name;
        @Nullable
        private List<? extends String> source;
        private List<Entry> parsed = List.of();

        EntryList(String name) {
            this.name = name;
        }

        synchronized List<Entry> get(List<? extends String> raw) {
            if (raw != source) {
                source = raw;
                parsed = parse(name, raw);
            }
            return parsed;
        }
    }

    static List<Entry> parse(String listName, List<? extends String> raw) {
        List<Entry> out = new ArrayList<>();
        for (String line : raw) {
            String[] parts = line.trim().split("\\s*,\\s*");
            if (parts.length == 0 || parts[0].isEmpty()) continue;
            ResourceLocation id = ResourceLocation.tryParse(parts[0]);
            EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
            if (type == null) {
                Infestation.LOGGER.warn("[wild_spawns] {}: unknown entity '{}', skipped", listName, parts[0]);
                continue;
            }
            try {
                int weight = parts.length > 1 ? Integer.parseInt(parts[1]) : 1;
                int min = parts.length > 2 ? Integer.parseInt(parts[2]) : 1;
                int max = parts.length > 3 ? Integer.parseInt(parts[3]) : min;
                long minDay = parts.length > 4 ? Long.parseLong(parts[4]) : 0;
                int minDistance = parts.length > 5 ? Integer.parseInt(parts[5]) : 0;
                if (weight <= 0) continue;
                min = Math.max(1, min);
                out.add(new Entry(type, weight, min, Math.max(min, max), Math.max(0, minDay), Math.max(0, minDistance)));
            } catch (NumberFormatException e) {
                Infestation.LOGGER.warn("[wild_spawns] {}: bad entry '{}', skipped", listName, line);
            }
        }
        return List.copyOf(out);
    }
}
