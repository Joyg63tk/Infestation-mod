package com.joyg63tk.jginfest.block;

import com.joyg63tk.jginfest.InfestationConfig;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A cobweb from a sprung web trap. It holds like a vanilla cobweb but vanishes after [spitter] webCobwebSeconds,
 * so trap webs don't pile up around the hive. It drops nothing.
 */
public class TrapWebBlock extends WebBlock {
    public static final MapCodec<WebBlock> CODEC = simpleCodec(TrapWebBlock::new);

    public TrapWebBlock(Properties properties) {
        super(properties);
    }

    @Override
    public MapCodec<WebBlock> codec() {
        return CODEC;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!oldState.is(state.getBlock())) {
            level.scheduleTick(pos, this, Math.max(1, InfestationConfig.SPITTER_TRAP_WEB_SECONDS.get() * 20));
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.removeBlock(pos, false);
    }
}
