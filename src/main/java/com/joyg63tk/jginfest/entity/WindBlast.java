package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.entity.behemoth.BehemothPart;
import com.joyg63tk.jginfest.registry.ModEntities;
import com.joyg63tk.jginfest.registry.ModParticles;
import com.joyg63tk.jginfest.registry.ModTags;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A ball of wind the Gale Darter spits while it hovers. It flies straight and bursts on the first thing it meets,
 * shoving everyone near away. Whoever it hits takes all of its damage, the rest half. Walls and shields stop it. It
 * has no model: it is drawn as swirling wind particles.
 */
public class WindBlast extends Projectile {
    private static final double BURST_RADIUS = 2.5;
    private static final int LIFE = 60;

    private float damage;

    public WindBlast(EntityType<? extends WindBlast> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    public WindBlast(Level level, LivingEntity owner, float damage) {
        this(ModEntities.WIND_BLAST.get(), level);
        setOwner(owner);
        this.damage = damage;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("Damage", damage);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        damage = tag.getFloat("Damage");
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 motion = getDeltaMovement();
        if (level().isClientSide) {
            swirl(motion);
        } else {
            HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
            if (hit.getType() == HitResult.Type.MISS) {      // it is wider than the line it flies along
                for (Entity e : level().getEntities(this, getBoundingBox().expandTowards(motion), this::canHitEntity)) {
                    hit = new EntityHitResult(e);
                    break;
                }
            }
            if (hit.getType() != HitResult.Type.MISS) {
                burst(hit);
                return;
            }
        }
        setPos(position().add(motion));
        if (!level().isClientSide && tickCount > LIFE) discard();
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && !(target instanceof BehemothPart) && !(target instanceof Projectile) && !spares(target);
    }

    /** Hive members and monsters are left alone. */
    private static boolean spares(Entity e) {
        return e.getType().is(ModTags.HIVE_MEMBERS) || e instanceof Enemy;
    }

    private void burst(HitResult hit) {
        Entity struck = hit instanceof EntityHitResult e ? e.getEntity() : null;
        LivingEntity shooter = getOwner() instanceof LivingEntity living ? living : null;
        // just short of a wall, so that the wall does not hide those in front of it
        Vec3 at = struck != null ? struck.getBoundingBox().getCenter() : hit.getLocation().subtract(getDeltaMovement().normalize().scale(0.2));
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().move(at.subtract(position())).inflate(BURST_RADIUS), e -> e.isAlive() && !spares(e))) {
            Vec3 centre = e.getBoundingBox().getCenter();
            if (e != struck && (centre.distanceTo(at) > BURST_RADIUS + e.getBbWidth() / 2 || level().clip(new ClipContext(at, centre,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS)) continue;
            if (!e.hurt(damageSources().mobProjectile(this, shooter), e == struck ? damage : damage / 2)) continue;
            Vec3 away = e == struck ? getDeltaMovement() : centre.subtract(at);
            away = new Vec3(away.x, 0, away.z);
            double keep = 1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
            if (away.lengthSqr() < 1.0E-4 || keep <= 0) continue;
            away = away.normalize().scale(0.7 * keep);
            e.push(away.x, 0.3 * keep, away.z);
            e.hurtMarked = true;
        }
        if (level() instanceof ServerLevel level) {
            level.playSound(null, at.x, at.y, at.z, SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.HOSTILE, 2.0f, 0.7f);
            level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.CLOUD, at.x, at.y, at.z, 16, 0.5, 0.5, 0.5, 0.15);
        }
        discard();
    }

    /** A ring of wind turning around its path. */
    private void swirl(Vec3 motion) {
        if (motion.lengthSqr() < 1.0E-4) return;
        Vec3 d = motion.normalize();
        Vec3 side = Math.abs(d.y) > 0.95 ? new Vec3(1, 0, 0) : d.cross(new Vec3(0, 1, 0)).normalize(), up = side.cross(d);
        Vec3 middle = getBoundingBox().getCenter();
        for (int i = 0; i < 8; i++) {
            double a = tickCount * 0.7 + i * Math.PI / 4;
            Vec3 p = middle.add(side.scale(Math.cos(a) * 0.6)).add(up.scale(Math.sin(a) * 0.6)).add(motion.scale(i / 8.0));
            level().addParticle(i % 2 == 0 ? ModParticles.WIND_SLASH.get() : ParticleTypes.CLOUD, p.x, p.y, p.z, d.x * 0.2, d.y * 0.2, d.z * 0.2);
        }
        level().addParticle(ParticleTypes.SMALL_GUST, middle.x, middle.y, middle.z, 0, 0, 0);
    }
}
