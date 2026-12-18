package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.registry.ModEntities;
import com.joyg63tk.jginfest.registry.ModTags;
import com.joyg63tk.jginfest.siege.HullDamage;
import com.joyg63tk.jginfest.siege.SableCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A glob of acid spat by the hive queen or a Spitter. It arcs like a llama's spit and burns what it hits; the
 * queen's also poisons. It has no model: it is drawn with particles, so it glows the same green as her egg sack.
 */
public class AcidSpit extends Projectile {
    private static final DustParticleOptions ACID = new DustParticleOptions(new Vector3f(0.65f, 1.0f, 0.2f), 1.6f);

    /** Damage on a hit, and the poison it gives (0 ticks = none). Set by the shooter when it spits. */
    private float damage;
    private int poisonTicks;
    private int poisonLevel = 1;
    /** Block damage on a hit, as a multiple of {@link #damage} (0 = none). */
    private float hullMultiplier;
    /**
     * Aimed at a wall shielding the target: the acid eats into any block it hits. Otherwise it only eats into vehicles,
     * so a missed shot never melts the landscape.
     */
    private boolean siege;

    public AcidSpit(EntityType<? extends AcidSpit> type, Level level) {
        super(type, level);
    }

    /** The queen's spit: damage and poison from the [queen] config. */
    public AcidSpit(Level level, LivingEntity owner) {
        this(level, owner, InfestationConfig.QUEEN_SPIT_DAMAGE.get().floatValue(),
                InfestationConfig.QUEEN_SPIT_POISON_SECONDS.get() * 20, InfestationConfig.QUEEN_SPIT_POISON_LEVEL.get());
        this.hullMultiplier = InfestationConfig.QUEEN_SPIT_HULL_MULTIPLIER.get().floatValue();
    }

    public AcidSpit(Level level, LivingEntity owner, float damage, int poisonTicks, int poisonLevel) {
        this(ModEntities.ACID_SPIT.get(), level);
        setOwner(owner);
        this.damage = damage;
        this.poisonTicks = poisonTicks;
        this.poisonLevel = Math.max(1, poisonLevel);
    }

    /** Sets how hard it eats into blocks, and whether it was aimed at a wall (see {@link #siege}). */
    public AcidSpit hull(float multiplier, boolean siege) {
        this.hullMultiplier = multiplier;
        this.siege = siege;
        return this;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("Damage", damage);
        tag.putInt("PoisonTicks", poisonTicks);
        tag.putInt("PoisonLevel", poisonLevel);
        tag.putFloat("HullMultiplier", hullMultiplier);
        tag.putBoolean("Siege", siege);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        damage = tag.getFloat("Damage");
        poisonTicks = tag.getInt("PoisonTicks");
        poisonLevel = Math.max(1, tag.getInt("PoisonLevel"));
        hullMultiplier = tag.getFloat("HullMultiplier");
        siege = tag.getBoolean("Siege");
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
                level().addParticle(ACID, getX() + motion.x * i / 3, getY() + motion.y * i / 3, getZ() + motion.z * i / 3, 0, 0, 0);
            }
            if (random.nextInt(3) == 0) level().addParticle(ParticleTypes.ITEM_SLIME, getX(), getY(), getZ(), 0, 0, 0);
        }
        if (level().getBlockStates(getBoundingBox()).noneMatch(BlockBehaviour.BlockStateBase::isAir) || isInWaterOrBubble()) {
            discard();
            return;
        }
        setDeltaMovement(motion.scale(0.99));
        if (!isNoGravity()) setDeltaMovement(getDeltaMovement().add(0, -0.05, 0));
        setPos(x, y, z);
        if (tickCount > 100) discard();
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && !target.getType().is(ModTags.HIVE_MEMBERS);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        Entity owner = getOwner();
        Entity target = result.getEntity();
        LivingEntity shooter = owner instanceof LivingEntity living ? living : null;
        if (target.hurt(damageSources().spit(this, shooter), damage) && target instanceof LivingEntity living && poisonTicks > 0) {
            living.addEffect(new MobEffectInstance(MobEffects.POISON, poisonTicks, poisonLevel - 1), owner);
        }
    }

    /**
     * Acid eats into the block it splashes: the block hit takes the full hull damage and the blocks around it a quarter.
     * Vehicle blocks always; other blocks only when the shot was aimed at a wall (see {@link #siege}). Glass and other
     * blocks in the acid_resistant tag don't react to it.
     */
    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (!(level() instanceof ServerLevel level) || hullMultiplier <= 0 || !(getOwner() instanceof LivingEntity owner)) return;
        BlockPos pos = result.getBlockPos();
        float amount = damage * hullMultiplier;
        corrode(level, pos, amount, owner);
        for (Direction d : Direction.values()) corrode(level, pos.relative(d), amount * 0.25f, owner);
    }

    /** Eats into one block: not glass and the like (the acid_resistant tag), and only vehicle blocks unless it was a siege shot. */
    private void corrode(ServerLevel level, BlockPos pos, float amount, LivingEntity owner) {
        if (level.getBlockState(pos).is(ModTags.ACID_RESISTANT)) return;
        if (siege || SableCompat.isVehicleBlock(level, pos)) HullDamage.hit(level, pos, amount, owner);
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ACID, getX(), getY(), getZ(), 18, 0.4, 0.3, 0.4, 0.02);
            playSound(SoundEvents.SLIME_SQUISH, 1.0f, 0.6f);
            discard();
        }
    }
}
