package com.joyg63tk.jginfest.block;

import com.joyg63tk.jginfest.hive.HiveLoot;
import com.joyg63tk.jginfest.hive.HiveRegistry;
import com.joyg63tk.jginfest.hive.InfrastructureType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

import java.util.Random;

/**
 * The heart of a hive structure. Breaking it, by hand or by explosion, takes the structure down until the
 * hive rebuilds it, drops the structure's loot (config lists, more at higher tiers) and tells nearby players
 * what the hive lost.
 */
public class InfrastructureHeartBlock extends Block {
    public static final EnumProperty<InfrastructureType> TYPE = EnumProperty.create("type", InfrastructureType.class);
    private static final double ANNOUNCE_RANGE = 48;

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
            HiveRegistry.Record hive = HiveRegistry.get(serverLevel).takeDown(pos);
            if (hive != null) {
                InfrastructureType type = state.getValue(TYPE);
                Random rnd = new Random(serverLevel.getRandom().nextLong());
                for (ItemStack stack : HiveLoot.infrastructureDrops(type, hive.tier, rnd)) popResource(serverLevel, pos, stack);
                announce(serverLevel, pos, type);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** Players nearby are told, in the hive's own terms, how losing this structure hurts the hive. */
    private static void announce(ServerLevel level, BlockPos pos, InfrastructureType type) {
        Component message = Component.translatable("message.jginfest.heart_destroyed." + type.getSerializedName())
                .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC);
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) < ANNOUNCE_RANGE * ANNOUNCE_RANGE) {
                player.sendSystemMessage(message);
            }
        }
        level.playSound(null, pos, SoundEvents.SLIME_DEATH_SMALL, SoundSource.BLOCKS, 1.5f, 0.5f);
    }
}
