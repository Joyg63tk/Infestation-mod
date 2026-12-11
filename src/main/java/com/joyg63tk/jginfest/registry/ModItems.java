package com.joyg63tk.jginfest.registry;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.registries.DeferredItem;

public final class ModItems {
    /** Rare drop from arthropods. Used on a hive door, it opens every door block connected to it. */
    public static final DeferredItem<Item> PHEROMONE_GLAND = ModRegistries.ITEMS.registerSimpleItem("pheromone_gland",
            new Item.Properties().rarity(Rarity.RARE));

    /**
     * Dropped by brood sacks in the queen chamber. Will be incubated into the worker arthropod the player
     * chooses, to move or grow their livestock (incubation arrives with the worker mobs).
     */
    public static final DeferredItem<Item> WORKER_PUPA = ModRegistries.ITEMS.registerSimpleItem("worker_pupa",
            new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));

    private ModItems() {}

    static void init() {}
}
