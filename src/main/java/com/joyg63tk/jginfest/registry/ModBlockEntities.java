package com.joyg63tk.jginfest.registry;

import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.block.entity.ResinCocoonBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class ModBlockEntities {
    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HiveCoreBlockEntity>> HIVE_CORE =
            ModRegistries.BLOCK_ENTITY_TYPES.register("hive_core",
                    () -> BlockEntityType.Builder.of(HiveCoreBlockEntity::new, ModBlocks.HIVE_CORE.get()).build(null));
    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ResinCocoonBlockEntity>> RESIN_COCOON =
            ModRegistries.BLOCK_ENTITY_TYPES.register("resin_cocoon",
                    () -> BlockEntityType.Builder.of(ResinCocoonBlockEntity::new, ModBlocks.RESIN_COCOON.get()).build(null));

    private ModBlockEntities() {}

    static void init() {}
}
