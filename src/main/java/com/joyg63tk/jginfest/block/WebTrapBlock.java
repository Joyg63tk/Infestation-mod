package com.joyg63tk.jginfest.block;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.entity.HiveMobs;
import com.joyg63tk.jginfest.registry.ModBlocks;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A mat of sticky silk left on the floor where a Spitter's web shot lands. It lies flat and stays for
 * [spitter] webTrapSeconds. An intruding player who steps on it springs it: cobwebs wrap their feet and head
 * (see {@link TrapWebBlock}). Hive members walk over it. It drops nothing.
 */
public class WebTrapBlock extends Block {
    public static final MapCodec<WebTrapBlock> CODEC = simpleCodec(WebTrapBlock::new);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);

    public WebTrapBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    /** Whether a trap can lie at {@code pos}: an empty spot on a solid floor. */
    public static boolean canLieAt(LevelReader level, BlockPos pos) {
        BlockState here = level.getBlockState(pos);
        return (here.isAir() || here.is(ModBlocks.WEB_TRAP.get()) || (here.canBeReplaced() && here.getFluidState().isEmpty()))
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    /** Lays a 3 by 3 web trap centred on {@code centre}, on every spot of it where a trap can lie. */
    public static void spread(ServerLevel level, BlockPos centre) {
        BlockState trap = ModBlocks.WEB_TRAP.get().defaultBlockState();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos p = centre.offset(dx, 0, dz);
                if (!canLieAt(level, p)) continue;
                if (level.getBlockState(p).is(trap.getBlock())) {
                    // A fresh shot on an old trap renews it.
                    level.scheduleTick(p, trap.getBlock(), lifetime());
                } else {
                    level.setBlock(p, trap, Block.UPDATE_ALL);
                }
            }
        }
    }

    private static int lifetime() {
        return Math.max(1, InfestationConfig.SPITTER_WEB_TRAP_SECONDS.get() * 20);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return net.minecraft.world.phys.shapes.Shapes.empty();
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        return direction == Direction.DOWN && !canSurvive(state, level, pos)
                ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
                : super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!oldState.is(state.getBlock())) level.scheduleTick(pos, this, lifetime());
    }

    /** Its time is up: the silk dries out and falls apart. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.removeBlock(pos, false);
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !(entity instanceof Player player) || !HiveMobs.isIntruder(player)) return;
        spring((ServerLevel) level, pos, player);
    }

    /** Wraps the player's feet and head in cobwebs; the trap is used up. */
    private void spring(ServerLevel level, BlockPos pos, Player player) {
        level.removeBlock(pos, false);
        BlockState web = ModBlocks.TRAP_WEB.get().defaultBlockState();
        BlockPos feet = player.blockPosition();
        for (BlockPos p : new BlockPos[]{feet, feet.above()}) {
            BlockState here = level.getBlockState(p);
            if (here.isAir() || here.is(this) || (here.canBeReplaced() && here.getFluidState().isEmpty())) {
                level.setBlock(p, web, Block.UPDATE_ALL);
            }
        }
        level.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1.0f, 0.5f);
        level.playSound(null, pos, SoundEvents.SPIDER_AMBIENT, SoundSource.HOSTILE, 0.6f, 1.4f);
    }
}
