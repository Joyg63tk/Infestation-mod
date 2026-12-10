package com.joyg63tk.jginfest.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A translucent egg cluster laid in brood chambers. Decorative for now; later it hatches castes. */
public class HiveEggBlock extends Block {
    public static final MapCodec<HiveEggBlock> CODEC = simpleCodec(HiveEggBlock::new);
    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 11, 13);

    public HiveEggBlock(Properties properties) {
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
