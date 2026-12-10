package com.joyg63tk.jginfest.block;

import com.joyg63tk.jginfest.block.entity.ResinCocoonBlockEntity;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * A silk cocoon that stores items instead of a chest. It has no inventory screen: break it and everything
 * inside spills out. Loot-table cocoons roll their contents when they are broken.
 */
public class ResinCocoonBlock extends BaseEntityBlock {
    public static final MapCodec<ResinCocoonBlock> CODEC = simpleCodec(ResinCocoonBlock::new);
    /** Hanging cocoons dangle from the ceiling on a silk strand. */
    public static final BooleanProperty HANGING = BooleanProperty.create("hanging");
    private static final VoxelShape STANDING = Block.box(2, 0, 2, 14, 13, 14);
    private static final VoxelShape HANGING_SHAPE = Shapes.or(Block.box(3, 2, 3, 13, 14, 13), Block.box(7, 14, 7, 9, 16, 9));

    public ResinCocoonBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(HANGING, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HANGING);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(HANGING) ? HANGING_SHAPE : STANDING;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ResinCocoonBlockEntity(pos, state);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel
                && level.getBlockEntity(pos) instanceof ResinCocoonBlockEntity cocoon) {
            boolean any = false;
            for (ItemStack stack : cocoon.takeContents(serverLevel)) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stack);
                any = true;
            }
            if (any) level.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1.0f, 0.6f);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
