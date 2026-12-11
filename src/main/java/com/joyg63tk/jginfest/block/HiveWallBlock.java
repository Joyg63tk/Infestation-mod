package com.joyg63tk.jginfest.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * A hive wall (hardened resin, chitin plating) that hardens with the hive's tier. The tier is a block state,
 * so client and server agree on how long it takes to break. Hives raise it on their walls when they grow.
 */
public class HiveWallBlock extends Block {
    public static final IntegerProperty TIER = IntegerProperty.create("tier", 1, 4);
    /**
     * Break time multiplier at tiers 1 to 4. Tier 1 is the base hardness: 5 seconds with an iron pickaxe.
     * Tier 4 walls take three times as long, close to obsidian, so fortresses keep their walls late in the game.
     */
    public static final float[] TIER_HARDNESS = {1.0f, 1.5f, 2.25f, 3.0f};

    public HiveWallBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(TIER, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TIER);
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return super.getDestroyProgress(state, player, level, pos) / TIER_HARDNESS[state.getValue(TIER) - 1];
    }

    /** The state with the hive tier set, for blocks that carry one; any other state is returned as is. */
    public static BlockState withTier(BlockState state, int tier) {
        int t = Math.max(1, Math.min(4, tier));
        return state.hasProperty(TIER) ? state.setValue(TIER, t) : state;
    }
}
