package com.joyg63tk.jginfest.world;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.hive.HiveTiering;
import com.joyg63tk.jginfest.hive.plan.Box;
import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.hive.plan.HivePlanner;
import com.joyg63tk.jginfest.hive.plan.PlannedRoom;
import com.joyg63tk.jginfest.hive.plan.PlannedTunnel;
import com.joyg63tk.jginfest.hive.plan.PlannerSettings;
import com.joyg63tk.jginfest.registry.ModStructures;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The hive structure. It plans the whole tier 4 hive with the custom planner, then generates the rooms and
 * tunnels of its starting tier. Vanilla only generates a structure's pieces within 8 chunks of its start
 * chunk, so parts further out (large size multipliers) are handed to the hive core, which builds them once
 * their chunks are loaded.
 */
public class HiveStructure extends Structure {
    public static final MapCodec<HiveStructure> CODEC = simpleCodec(HiveStructure::new);
    /** Parts must fit within this many chunks of the start chunk to be generated as pieces. */
    private static final int PIECE_CHUNK_REACH = 7;

    public HiveStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    public StructureType<?> type() {
        return ModStructures.HIVE.get();
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        ChunkPos chunk = context.chunkPos();
        int x = chunk.getMiddleBlockX(), z = chunk.getMiddleBlockZ();
        int tier = HiveTiering.rollTier(context.random(), x, z);
        if (tier <= 0) return Optional.empty();

        ChunkGenerator generator = context.chunkGenerator();
        LevelHeightAccessor heights = context.heightAccessor();
        RandomState randomState = context.randomState();
        int ground = generator.getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, randomState);
        int surface = generator.getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, randomState);
        if (surface > ground + 1) return Optional.empty(); // under water
        int minY = heights.getMinBuildHeight() + 8;
        int floorY = ground - 50 - context.random().nextInt(10);
        if (floorY < minY + 4) return Optional.empty();
        long seed = context.random().nextLong();

        return Optional.of(new GenerationStub(new BlockPos(x, floorY, z), builder -> {
            PlannerSettings settings = settings(minY,
                    (sx, sz) -> generator.getFirstOccupiedHeight(sx, sz, Heightmap.Types.OCEAN_FLOOR_WG, heights, randomState),
                    (sx, sz) -> generator.getFirstOccupiedHeight(sx, sz, Heightmap.Types.WORLD_SURFACE_WG, heights, randomState));
            HivePlan plan = HivePlanner.plan(settings, seed, x, floorY, z);
            addPieces(builder, plan, tier, chunk);
        }));
    }

    /** Planner settings from the config. Used by world generation and the /jginfest command. */
    public static PlannerSettings settings(int minY, PlannerSettings.HeightSampler ground, PlannerSettings.HeightSampler water) {
        PlannerSettings d = PlannerSettings.defaults(1.0, minY, ground);
        return new PlannerSettings(InfestationConfig.SIZE_MULTIPLIER.get(),
                InfestationConfig.perTier(InfestationConfig.ROOM_COUNT_MIN, d.roomMin()),
                InfestationConfig.perTier(InfestationConfig.ROOM_COUNT_MAX, d.roomMax()),
                InfestationConfig.perTier(InfestationConfig.REACH, d.reach()),
                d.entrances(), d.minCover(), minY, ground, water);
    }

    private static void addPieces(StructurePiecesBuilder builder, HivePlan plan, int tier, ChunkPos start) {
        List<Integer> pending = new ArrayList<>();
        boolean[] roomInReach = new boolean[plan.rooms.size()];
        for (PlannedRoom room : plan.rooms) {
            if (room.tier > tier) continue;
            roomInReach[room.id] = inReach(room.box, start);
            if (!roomInReach[room.id]) pending.add(room.id);
        }
        List<PlannedTunnel> tunnels = new ArrayList<>();
        for (PlannedTunnel t : plan.tunnels) {
            if (t.tier > tier) continue;
            boolean ok = inReach(t.box, start) && roomInReach[t.roomA] && (t.roomB < 0 || roomInReach[t.roomB]);
            if (ok) tunnels.add(t);
            else pending.add(-(t.id + 1));
        }
        builder.addPiece(HivePiece.queen(plan, tier, pending));
        for (PlannedRoom room : plan.rooms) {
            if (room.id != 0 && room.tier <= tier && roomInReach[room.id]) builder.addPiece(HivePiece.room(room, tier));
        }
        for (PlannedTunnel t : tunnels) {
            builder.addPiece(HivePiece.tunnel(t, plan.rooms.get(t.roomA), t.roomB >= 0 ? plan.rooms.get(t.roomB) : null, tier));
        }
    }

    private static boolean inReach(Box box, ChunkPos start) {
        return (box.minX() >> 4) >= start.x - PIECE_CHUNK_REACH && (box.maxX() >> 4) <= start.x + PIECE_CHUNK_REACH
                && (box.minZ() >> 4) >= start.z - PIECE_CHUNK_REACH && (box.maxZ() >> 4) <= start.z + PIECE_CHUNK_REACH;
    }
}
