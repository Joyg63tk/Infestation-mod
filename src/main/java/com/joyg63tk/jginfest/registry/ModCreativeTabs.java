package com.joyg63tk.jginfest.registry;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class ModCreativeTabs {
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN =
            ModRegistries.CREATIVE_MODE_TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.jginfest"))
                    .icon(() -> new ItemStack(ModBlocks.HIVE_CORE.get()))
                    .displayItems((params, output) -> {
                        output.accept(ModBlocks.HIVE_RESIN.get());
                        output.accept(ModBlocks.HARDENED_RESIN.get());
                        output.accept(ModBlocks.CHITIN_PLATING.get());
                        output.accept(ModBlocks.HIVE_DOOR.get());
                        output.accept(ModBlocks.LUMEN_POD.get());
                        output.accept(ModItems.PHEROMONE_GLAND.get());
                        output.accept(ModBlocks.HIVE_EGG.get());
                        output.accept(ModBlocks.RESIN_COCOON.get());
                        output.accept(ModBlocks.BROOD_SACK.get());
                        output.accept(ModItems.WORKER_PUPA.get());
                        output.accept(ModBlocks.HIVE_CORE.get());
                        output.accept(ModBlocks.CORE_CARAPACE.get());
                        output.accept(ModItems.ROYAL_PHEROMONE_GLAND.get());
                        output.accept(ModItems.HIVE_QUEEN_SPAWN_EGG.get());
                        output.accept(ModItems.WEAVER_SPAWN_EGG.get());
                        output.accept(ModItems.FORAGER_SPAWN_EGG.get());
                        output.accept(ModItems.CORPSE_BEETLE_SPAWN_EGG.get());
                        output.accept(ModItems.SPITTER_SPAWN_EGG.get());
                        output.accept(ModItems.LURKER_SPAWN_EGG.get());
                        output.accept(ModItems.SWARMLING_SPAWN_EGG.get());
                        output.accept(ModItems.THORNREAPER_SPAWN_EGG.get());
                        output.accept(ModItems.GALE_DARTER_SPAWN_EGG.get());
                        output.accept(ModItems.GRAZER_SPAWN_EGG.get());
                        output.accept(ModItems.REPLETE_SPAWN_EGG.get());
                        output.accept(ModItems.HONEYDEW_BOTTLE.get());
                        output.accept(ModItems.ACID_GLAND.get());
                    })
                    .build());

    private ModCreativeTabs() {}

    static void init() {}
}
