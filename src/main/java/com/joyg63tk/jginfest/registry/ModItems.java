package com.joyg63tk.jginfest.registry;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.registries.DeferredItem;

public final class ModItems {
    /** Rare drop from arthropods. Used on a hive door, it opens every door block connected to it. */
    public static final DeferredItem<Item> PHEROMONE_GLAND = ModRegistries.ITEMS.registerSimpleItem("pheromone_gland",
            new Item.Properties().rarity(Rarity.RARE));

    private ModItems() {}

    static void init() {}
}
