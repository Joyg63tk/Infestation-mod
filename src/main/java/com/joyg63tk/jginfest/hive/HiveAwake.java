package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Picks which loaded hives do live work (building, repair, doors, later their mobs). At most
 * maxAwakeHives are awake, except that a hive with a player inside is always awake. After those come hives
 * attacked in the last minute, then the hives nearest a player.
 */
public final class HiveAwake {
    /** How long an attacked hive keeps priority, in game ticks. */
    private static final long ATTACK_PRIORITY_TICKS = 1200;
    private static final Map<ResourceKey<Level>, Set<BlockPos>> AWAKE = new ConcurrentHashMap<>();

    private HiveAwake() {}

    public static boolean isAwake(ServerLevel level, BlockPos core) {
        Set<BlockPos> awake = AWAKE.get(level.dimension());
        // Before the first update every hive counts as awake, so nothing stalls on a fresh load.
        return awake == null || awake.contains(core);
    }

    public static void update(ServerLevel level) {
        List<HiveCoreBlockEntity> cores = HiveCoreBlockEntity.loadedCores(level);
        Set<BlockPos> awake = new HashSet<>();
        if (cores.isEmpty()) {
            AWAKE.put(level.dimension(), awake);
            return;
        }
        List<ServerPlayer> players = level.players();
        HiveRegistry registry = HiveRegistry.get(level);
        long now = level.getGameTime();
        List<Ranked> ranked = new ArrayList<>();
        for (HiveCoreBlockEntity core : cores) {
            BlockPos pos = core.getBlockPos();
            double nearest = Double.MAX_VALUE;
            boolean inside = false;
            for (ServerPlayer player : players) {
                if (player.isSpectator()) continue;
                double d = player.blockPosition().distSqr(pos);
                nearest = Math.min(nearest, d);
                if (!inside && d < 200 * 200 && core.contains(player.blockPosition())) inside = true;
            }
            if (inside) {
                awake.add(pos);
                continue;
            }
            HiveRegistry.Record record = registry.find(pos);
            boolean attacked = record != null && now - record.lastAttack < ATTACK_PRIORITY_TICKS;
            ranked.add(new Ranked(pos, attacked, nearest));
        }
        ranked.sort(Comparator.comparing((Ranked r) -> !r.attacked).thenComparingDouble(r -> r.distance));
        int cap = InfestationConfig.MAX_AWAKE_HIVES.get();
        for (Ranked r : ranked) {
            if (awake.size() >= cap) break;
            awake.add(r.pos);
        }
        AWAKE.put(level.dimension(), awake);
    }

    public static int awakeCount(ServerLevel level) {
        Set<BlockPos> awake = AWAKE.get(level.dimension());
        return awake == null ? 0 : awake.size();
    }

    private record Ranked(BlockPos pos, boolean attacked, double distance) {}
}
