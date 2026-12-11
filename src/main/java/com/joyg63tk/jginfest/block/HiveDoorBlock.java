package com.joyg63tk.jginfest.block;

import com.joyg63tk.jginfest.registry.ModItems;
import com.joyg63tk.jginfest.registry.ModTags;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;


/**
 * Hive door. Closed, it looks and acts like a hardened resin wall, so attackers cannot tell it from the
 * hive's walls; hive members pass through it anyway. Open, it is invisible and has no shape at all.
 * Players open it only by breaking it or by using a pheromone gland on it, which opens every door
 * block connected to it, one after another in a ripple.
 */
public class HiveDoorBlock extends Block {
    public static final MapCodec<HiveDoorBlock> CODEC = simpleCodec(HiveDoorBlock::new);
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    /** Set while the block waits for its turn in a ripple: when its tick comes, it flips open or closed. */
    public static final BooleanProperty RIPPLE = BooleanProperty.create("ripple");
    /** Ticks between one door block flipping and the next: half a second. */
    public static final int RIPPLE_DELAY = 10;

    public HiveDoorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(OPEN, false).setValue(RIPPLE, false).setValue(HiveWallBlock.TIER, 1));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OPEN, RIPPLE, HiveWallBlock.TIER);
    }

    /** Closed doors harden with the hive's tier, like its walls. */
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return super.getDestroyProgress(state, player, level, pos) / HiveWallBlock.TIER_HARDNESS[state.getValue(HiveWallBlock.TIER) - 1];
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
        if (!level.isClientSide && level instanceof ServerLevel serverLevel) startRipple(serverLevel, pos, 1);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * Starts a ripple at a door block: it flips (open to closed or closed to open) after {@code delay} ticks,
     * then every connected door block in the same state flips half a second after its neighbour.
     */
    public static void startRipple(ServerLevel level, BlockPos pos, int delay) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof HiveDoorBlock door) || state.getValue(RIPPLE)) return;
        level.setBlock(pos, state.setValue(RIPPLE, true), Block.UPDATE_CLIENTS);
        level.scheduleTick(pos, door, delay);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.getValue(RIPPLE)) return;
        boolean wasOpen = state.getValue(OPEN);
        // Pass the ripple on to connected door blocks that are still in the old state.
        for (Direction dir : Direction.values()) {
            BlockPos next = pos.relative(dir);
            BlockState other = level.getBlockState(next);
            if (other.getBlock() instanceof HiveDoorBlock && other.getValue(OPEN) == wasOpen && !other.getValue(RIPPLE))
                startRipple(level, next, RIPPLE_DELAY);
        }
        // A door never closes on a player or mob standing in it: it waits and tries again.
        if (wasOpen && !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), e -> !isHiveMember(e)).isEmpty()) {
            level.scheduleTick(pos, this, RIPPLE_DELAY);
            return;
        }
        level.setBlock(pos, state.setValue(OPEN, !wasOpen).setValue(RIPPLE, false), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.SLIME_SQUISH_SMALL, SoundSource.BLOCKS, 0.7f,
                (wasOpen ? 0.6f : 0.9f) + random.nextFloat() * 0.2f);
    }
}
