package com.joyg63tk.jginfest.registry;

import com.joyg63tk.jginfest.block.BroodSackBlock;
import com.joyg63tk.jginfest.block.HiveCoreBlock;
import com.joyg63tk.jginfest.block.HiveDoorBlock;
import com.joyg63tk.jginfest.block.HiveEggBlock;
import com.joyg63tk.jginfest.block.HiveWallBlock;
import com.joyg63tk.jginfest.block.InfrastructureHeartBlock;
import com.joyg63tk.jginfest.block.PupaEggBlock;
import com.joyg63tk.jginfest.block.ResinCocoonBlock;
import com.joyg63tk.jginfest.block.TrapWebBlock;
import com.joyg63tk.jginfest.block.LurkerBurrowBlock;
import com.joyg63tk.jginfest.block.ThornreaperBurrowBlock;
import com.joyg63tk.jginfest.block.WebTrapBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.List;

/** Hive building blocks. None of them let vanilla mobs spawn on them: the hive is arthropod ground. */
public final class ModBlocks {
    /**
     * Hardness of hive walls and doors. With the iron pickaxe they need (speed 6), a block takes
     * 30 * hardness / 6 = 100 ticks, five seconds, to break.
     */
    public static final float WALL_HARDNESS = 20.0f;

    /** Territory ground. Covers hive floors and spreads around entrances. */
    public static final DeferredBlock<Block> HIVE_RESIN = ModRegistries.BLOCKS.register("hive_resin",
            () -> new Block(hive(MapColor.TERRACOTTA_BROWN).strength(1.0f, 3.0f).sound(SoundType.MUD)));
    /** Room and tunnel walls. */
    public static final DeferredBlock<HiveWallBlock> HARDENED_RESIN = ModRegistries.BLOCKS.register("hardened_resin",
            () -> new HiveWallBlock(hive(MapColor.COLOR_BROWN).strength(WALL_HARDNESS, 600.0f).sound(SoundType.MUD_BRICKS)
                    .requiresCorrectToolForDrops()));
    /** Outer wall layer of tier 3 and 4 hives. */
    public static final DeferredBlock<HiveWallBlock> CHITIN_PLATING = ModRegistries.BLOCKS.register("chitin_plating",
            () -> new HiveWallBlock(hive(MapColor.COLOR_BLACK).strength(WALL_HARDNESS, 600.0f).sound(SoundType.BONE_BLOCK)
                    .requiresCorrectToolForDrops()));
    /** Bioluminescent pod set into ceilings and walls. */
    public static final DeferredBlock<Block> LUMEN_POD = ModRegistries.BLOCKS.register("lumen_pod",
            () -> new Block(hive(MapColor.COLOR_CYAN).strength(0.6f).sound(SoundType.SHROOMLIGHT)
                    .lightLevel(state -> 13)));
    /** Hive door: looks like hardened resin when closed, invisible and passable when open. */
    public static final DeferredBlock<HiveDoorBlock> HIVE_DOOR = ModRegistries.BLOCKS.register("hive_door",
            () -> new HiveDoorBlock(hive(MapColor.COLOR_BROWN).strength(WALL_HARDNESS, 600.0f).sound(SoundType.MUD_BRICKS)
                    .requiresCorrectToolForDrops().isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> !s.getValue(HiveDoorBlock.OPEN)).pushReaction(PushReaction.BLOCK)));
    public static final DeferredBlock<HiveEggBlock> HIVE_EGG = ModRegistries.BLOCKS.register("hive_egg",
            () -> new HiveEggBlock(hive(MapColor.COLOR_LIGHT_GREEN).strength(0.3f).sound(SoundType.FROGSPAWN)
                    .lightLevel(state -> 4).noOcclusion().pushReaction(PushReaction.DESTROY)));
    /** Egg laid from a Worker Pupa next to a passive arthropod; hatches into that kind. No item. */
    public static final DeferredBlock<PupaEggBlock> PUPA_EGG = ModRegistries.BLOCKS.register("pupa_egg",
            () -> new PupaEggBlock(hive(MapColor.COLOR_LIGHT_GREEN).strength(0.3f).sound(SoundType.FROGSPAWN)
                    .lightLevel(state -> 4).noOcclusion().pushReaction(PushReaction.DESTROY)));
    /** Silk container. Breaking it spills everything inside. */
    public static final DeferredBlock<ResinCocoonBlock> RESIN_COCOON = ModRegistries.BLOCKS.register("resin_cocoon",
            () -> new ResinCocoonBlock(hive(MapColor.WOOL).strength(0.8f).sound(SoundType.WOOL).noOcclusion()
                    .pushReaction(PushReaction.DESTROY)));
    /** Brood sack around the queen: breaking it drops Worker Pupae. */
    public static final DeferredBlock<BroodSackBlock> BROOD_SACK = ModRegistries.BLOCKS.register("brood_sack",
            () -> new BroodSackBlock(hive(MapColor.COLOR_PINK).strength(0.5f).sound(SoundType.FROGSPAWN)
                    .lightLevel(state -> 3).noOcclusion().pushReaction(PushReaction.DESTROY)));
    /** The heart of a hive, in the core chamber. Holds the hive's plan and tier. */
    public static final DeferredBlock<HiveCoreBlock> HIVE_CORE = ModRegistries.BLOCKS.register("hive_core",
            () -> new HiveCoreBlock(hive(MapColor.COLOR_ORANGE).strength(30.0f, 1200.0f).sound(SoundType.BONE_BLOCK)
                    .lightLevel(state -> 9).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK)));

    /** Shell around the hive core, as hard as obsidian, so the queen cannot be rushed. */
    public static final DeferredBlock<Block> CORE_CARAPACE = ModRegistries.BLOCKS.register("core_carapace",
            () -> new Block(hive(MapColor.COLOR_PURPLE).strength(50.0f, 1200.0f).sound(SoundType.BONE_BLOCK)
                    .requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK)));

    /** Heart of a hive structure (spire, gardens and more). Breaking it takes the structure down. No item. */
    public static final DeferredBlock<InfrastructureHeartBlock> INFRASTRUCTURE_HEART = ModRegistries.BLOCKS.register("infrastructure_heart",
            () -> new InfrastructureHeartBlock(hive(MapColor.COLOR_MAGENTA).strength(WALL_HARDNESS, 600.0f).sound(SoundType.SLIME_BLOCK)
                    .lightLevel(state -> 7).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK)));

    /** Silk mat left where a Spitter's web shot lands; springs on players. Vanishes on its own. No item. */
    public static final DeferredBlock<WebTrapBlock> WEB_TRAP = ModRegistries.BLOCKS.register("web_trap",
            () -> new WebTrapBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOL).strength(0.2f).sound(SoundType.WOOL)
                    .noCollission().noOcclusion().noLootTable().pushReaction(PushReaction.DESTROY)
                    .isValidSpawn((state, level, pos, type) -> false)));
    /**
     * A Lurker's burrow: a flat trapdoor on a wall face, faint while it hides inside, a black hole once it is out.
     * Hitting or breaking it brings the Lurker out. No item, no drops.
     */
    public static final DeferredBlock<LurkerBurrowBlock> LURKER_BURROW = ModRegistries.BLOCKS.register("lurker_burrow",
            () -> new LurkerBurrowBlock(BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(0.8f).sound(SoundType.WOOL)
                    .noCollission().noOcclusion().noLootTable().pushReaction(PushReaction.DESTROY)
                    .isValidSpawn((state, level, pos, type) -> false)));
    /**
     * The centre block of a Thornreaper's burrow. Breaking it while the boss is buried pulls it out dazed. No item,
     * no drops.
     */
    public static final DeferredBlock<ThornreaperBurrowBlock> THORNREAPER_BURROW = ModRegistries.BLOCKS.register("thornreaper_burrow",
            () -> new ThornreaperBurrowBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DIRT).strength(1.5f).sound(SoundType.ROOTED_DIRT)
                    .noLootTable().pushReaction(PushReaction.BLOCK).isValidSpawn((state, level, pos, type) -> false)));
    /** Cobweb from a sprung web trap: holds like a cobweb, vanishes on its own. No item, no drops. */
    public static final DeferredBlock<TrapWebBlock> TRAP_WEB = ModRegistries.BLOCKS.register("trap_web",
            () -> new TrapWebBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOL).sound(SoundType.COBWEB).forceSolidOn()
                    .noCollission().strength(1.0f).noLootTable().pushReaction(PushReaction.DESTROY)));

    static {
        for (DeferredBlock<? extends Block> block : List.of(HIVE_RESIN, HARDENED_RESIN, CHITIN_PLATING, LUMEN_POD, HIVE_DOOR,
                HIVE_EGG, RESIN_COCOON, BROOD_SACK, HIVE_CORE, CORE_CARAPACE)) {
            ModRegistries.ITEMS.registerSimpleBlockItem(block);
        }
    }

    private static BlockBehaviour.Properties hive(MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).isValidSpawn((state, level, pos, type) -> false);
    }

    private ModBlocks() {}

    static void init() {}
}
