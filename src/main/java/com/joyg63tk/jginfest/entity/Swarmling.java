package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.hive.HiveWorkers;
import com.joyg63tk.jginfest.registry.ModTags;
import com.joyg63tk.jginfest.siege.Breach;
import com.joyg63tk.jginfest.siege.HullDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.EnumSet;

/**
 * The Swarmling, a burr flea: a small round, spiny shell on a tick's short front legs and a flea's big jumping legs.
 * Fast and weak, it fills the silverfish's role.
 * <p>
 * It fights hit and run. Whenever it has a target it moves only in fast zigzag hops, each one angled off to the
 * other side, so it is hard to hit or shoot; it steers the hops along its path, so it still finds its way round
 * walls. Up close it bites, hops away a few times, circles around its target and comes back for another pass. With
 * no target it walks. One alone is a nuisance; a swarm is dangerous.
 * <p>
 * Hives keep a swarm (swarmlings.perTier) and the queen only replaces lost ones while a clutch mound stands. A lone
 * one also spawns in the wild by day, as the low-danger daytime hostile. One from a spawn egg has no hive.
 */
public class Swarmling extends Monster implements GeoEntity, HiveDweller {
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.swarmling.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.swarmling.walk");
    private static final RawAnimation HOP = RawAnimation.begin().thenLoop("animation.swarmling.hop");
    private static final RawAnimation BITE = RawAnimation.begin().thenPlay("animation.swarmling.bite");

    /** True while it fights in hops (synced for the hop animation). */
    private static final EntityDataAccessor<Boolean> HOPPING = SynchedEntityData.defineId(Swarmling.class, EntityDataSerializers.BOOLEAN);

    /** Bite animation length and the tick its jaws snap shut (from swarmling.animation.json). */
    private static final int BITE_LENGTH = 10, BITE_HIT = 5;
    /** How far past its hitbox its jaws reach. */
    private static final double MELEE_REACH = 0.7;
    /** How far from its eyes its jaws reach a block in its way. */
    private static final double BLOCK_REACH = 1.4;
    /** Upward speed of a hop: a low, quick bound. */
    private static final double HOP_UP = 0.34, HOP_UP_HIGH = 0.52;
    private static final int HIVE_CHECK_EVERY = 20;
    private static final double ALARM_RANGE = 12;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Nullable
    private BlockPos hiveCore;
    private boolean adopted;
    private boolean claimed;
    private boolean guardSet;

