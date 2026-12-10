package com.joyg63tk.jginfest.block;

import com.joyg63tk.jginfest.registry.ModItems;
import com.joyg63tk.jginfest.registry.ModTags;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * Hive door. Closed, it looks and acts like a hardened resin wall, so attackers cannot tell it from the
 * hive's walls; hive members pass through it anyway. Open, it is invisible and has no shape at all.
 * Players open it only by breaking it or by using a pheromone gland on it, which opens every door
 * block connected to it.
 */
public class HiveDoorBlock extends Block {
    public static final MapCodec<HiveDoorBlock> CODEC = simpleCodec(HiveDoorBlock::new);
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    /** Most door blocks one gland use opens. */
    private static final int MAX_CHAIN = 512;

    public HiveDoorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(OPEN, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OPEN);
    }

    public static boolean isHiveMember(Entity entity) {
        return entity != null && entity.getType().is(ModTags.HIVE_MEMBERS);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(OPEN) ? Shapes.empty() : Shapes.block();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (state.getValue(OPEN)) return Shapes.empty();
        if (context instanceof EntityCollisionContext entityContext && isHiveMember(entityContext.getEntity())) return Shapes.empty();
        return Shapes.block();
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(OPEN) ? Shapes.empty() : Shapes.block();
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return state.getValue(OPEN) ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(OPEN);
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(OPEN) ? 0 : level.getMaxLightLevel();
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return state.getValue(OPEN);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(ModItems.PHEROMONE_GLAND.get()) || state.getValue(OPEN)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            setChain(level, pos, true);
            level.playSound(null, pos, SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.BLOCKS, 1.0f, 0.6f);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * Opens or closes the door block at {@code start} and every door block connected to it.
     *
     * @return how many blocks changed
     */
    public static int setChain(Level level, BlockPos start, boolean open) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        todo.add(start.immutable());
        seen.add(start.immutable());
        int changed = 0;
        while (!todo.isEmpty() && seen.size() <= MAX_CHAIN) {
            BlockPos pos = todo.poll();
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof HiveDoorBlock)) continue;
            if (state.getValue(OPEN) != open) {
                level.setBlock(pos, state.setValue(OPEN, open), Block.UPDATE_ALL);
                changed++;
            }
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                if (seen.add(next) && level.getBlockState(next).getBlock() instanceof HiveDoorBlock) todo.add(next);
            }
        }
        return changed;
    }
}
