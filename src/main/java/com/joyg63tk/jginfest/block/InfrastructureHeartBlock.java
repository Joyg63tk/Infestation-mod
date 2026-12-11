package com.joyg63tk.jginfest.block;

import com.joyg63tk.jginfest.hive.HiveRegistry;
import com.joyg63tk.jginfest.hive.InfrastructureType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * The heart of a hive structure. Breaking it, by hand or by explosion, takes the structure down until the
 * hive rebuilds it. Its loot depends on the structure (see the block's loot table).
 */
public class InfrastructureHeartBlock extends Block {
    public static final EnumProperty<InfrastructureType> TYPE = EnumProperty.create("type", InfrastructureType.class);

    public InfrastructureHeartBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(TYPE, InfrastructureType.SPIRE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TYPE);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel) {
            HiveRegistry.get(serverLevel).takeDown(pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
