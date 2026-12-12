package com.joyg63tk.jginfest.block;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.hive.HiveRegistry;
import com.joyg63tk.jginfest.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The hive core. Its block entity stores the hive's plan and tier and places rooms that are still pending. */
public class HiveCoreBlock extends BaseEntityBlock {
    public static final MapCodec<HiveCoreBlock> CODEC = simpleCodec(HiveCoreBlock::new);

    public HiveCoreBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    /**
     * A destroyed core ends its hive: it leaves the registry, so it no longer grows, spreads or raids. It drops
     * nether stars by the hive's tier (config coreNetherStarsPerTier), so hives replace the Wither as their source.
     */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel) {
            if (level.getBlockEntity(pos) instanceof HiveCoreBlockEntity core) {
                List<? extends Integer> stars = InfestationConfig.CORE_NETHER_STARS.get();
                int tier = Math.max(1, Math.min(core.tier(), stars.size()));
                int count = stars.isEmpty() ? 0 : stars.get(tier - 1);
                if (count > 0) popResource(level, pos, new ItemStack(Items.NETHER_STAR, count));
            }
            HiveRegistry.get(serverLevel).remove(pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HiveCoreBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, ModBlockEntities.HIVE_CORE.get(), HiveCoreBlockEntity::serverTick);
    }
}
