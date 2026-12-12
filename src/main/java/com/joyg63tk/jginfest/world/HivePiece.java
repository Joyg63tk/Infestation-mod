package com.joyg63tk.jginfest.world;

import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.hive.HiveBuilder;
import com.joyg63tk.jginfest.hive.HivePlanNbt;
import com.joyg63tk.jginfest.hive.HiveTiering;
import com.joyg63tk.jginfest.hive.plan.Box;
import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.hive.plan.PlannedRoom;
import com.joyg63tk.jginfest.registry.ModStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.util.RandomSource;

import java.util.Arrays;
import java.util.List;

/**
 * One room or tunnel of a hive during world generation. Rooms come before tunnels in the piece list, so in
 * every chunk the rooms are carved first and the tunnels then cut through their shells.
 * The queen chamber's piece also carries the whole plan, which it hands to the hive core.
 */
public class HivePiece extends StructurePiece {
    private final CompoundTag data;

    private HivePiece(CompoundTag data, Box box) {
        super(ModStructures.HIVE_PIECE.get(), 0, HivePlanNbt.toBoundingBox(box.inflate(HiveBuilder.extraLayers(4))));
        this.data = data;
    }

    public HivePiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(ModStructures.HIVE_PIECE.get(), tag);
        this.data = tag.getCompound("Hive");
    }

    public static HivePiece room(PlannedRoom room, int tier) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Tier", tier);
        tag.put("Room", HivePlanNbt.saveRoom(room));
        return new HivePiece(tag, room.box);
    }

    /** The core room, which also places the hive core and gives it the plan and the parts still to build. */
    public static HivePiece core(HivePlan plan, int tier, List<Integer> pending) {
        HivePiece piece = room(plan.coreRoom(), tier);
        piece.data.put("Plan", HivePlanNbt.savePlan(plan));
        piece.data.putIntArray("Pending", pending.stream().mapToInt(Integer::intValue).toArray());
        return piece;
    }

    public static HivePiece tunnel(com.joyg63tk.jginfest.hive.plan.PlannedTunnel t, PlannedRoom a, PlannedRoom b, int tier) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Tier", tier);
        tag.put("Tunnel", HivePlanNbt.saveTunnel(t));
        tag.put("RoomA", HivePlanNbt.saveRoom(a));
        if (b != null) tag.put("RoomB", HivePlanNbt.saveRoom(b));
        return new HivePiece(tag, t.box);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.put("Hive", data);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        int tier = data.getInt("Tier");
        HiveBuilder builder = new HiveBuilder(level, chunkBox, tier);
        if (data.contains("Room")) {
            PlannedRoom room = HivePlanNbt.loadRoom(data.getCompound("Room"));
            builder.buildRoom(room);
            if (data.contains("Plan")) {
                HivePlan plan = HivePlanNbt.loadPlan(data.getCompound("Plan"));
                int[] core = plan.corePos();
                BlockPos corePos = new BlockPos(core[0], core[1], core[2]);
                if (chunkBox.isInside(corePos) && level.getBlockEntity(corePos) instanceof HiveCoreBlockEntity be) {
                    be.initialize(plan, tier >= 4 && HiveTiering.ascends(corePos) ? 5 : tier, Arrays.stream(data.getIntArray("Pending")).boxed().toList());
                }
            }
        } else if (data.contains("Tunnel")) {
            builder.buildTunnel(HivePlanNbt.loadTunnel(data.getCompound("Tunnel")),
                    HivePlanNbt.loadRoom(data.getCompound("RoomA")),
                    data.contains("RoomB") ? HivePlanNbt.loadRoom(data.getCompound("RoomB")) : null);
        }
    }
}
