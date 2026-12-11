package com.joyg63tk.jginfest.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A membrane sack of developing brood, laid around the queen in her chamber. Breaking it spills Worker Pupae
 * (see its loot table), which players can carry off to raise worker arthropods of their own. Like any hive
 * block, breaking one counts as an attack on the hive.
 */
public class BroodSackBlock extends Block {
    public static final MapCodec<BroodSackBlock> CODEC = simpleCodec(BroodSackBlock::new);
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 13, 14);

    public BroodSackBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
