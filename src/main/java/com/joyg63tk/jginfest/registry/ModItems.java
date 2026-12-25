package com.joyg63tk.jginfest.registry;

import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.HoneyBottleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredItem;

public final class ModItems {
    /** Rare drop from arthropods. Used on a hive door, it opens every door block connected to it. */
    public static final DeferredItem<Item> PHEROMONE_GLAND = ModRegistries.ITEMS.registerSimpleItem("pheromone_gland",
            new Item.Properties().rarity(Rarity.RARE));

    /**
     * Dropped by brood sacks in the queen chamber. Used on a passive arthropod (Weaver, Forager, Grazer, Replete) it
     * becomes an egg next to it that hatches into that kind: the only way players grow their livestock.
     */
    public static final DeferredItem<Item> WORKER_PUPA = ModRegistries.ITEMS.registerSimpleItem("worker_pupa",
            new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));

    /**
     * Dropped by the hive queen. Its powers (calming arthropods while carried, or a one-hour truce when
     * consumed) are not in yet.
     */
    public static final DeferredItem<Item> ROYAL_PHEROMONE_GLAND = ModRegistries.ITEMS.registerSimpleItem("royal_pheromone_gland",
            new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant());

    public static final DeferredItem<DeferredSpawnEggItem> HIVE_QUEEN_SPAWN_EGG = ModRegistries.ITEMS.register("hive_queen_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.HIVE_QUEEN, 0x5A1F66, 0x9AD42C, new Item.Properties()));

    public static final DeferredItem<DeferredSpawnEggItem> WEAVER_SPAWN_EGG = ModRegistries.ITEMS.register("weaver_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.WEAVER, 0xE2D4BA, 0x76287E, new Item.Properties()));

    public static final DeferredItem<DeferredSpawnEggItem> FORAGER_SPAWN_EGG = ModRegistries.ITEMS.register("forager_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.FORAGER, 0x8A4628, 0x4E8428, new Item.Properties()));

    public static final DeferredItem<DeferredSpawnEggItem> CORPSE_BEETLE_SPAWN_EGG = ModRegistries.ITEMS.register("corpse_beetle_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.CORPSE_BEETLE, 0x6A2470, 0xE2C8A0, new Item.Properties()));

    public static final DeferredItem<DeferredSpawnEggItem> GRAZER_SPAWN_EGG = ModRegistries.ITEMS.register("grazer_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.GRAZER, 0x7C9A3C, 0xFFC85A, new Item.Properties()));

    public static final DeferredItem<DeferredSpawnEggItem> REPLETE_SPAWN_EGG = ModRegistries.ITEMS.register("replete_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.REPLETE, 0xD08490, 0x5A1F66, new Item.Properties()));

    public static final DeferredItem<DeferredSpawnEggItem> SPITTER_SPAWN_EGG = ModRegistries.ITEMS.register("spitter_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.SPITTER, 0x76287E, 0xA6E22E, new Item.Properties()));

    public static final DeferredItem<DeferredSpawnEggItem> LURKER_SPAWN_EGG = ModRegistries.ITEMS.register("lurker_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.LURKER, 0x4A1A54, 0xD6A0C4, new Item.Properties()));

    public static final DeferredItem<DeferredSpawnEggItem> SWARMLING_SPAWN_EGG = ModRegistries.ITEMS.register("swarmling_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.SWARMLING, 0x8C3A96, 0x9CD640, new Item.Properties()));

    public static final DeferredItem<DeferredSpawnEggItem> GALE_DARTER_SPAWN_EGG = ModRegistries.ITEMS.register("gale_darter_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.GALE_DARTER, 0x1F7F72, 0xE09A34, new Item.Properties()));
    public static final DeferredItem<DeferredSpawnEggItem> THORNREAPER_SPAWN_EGG = ModRegistries.ITEMS.register("thornreaper_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.THORNREAPER, 0x56892C, 0x6E5032, new Item.Properties()));

    /** Dropped by Spitters: the gland that brews their acid. A crafting ingredient for later. */
    public static final DeferredItem<Item> ACID_GLAND = ModRegistries.ITEMS.registerSimpleItem("acid_gland",
            new Item.Properties());

    /**
     * Honeydew bottled from a Grazer. Drunk like honey (it also cures poison), a little more filling; crafts into
     * sugar.
     */
    public static final DeferredItem<Item> HONEYDEW_BOTTLE = ModRegistries.ITEMS.register("honeydew_bottle",
            () -> new HoneyBottleItem(new Item.Properties()
                    .craftRemainder(Items.GLASS_BOTTLE)
                    .food(new FoodProperties.Builder().nutrition(7).saturationModifier(0.2f).build())
                    .stacksTo(16)));

    private ModItems() {}

    static void init() {}
}
