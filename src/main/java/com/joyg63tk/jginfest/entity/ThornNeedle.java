package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.registry.ModEntities;
import com.joyg63tk.jginfest.registry.ModParticles;
import com.joyg63tk.jginfest.registry.ModTags;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A poison needle from the Thornreaper's needle spray. It flies straight and fast (no gravity), poisons what it hits
 * and breaks on any block. It has no model: it is drawn as a short streak of particles.
 */
public class ThornNeedle extends Projectile {
    private static final DustParticleOptions STREAK = new DustParticleOptions(new Vector3f(0.78f, 1.0f, 0.36f), 0.6f);

    private float damage;
    private int poisonTicks;
    private int life = 20;

    public ThornNeedle(EntityType<? extends ThornNeedle> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    public ThornNeedle(Level level, LivingEntity owner, float damage, int poisonTicks, int life) {
        this(ModEntities.THORN_NEEDLE.get(), level);
        setOwner(owner);
        this.damage = damage;
        this.poisonTicks = poisonTicks;
        this.life = life;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("Damage", damage);
        tag.putInt("PoisonTicks", poisonTicks);
        tag.putInt("Life", life);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        damage = tag.getFloat("Damage");
        poisonTicks = tag.getInt("PoisonTicks");
        life = tag.getInt("Life");
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 motion = getDeltaMovement();
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS) onHit(hit);
        if (isRemoved()) return;
        updateRotation();
        if (level().isClientSide) {
            for (int i = 0; i < 3; i++) {
                level().addParticle(STREAK, getX() - motion.x * i / 3, getY() - motion.y * i / 3, getZ() - motion.z * i / 3, 0, 0, 0);
            }
        }
        setPos(getX() + motion.x, getY() + motion.y, getZ() + motion.z);
        if (!level().isClientSide && (tickCount > life
                || level().getBlockStates(getBoundingBox()).noneMatch(BlockBehaviour.BlockStateBase::isAir))) {
            discard();
        }
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && !target.getType().is(ModTags.HIVE_MEMBERS)
                && !(target instanceof net.minecraft.world.entity.monster.Enemy)
                && !(target instanceof ThornreaperPart part && part.getParent() == getOwner());
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        Entity owner = getOwner();
        LivingEntity shooter = owner instanceof LivingEntity living ? living : null;
        Entity target = result.getEntity();
        if (target.hurt(damageSources().mobProjectile(this, shooter), damage) && target instanceof LivingEntity living && poisonTicks > 0) {
            living.addEffect(new MobEffectInstance(MobEffects.POISON, poisonTicks, 0), owner);
        }
        if (level() instanceof ServerLevel level) {
            level.sendParticles(ModParticles.VENOM_MIST.get(), getX(), getY(), getZ(), 2, 0.1, 0.1, 0.1, 0.01);
        }
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (!level().isClientSide) discard();
    }
}
