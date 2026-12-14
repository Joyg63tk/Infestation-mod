package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.block.WebTrapBlock;
import com.joyg63tk.jginfest.registry.ModEntities;
import com.joyg63tk.jginfest.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A wad of silk lobbed by a Spitter. It does no damage: where it lands it spreads a web trap on the floor (see
 * {@link WebTrapBlock}). A direct hit lays the trap under the target's feet, so it springs at once. Drawn with
 * particles only.
 */
public class WebShot extends Projectile {
    private static final DustParticleOptions SILK = new DustParticleOptions(new Vector3f(0.95f, 0.93f, 0.98f), 1.4f);

    public WebShot(EntityType<? extends WebShot> type, Level level) {
        super(type, level);
    }

    public WebShot(Level level, LivingEntity owner) {
        this(ModEntities.WEB_SHOT.get(), level);
        setOwner(owner);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 motion = getDeltaMovement();
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS) onHit(hit);
        if (isRemoved()) return;
        double x = getX() + motion.x, y = getY() + motion.y, z = getZ() + motion.z;
        updateRotation();
        if (level().isClientSide) {
            for (int i = 0; i < 3; i++) {
                level().addParticle(SILK, getX() + motion.x * i / 3, getY() + motion.y * i / 3, getZ() + motion.z * i / 3, 0, 0, 0);
            }
            if (random.nextInt(2) == 0) level().addParticle(ParticleTypes.WHITE_ASH, getX(), getY(), getZ(), 0, 0, 0);
        }
        if (isInWaterOrBubble()) {
            discard();
            return;
        }
        setDeltaMovement(motion.scale(0.99));
        if (!isNoGravity()) setDeltaMovement(getDeltaMovement().add(0, -0.05, 0));
        setPos(x, y, z);
        if (tickCount > 120) discard();
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && !target.getType().is(ModTags.HIVE_MEMBERS);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (level() instanceof ServerLevel level) land(level, floorBelow(level, result.getEntity().blockPosition()));
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (!(level() instanceof ServerLevel level)) return;
        BlockPos pos = result.getBlockPos();
        BlockPos spot = result.getDirection() == Direction.UP ? pos.above() : floorBelow(level, pos.relative(result.getDirection()));
        land(level, spot);
    }

    /** The first spot at or below {@code start} (up to 4 blocks down) where a web trap can lie, or start. */
    private BlockPos floorBelow(ServerLevel level, BlockPos start) {
        BlockPos.MutableBlockPos p = start.mutable();
        for (int i = 0; i < 5; i++, p.move(Direction.DOWN)) {
            if (WebTrapBlock.canLieAt(level, p)) return p.immutable();
        }
        return start;
    }

    private void land(ServerLevel level, BlockPos centre) {
        WebTrapBlock.spread(level, centre);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBWEB.defaultBlockState()),
                centre.getX() + 0.5, centre.getY() + 0.2, centre.getZ() + 0.5, 24, 0.8, 0.1, 0.8, 0.05);
        playSound(SoundEvents.WOOL_PLACE, 1.0f, 0.6f);
        discard();
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (!level().isClientSide && !isRemoved()) discard();
    }
}
