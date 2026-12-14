package com.joyg63tk.jginfest.block;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.entity.HiveWorker;
import com.joyg63tk.jginfest.registry.ModEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.Supplier;

/**
 * An egg a Worker Pupa turns into when a player uses it on one of the hive's passive arthropods. It hatches
 * into that kind of arthropod after pupaHatchMinutes. This is the only way players can grow their livestock:
 * hive mobs cannot be bred. The hatchling belongs to no hive. Breaking the egg before it hatches gives the
 * pupa back.
 */
public class PupaEggBlock extends Block {
    public static final MapCodec<PupaEggBlock> CODEC = simpleCodec(PupaEggBlock::new);
    public static final EnumProperty<Hatchling> KIND = EnumProperty.create("kind", Hatchling.class);
    private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 9, 12);

    /** What an egg hatches into. */
    public enum Hatchling implements StringRepresentable {
        WEAVER("weaver", ModEntities.WEAVER::get),
        FORAGER("forager", ModEntities.FORAGER::get),
        GRAZER("grazer", ModEntities.GRAZER::get),
        REPLETE("replete", ModEntities.REPLETE::get);

        private final String name;
        private final Supplier<? extends EntityType<? extends HiveWorker>> type;

        Hatchling(String name, Supplier<? extends EntityType<? extends HiveWorker>> type) {
            this.name = name;
            this.type = type;
        }

        public EntityType<? extends HiveWorker> type() {
            return type.get();
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        /** The hatchling for a mob type, or null if pupae cannot hatch into it. */
        public static Hatchling of(EntityType<?> type) {
            for (Hatchling h : values()) if (h.type() == type) return h;
            return null;
        }
    }

    public PupaEggBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(KIND, Hatchling.GRAZER));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(KIND);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbour, net.minecraft.world.level.LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        if (dir == Direction.DOWN && !canSurvive(state, level, pos)) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        return super.updateShape(state, dir, neighbour, level, pos, neighbourPos);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (!level.isClientSide && !old.is(this)) {
            level.scheduleTick(pos, this, Math.max(1, (int) Math.round(InfestationConfig.PUPA_HATCH_MINUTES.get() * 1200)));
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        HiveWorker mob = state.getValue(KIND).type().create(level);
        level.destroyBlock(pos, false);
        if (mob == null) return;
        mob.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360f, 0f);
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.BREEDING, null);
        level.addFreshEntity(mob);
        level.playSound(null, pos, SoundEvents.SNIFFER_EGG_HATCH, SoundSource.NEUTRAL, 0.9f, 1.3f);
        level.sendParticles(ParticleTypes.ITEM_SLIME, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 12, 0.3, 0.2, 0.3, 0.05);
    }
}