    public Swarmling(EntityType<? extends Swarmling> type, Level level) {
        super(type, level);
        this.xpReward = 2;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 6)
                .add(Attributes.ATTACK_DAMAGE, 2)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 24)
                .add(Attributes.STEP_HEIGHT, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(HOPPING, false);
    }

    @Override
    public HiveWorkers.Kind kind() {
        return HiveWorkers.Kind.SWARMLING;
    }

    /** Applies the [swarmling] config: health, damage and speed. */
    private void applyStats() {
        AttributeInstance health = getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            float share = getMaxHealth() > 0 ? getHealth() / getMaxHealth() : 1f;
            health.setBaseValue(InfestationConfig.SWARMLING_HEALTH.get());
            setHealth(Math.max(1f, share * getMaxHealth()));
        }
        setBase(Attributes.ATTACK_DAMAGE, InfestationConfig.SWARMLING_DAMAGE.get());
        setBase(Attributes.MOVEMENT_SPEED, InfestationConfig.SWARMLING_SPEED.get());
    }

    private void setBase(Holder<Attribute> attribute, double value) {
        AttributeInstance instance = getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType spawnType,
                                        @Nullable SpawnGroupData spawnData) {
        SpawnGroupData data = super.finalizeSpawn(level, difficulty, spawnType, spawnData);
        applyStats();
        setHealth(getMaxHealth());
        return data;
    }

    // ------------------------------------------------------------------ hive link

    @Override
    public void bindToHive(BlockPos core) {
        this.hiveCore = core.immutable();
        this.adopted = true;
        setPersistenceRequired();
        applyStats();
        setHealth(getMaxHealth());
        guardSet = false;
    }

    @Override
    public void claimForHive(BlockPos core) {
        this.hiveCore = core.immutable();
        this.claimed = true;
        this.adopted = true;
        guardSet = false;
    }

    @Override
    public boolean isClaimed() {
        return claimed;
    }

    @Override
    @Nullable
    public BlockPos hiveCore() {
        return hiveCore;
    }

    private void checkHive(ServerLevel level) {
        switch (HiveMobs.checkHive(level, this, hiveCore, adopted, claimed)) {
            case ADOPTED -> adopted = true;
            case GO_INSIDE -> {
                discard();
                return;
            }
            case ORPHANED -> {
                hiveCore = null;
                claimed = false;
                clearRestriction();
                return;
            }
            case STAY -> {}
        }
        if (hiveCore != null && !guardSet) setGuardArea(level);
    }

    /** Swarms over the hive's rooms, out to guardRange blocks past the farthest one. */
    private void setGuardArea(ServerLevel level) {
        if (hiveCore == null || !(level.getBlockEntity(hiveCore) instanceof HiveCoreBlockEntity core) || core.plan() == null) return;
        restrictTo(hiveCore, (int) Math.ceil(core.reachRadius()) + InfestationConfig.SWARMLING_GUARD_RANGE.get());
        guardSet = true;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel level && hiveCore != null && !claimed) HiveWorkers.onDied(level, hiveCore, kind());
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return (hiveCore == null || claimed) && super.removeWhenFarAway(distance);
    }

    // ------------------------------------------------------------------ AI

    @Override
    protected PathNavigation createNavigation(Level level) {
        return HiveMobs.navigation(this, level);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new HitAndRunGoal());
        goalSelector.addGoal(5, new MoveTowardsRestrictionGoal(this, 1.0));
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.9));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                p -> HiveMobs.isIntruder(p) && inGuardArea(p)));
    }

    private boolean inGuardArea(LivingEntity e) {
        return !hasRestriction() || isWithinRestriction(e.blockPosition());
    }

    private double edgeDistance(LivingEntity t) {
        return Math.max(0, distanceTo(t) - (getBbWidth() + t.getBbWidth()) / 2);
    }

    private void face(double dx, double dz) {
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
        setYRot(yaw);
        yBodyRot = yHeadRot = yaw;
    }

    /** Hit and run: zigzag-hop in, bite, hop away, circle around the target and come back. */
    private final class HitAndRunGoal extends Goal {
        private enum Phase { HOP_IN, BITE, HOP_OUT, CIRCLE }

        private Phase phase = Phase.HOP_IN;
        private int ticks;
        /** Ticks to wait on the ground before the next hop. */
        private int hopWait;
        private boolean wasAirborne;
        /** Which way the next hop swerves: +1 or -1. */
        private int side = 1;
        private int hopsLeft;
        /** The way to its target, refreshed every few ticks; it hops from node to node along it. */
        @Nullable
        private Path path;
        private int circleDir = 1;
        /** The block the bite in hand is aimed at, when it is chewing through a hull or wall instead of biting its target. */
        @Nullable
        private Breach.Obstacle biteBlock;
        private final Breach.Tracker breach = new Breach.Tracker(Swarmling.this, BLOCK_REACH);
        private float circleAngle;
        private int outside;

        HitAndRunGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = getTarget();
            return t != null && t.isAlive();
        }

        @Override
        public boolean canContinueToUse() {
            return phase == Phase.BITE || canUse();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void start() {
            setPhase(Phase.HOP_IN);
            outside = 0;
            path = null;
        }

        @Override
        public void stop() {
            setPhase(Phase.HOP_IN);
            entityData.set(HOPPING, false);
            path = null;
            biteBlock = null;
            breach.reset();
            getNavigation().stop();
        }

        private void setPhase(Phase p) {
            phase = p;
            ticks = 0;
            entityData.set(HOPPING, p != Phase.BITE);
        }

        @Override
        public void tick() {
            ticks++;
            LivingEntity t = getTarget();
            boolean landed = onGround() && wasAirborne;
            wasAirborne = !onGround();
            if (landed) hopWait = 2;
            else if (onGround() && hopWait > 0) hopWait--;
            if (t == null || !t.isAlive()) return;
            if (!inGuardArea(t)) {
                if (++outside > 60) {
                    setTarget(null);
                    return;
                }
            } else {
                outside = 0;
            }
            getLookControl().setLookAt(t, 30f, 30f);
            double gap = edgeDistance(t);
            switch (phase) {
                case HOP_IN -> {
                    // A hull shielding its target, or a wall it can't get past: it hops up and chews through.
                    Breach.Obstacle wall = breach.update(t);
                    if (wall != null) {
                        Vec3 p = wall.point();
                        if (breach.inReach(wall) && onGround()) {
                            biteBlock = wall;
                            startBite();
                        } else {
                            hop(p.x - getX(), p.z - getZ(), 15f, 0.8, p.y - getY() > 0.5 ? HOP_UP_HIGH : HOP_UP);
                        }
                        return;
                    }
                    if (gap <= MELEE_REACH) {
                        startBite();
                        return;
                    }
                    Vec3 next = waypoint(t);
                    // A higher hop to get up a step on its path.
                    hop(next.x - getX(), next.z - getZ(), 30f, 1.0, next.y - getY() > 0.5 ? HOP_UP_HIGH : HOP_UP);
                }
                case BITE -> {
                    getNavigation().stop();
                    if (biteBlock != null) {
                        face(biteBlock.point().x - getX(), biteBlock.point().z - getZ());
                        if (ticks == BITE_HIT) biteBlock(biteBlock);
                    } else {
                        face(t.getX() - getX(), t.getZ() - getZ());
                        if (ticks == BITE_HIT) bite(t);
                    }
                    if (ticks >= BITE_LENGTH) {
                        biteBlock = null;
                        hopsLeft = 2 + random.nextInt(2);
                        setPhase(Phase.HOP_OUT);
                    }
                }
                case HOP_OUT -> {
                    if (hopsLeft <= 0 && onGround() && hopWait <= 0) {
                        circleDir = random.nextBoolean() ? 1 : -1;
                        circleAngle = (float) Mth.atan2(getZ() - t.getZ(), getX() - t.getX());
                        hopsLeft = 2 + random.nextInt(3);
                        setPhase(Phase.CIRCLE);
                        return;
                    }
                    if (hop(getX() - t.getX(), getZ() - t.getZ(), 35f, 1.0)) hopsLeft--;
                }
                case CIRCLE -> {
                    // Swing round the target at a few blocks, then dive back in.
                    if (hopsLeft <= 0 && onGround() && hopWait <= 0) {
                        path = null;
                        setPhase(Phase.HOP_IN);
                        return;
                    }
                    double radius = 4.5;
                    float next = circleAngle + circleDir * 0.9f;
                    double px = t.getX() + Math.cos(next) * radius, pz = t.getZ() + Math.sin(next) * radius;
                    if (hop(px - getX(), pz - getZ(), 15f, 0.85)) {
                        circleAngle = next;
                        hopsLeft--;
                    }
                }
            }
        }

        /**
         * Where to hop next on the way to {@code t}: the next node of its path, or straight at it when the path is
         * clear or it has none. The path is refreshed every 10 ticks.
         */
        private Vec3 waypoint(LivingEntity t) {
            if (path == null || ticks % 10 == 0) path = getNavigation().createPath(t, 0);
            if (path == null || path.isDone()) return t.position();
            while (!path.isDone()) {
                Vec3 node = Vec3.atBottomCenterOf(path.getNextNodePos());
                if (node.distanceToSqr(getX(), node.y, getZ()) > 1.5 * 1.5) {
                    // Far enough to be worth a hop; past the last node the target itself is the goal.
                    return path.getNextNodeIndex() >= path.getNodeCount() - 2 ? t.position() : node;
                }
                path.advance();
            }
            return t.position();
        }

        /**
         * One hop along (dx, dz), swerved {@code swerve} degrees (give or take) to alternating sides. Only from the
         * ground, once it has steadied after the last landing. True if it hopped.
         */
        private boolean hop(double dx, double dz, float swerve, double speedScale) {
            return hop(dx, dz, swerve, speedScale, HOP_UP);
        }

        private boolean hop(double dx, double dz, float swerve, double speedScale, double up) {
            getNavigation().stop();
            if (!onGround() || hopWait > 0) return false;
            double len = Math.sqrt(dx * dx + dz * dz);
            if (len < 1e-3) return false;
            double angle = Math.toRadians(side * (swerve * 0.7 + random.nextFloat() * swerve * 0.6));
            side = -side;
            double cos = Math.cos(angle), sin = Math.sin(angle);
            double hx = (dx * cos - dz * sin) / len, hz = (dx * sin + dz * cos) / len;
            double speed = InfestationConfig.SWARMLING_HOP_SPEED.get() * speedScale;
            setDeltaMovement(hx * speed, up, hz * speed);
            hasImpulse = true;
            face(hx, hz);
            hopWait = 3;
            playSound(SoundEvents.SILVERFISH_STEP, 0.5f, 1.5f);
            return true;
        }

        private void startBite() {
            getNavigation().stop();
            setPhase(Phase.BITE);
            triggerAnim("attack", "bite");
        }

        private void biteBlock(Breach.Obstacle block) {
            if (!(level() instanceof ServerLevel level)) return;
            float damage = (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * InfestationConfig.SWARMLING_BITE_MULTIPLIER.get()
                    * InfestationConfig.SWARMLING_BITE_HULL_MULTIPLIER.get());
            playSound(SoundEvents.SILVERFISH_AMBIENT, 1.0f, 1.4f);
            HullDamage.hit(level, block.pos(), damage, Swarmling.this);
        }

        private void bite(LivingEntity t) {
            if (edgeDistance(t) > MELEE_REACH + 0.6) return;
            float damage = (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * InfestationConfig.SWARMLING_BITE_MULTIPLIER.get());
            playSound(SoundEvents.SILVERFISH_AMBIENT, 1.0f, 1.4f);
            if (t.hurt(damageSources().mobAttack(Swarmling.this), damage)) setLastHurtMob(t);
        }
    }

    // ------------------------------------------------------------------ damage

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (HiveMobs.isHiveHazard(source)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && source.getEntity() instanceof Player player && !player.isCreative()) {
            HiveMobs.raiseAlarm(this, player, ALARM_RANGE);
        }
        return hurt;
    }

    @Override
    public void baseTick() {
        super.baseTick();
        HiveMobs.clearHiveFire(this);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (level() instanceof ServerLevel level && (tickCount + getId()) % HIVE_CHECK_EVERY == 0) checkHive(level);
    }

    @Override
    public void makeStuckInBlock(BlockState state, Vec3 motionMultiplier) {
        if (state.getBlock() instanceof WebBlock) return; // arthropods walk through webs
        super.makeStuckInBlock(state, motionMultiplier);
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        return !target.getType().is(ModTags.HIVE_MEMBERS) && super.canAttack(target);
    }

    /** Hive members pass by each other instead of shoving. */
    @Override
    protected void doPush(Entity other) {
        if (HiveMobs.shouldPush(this, other)) super.doPush(other);
    }

    // ------------------------------------------------------------------ sounds

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.SILVERFISH_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SILVERFISH_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SILVERFISH_DEATH;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.SILVERFISH_STEP, 0.15f, 1.3f);
    }

    // ------------------------------------------------------------------ save

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (hiveCore != null) tag.putLong("HiveCore", hiveCore.asLong());
        if (claimed) tag.putBoolean("Claimed", true);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        hiveCore = tag.contains("HiveCore") ? BlockPos.of(tag.getLong("HiveCore")) : null;
        claimed = hiveCore != null && tag.getBoolean("Claimed");
        adopted = false;
        guardSet = false;
        if (hiveCore != null && !claimed) setPersistenceRequired();
        applyStats();
    }

    // ------------------------------------------------------------------ GeckoLib

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "movement", 2, state -> {
            if (entityData.get(HOPPING)) return state.setAndContinue(HOP);
            return state.setAndContinue(HiveMobs.isWalking(state) ? WALK : IDLE);
        }));
        controllers.add(new AnimationController<>(this, "attack", 0, state -> PlayState.STOP)
                .triggerableAnim("bite", BITE));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
