package com.joyg63tk.jginfest.block;

import com.joyg63tk.jginfest.entity.HiveQueen;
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
import net.minecraft.world.entity.Mob;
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

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;


/**
 * Hive door. Closed, it looks and acts like a hardened resin wall, so attackers cannot tell it from the
 * hive's walls. Open, it is invisible and has no shape at all. A hive member walking up to a closed door
 * opens the whole doorway for itself (a "passage"), and the doorway closes again once no member is near it.
 * Should a door ever close on a member, the member can still walk out of it and does not suffocate.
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
    /** Set on a door held open for passing hive members: it closes itself again once none is near. */
    public static final BooleanProperty PASSAGE = BooleanProperty.create("passage");
    /** Ticks between checks of whether a passage can close again: one second. */
    public static final int PASSAGE_CHECK = 20;
    /** How far (in blocks) from a passage door a hive member keeps it open. */
    private static final double PASSAGE_HOLD_RANGE = 2.5;
    /** Most door blocks one passage opens: a doorway is far smaller, this only stops a runaway fill. */
    private static final int PASSAGE_MAX_BLOCKS = 64;

    public HiveDoorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(OPEN, false).setValue(RIPPLE, false).setValue(PASSAGE, false)
                .setValue(HiveWallBlock.TIER, 1));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OPEN, RIPPLE, PASSAGE, HiveWallBlock.TIER);
    }

    /** Closed doors harden with the hive's tier, like its walls. */
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return super.getDestroyProgress(state, player, level, pos) / HiveWallBlock.TIER_HARDNESS[state.getValue(HiveWallBlock.TIER) - 1];
    }

    public static boolean isHiveMember(Entity entity) {
        return entity != null && entity.getType().is(ModTags.HIVE_MEMBERS);
    }

    /**
     * True for a hive member that opens doors as it walks up to them. The queen does not: she never leaves
     * her chamber, and her doors stay sealed.
     */
    public static boolean opensDoors(Entity entity) {
        return isHiveMember(entity) && !(entity instanceof HiveQueen) && entity.isAlive();
    }

    /**
     * Opens the doors right in front of a hive member that is walking somewhere: every closed door block
     * within a block and a bit of it, together with the rest of its doorway. Called a few times a second
     * per walking member.
     */
    public static void openFor(ServerLevel level, Mob mob) {
        if (!opensDoors(mob) || mob.getNavigation().isDone()) return;
        AABB reach = mob.getBoundingBox().inflate(1.25, 0.5, 1.25);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(reach.minX, reach.minY, reach.minZ),
                BlockPos.containing(reach.maxX, reach.maxY, reach.maxZ))) {
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof HiveDoorBlock && !state.getValue(OPEN) && !state.getValue(RIPPLE)) {
                openPassage(level, pos.immutable());
            }
        }
    }

    /** Opens the closed doorway that the door block at {@code start} is part of, all at once, as a passage. */
    private static void openPassage(ServerLevel level, BlockPos start) {
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(start);
        seen.add(start);
        int opened = 0;
        while (!queue.isEmpty() && opened < PASSAGE_MAX_BLOCKS) {
            BlockPos pos = queue.poll();
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof HiveDoorBlock door) || state.getValue(OPEN) || state.getValue(RIPPLE)) continue;
            level.setBlock(pos, state.setValue(OPEN, true).setValue(PASSAGE, true), Block.UPDATE_ALL);
            level.scheduleTick(pos, door, PASSAGE_CHECK);
            opened++;
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                if (seen.add(next) && level.isLoaded(next)) queue.add(next);
            }
        }
        if (opened > 0) {
            level.playSound(null, start, SoundEvents.SLIME_SQUISH_SMALL, SoundSource.BLOCKS, 0.6f,
                    0.9f + level.random.nextFloat() * 0.2f);
        }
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
        if (!state.getValue(RIPPLE)) {
            if (state.getValue(PASSAGE) && state.getValue(OPEN)) tickPassage(state, level, pos, random);
            return;
        }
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
        level.setBlock(pos, state.setValue(OPEN, !wasOpen).setValue(RIPPLE, false).setValue(PASSAGE, false), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.SLIME_SQUISH_SMALL, SoundSource.BLOCKS, 0.7f,
                (wasOpen ? 0.6f : 0.9f) + random.nextFloat() * 0.2f);
    }

    /**
     * A passage closes again once no door-opening member is within a couple of blocks and nothing stands in
     * the door block; until then it checks again every second.
     */
    private void tickPassage(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean memberNear = !level.getEntitiesOfClass(Mob.class, new AABB(pos).inflate(PASSAGE_HOLD_RANGE),
                HiveDoorBlock::opensDoors).isEmpty();
        if (memberNear || !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) {
            level.scheduleTick(pos, this, PASSAGE_CHECK);
            return;
        }
        level.setBlock(pos, state.setValue(OPEN, false).setValue(PASSAGE, false), Block.UPDATE_ALL);
        if (random.nextInt(4) == 0) {
            level.playSound(null, pos, SoundEvents.SLIME_SQUISH_SMALL, SoundSource.BLOCKS, 0.5f, 0.6f + random.nextFloat() * 0.2f);
        }
    }
}
