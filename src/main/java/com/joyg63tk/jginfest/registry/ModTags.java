package com.joyg63tk.jginfest.registry;

import com.joyg63tk.jginfest.Infestation;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;

public final class ModTags {
    /** Mobs that belong to hives: they pass through closed hive doors. */
    public static final TagKey<EntityType<?>> HIVE_MEMBERS = TagKey.create(Registries.ENTITY_TYPE, Infestation.id("hive_members"));
    /** Blocks a hive is built from. Breaking one inside a hive counts as attacking it. */
    public static final TagKey<Block> HIVE_BLOCKS = TagKey.create(Registries.BLOCK, Infestation.id("hive_blocks"));

    /** Blocks hive mobs never break when breaking into a player base: natural terrain by default. Vehicle blocks ignore it. */
    public static final TagKey<Block> BREACH_IMMUNE = TagKey.create(Registries.BLOCK, Infestation.id("breach_immune"));
    /**
     * Vehicle blocks hive mobs go for first when they attack a vehicle, such as propellers, engines, balloons, wheels and
     * tracks. Empty by default: modpacks fill it for the vehicle mods they use.
     */
    public static final TagKey<Block> PRIORITY_HULL_TARGETS = TagKey.create(Registries.BLOCK, Infestation.id("priority_hull_targets"));

    /** Blocks acid doesn't eat into, such as glass and fired clay. Hive mobs' bites and rams still break them. */
    public static final TagKey<Block> ACID_RESISTANT = TagKey.create(Registries.BLOCK, Infestation.id("acid_resistant"));

    private ModTags() {}
}
