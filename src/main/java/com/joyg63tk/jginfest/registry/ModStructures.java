package com.joyg63tk.jginfest.registry;

import com.joyg63tk.jginfest.world.HivePiece;
import com.joyg63tk.jginfest.world.HiveStructure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class ModStructures {
    public static final DeferredHolder<StructureType<?>, StructureType<HiveStructure>> HIVE =
            ModRegistries.STRUCTURE_TYPES.register("hive", () -> () -> HiveStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> HIVE_PIECE =
            ModRegistries.STRUCTURE_PIECES.register("hive_piece", () -> (StructurePieceType) HivePiece::new);

    private ModStructures() {}

    static void init() {}
}
