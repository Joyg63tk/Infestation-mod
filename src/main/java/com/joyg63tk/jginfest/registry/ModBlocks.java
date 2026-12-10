package com.joyg63tk.jginfest.registry;

import com.joyg63tk.jginfest.block.HiveCoreBlock;
import com.joyg63tk.jginfest.block.GlowcapBlock;
import com.joyg63tk.jginfest.block.HiveEggBlock;
import com.joyg63tk.jginfest.block.ResinCocoonBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.List;

/** Hive building blocks. None of them let vanilla mobs spawn on them: the hive is arthropod ground. */
public final class ModBlocks {
    /** Territory ground. Covers hive floors and spreads around entrances. */
    public static final DeferredBlock<Block> HIVE_RESIN = ModRegistries.BLOCKS.register("hive_resin",
            () -> new Block(hive(MapColor.TERRACOTTA_BROWN).strength(1.0f, 3.0f).sound(SoundType.MUD)));
    /** Room and tunnel walls. */
    public static final DeferredBlock<Block> HARDENED_RESIN = ModRegistries.BLOCKS.register("hardened_resin",
            () -> new Block(hive(MapColor.COLOR_BROWN).strength(2.5f, 6.0f).sound(SoundType.MUD_BRICKS)
                    .requiresCorrectToolForDrops()));
    /** Outer wall layer of tier 3 and 4 hives. */
    public static final DeferredBlock<Block> CHITIN_PLATING = ModRegistries.BLOCKS.register("chitin_plating",
            () -> new Block(hive(MapColor.COLOR_BLACK).strength(5.0f, 12.0f).sound(SoundType.BONE_BLOCK)
                    .requiresCorrectToolForDrops()));
    /** Bioluminescent pod set into ceilings and walls. */
    public static final DeferredBlock<Block> LUMEN_POD = ModRegistries.BLOCKS.register("lumen_pod",
            () -> new Block(hive(MapColor.COLOR_CYAN).strength(0.6f).sound(SoundType.SHROOMLIGHT)
                    .lightLevel(state -> 13)));
    /** Blue bioluminescent mushroom that grows on hive floors, walls and ceilings: the hive's light source. */
    public static final DeferredBlock<GlowcapBlock> GLOWCAP = ModRegistries.BLOCKS.register("glowcap",
            () -> new GlowcapBlock(hive(MapColor.COLOR_LIGHT_BLUE).instabreak().noCollission().sound(SoundType.FUNGUS)
                    .lightLevel(state -> 13).noOcclusion().pushReaction(PushReaction.DESTROY)));
    public static final DeferredBlock<HiveEggBlock> HIVE_EGG = ModRegistries.BLOCKS.register("hive_egg",
            () -> new HiveEggBlock(hive(MapColor.COLOR_LIGHT_GREEN).strength(0.3f).sound(SoundType.FROGSPAWN)
                    .lightLevel(state -> 4).noOcclusion().pushReaction(PushReaction.DESTROY)));
    /** Silk container. Breaking it spills everything inside. */
    public static final DeferredBlock<ResinCocoonBlock> RESIN_COCOON = ModRegistries.BLOCKS.register("resin_cocoon",
            () -> new ResinCocoonBlock(hive(MapColor.WOOL).strength(0.8f).sound(SoundType.WOOL).noOcclusion()
                    .pushReaction(PushReaction.DESTROY)));
    /** The heart of a hive, in the queen chamber. Holds the hive's plan and tier. */
    public static final DeferredBlock<HiveCoreBlock> HIVE_CORE = ModRegistries.BLOCKS.register("hive_core",
            () -> new HiveCoreBlock(hive(MapColor.COLOR_ORANGE).strength(30.0f, 1200.0f).sound(SoundType.BONE_BLOCK)
                    .lightLevel(state -> 9).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK)));

    /** Shell around the hive core, as hard as obsidian, so the queen cannot be rushed. */
    public static final DeferredBlock<Block> CORE_CARAPACE = ModRegistries.BLOCKS.register("core_carapace",
            () -> new Block(hive(MapColor.COLOR_PURPLE).strength(50.0f, 1200.0f).sound(SoundType.BONE_BLOCK)
                    .requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK)));

    static {
        for (DeferredBlock<? extends Block> block : List.of(HIVE_RESIN, HARDENED_RESIN, CHITIN_PLATING, LUMEN_POD, GLOWCAP,
                HIVE_EGG, RESIN_COCOON, HIVE_CORE, CORE_CARAPACE)) {
            ModRegistries.ITEMS.registerSimpleBlockItem(block);
        }
    }

    private static BlockBehaviour.Properties hive(MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).isValidSpawn((state, level, pos, type) -> false);
    }

    private ModBlocks() {}

    static void init() {}
}
