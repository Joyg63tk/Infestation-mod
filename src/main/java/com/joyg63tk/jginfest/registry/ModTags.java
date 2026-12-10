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

    private ModTags() {}
}
