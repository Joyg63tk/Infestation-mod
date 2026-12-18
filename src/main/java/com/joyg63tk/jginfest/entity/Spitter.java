package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.hive.HiveWorkers;
import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.registry.ModTags;
import com.joyg63tk.jginfest.siege.Breach;
import com.joyg63tk.jginfest.siege.SableCompat;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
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
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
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
 * The Spitter, the hive's ranged sentry: a spitting spider whose tall domed carapace holds an acid gland and a
 * silk gland. It fills the skeleton's role.
 * <p>
 * To fire it must plant itself: it spreads its legs wide and sinks low, and while planted it cannot walk and
 * only turns slowly, so flanking it works. Planted, it fires every 3 seconds: acid globs that burn
 * (attackDamage times acidMultiplier), and every fourth shot (every 12 seconds) a silk wad instead, which lands
 * as a web trap on the floor (see {@link WebShot}). It unplants to follow a target that leaves its sight or range,
 * or to back away from one that gets too close.
 * <p>
 * Like the Corpse Beetle it is part of its hive's population (tier 2 and up) and guards the hive's rooms out to
 * guardRange blocks. One from a spawn egg has no hive and hunts players anywhere, like a skeleton.
 */
public class Spitter extends Monster implements GeoEntity, HiveDweller {
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.spitter.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.spitter.walk");
    private static final RawAnimation PLANT = RawAnimation.begin().thenPlayAndHold("animation.spitter.plant");
    private static final RawAnimation UNPLANT = RawAnimation.begin().thenPlay("animation.spitter.unplant");
    private static final RawAnimation ACID = RawAnimation.begin().thenPlay("animation.spitter.acid_spit");
    private static final RawAnimation WEB = RawAnimation.begin().thenPlay("animation.spitter.web_shot");

    /** Stance, synced for the animations: free to walk, planted (or planting), or unplanting. */
    private static final EntityDataAccessor<Byte> STANCE = SynchedEntityData.defineId(Spitter.class, EntityDataSerializers.BYTE);
    private static final byte FREE = 0, PLANTED = 1, UNPLANTING = 2;

    /** Animation lengths and release ticks, in ticks (from spitter.animation.json). */
    private static final int PLANT_TICKS = 14, UNPLANT_TICKS = 12;
    private static final int ACID_LENGTH = 20, ACID_RELEASE = 10;
    private static final int WEB_LENGTH = 26, WEB_RELEASE = 12;
    /** One shot every 3 seconds; every fourth shot (every 12 seconds) is a web shot instead of acid. */
    private static final int SHOT_INTERVAL = 60, WEB_EVERY = 4;
    /** How fast it turns while planted, in degrees per tick, and how far off its aim a target may be when it fires. */
    private static final float PLANTED_TURN = 2.5f, FIRE_HALF_ANGLE = 25f;
    /** A target closer than this makes it back off before planting again. */
    private static final double TOO_CLOSE = 3.0;
    private static final int HIVE_CHECK_EVERY = 20;
    private static final double ALARM_RANGE = 16;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Nullable
    private BlockPos hiveCore;
    private boolean adopted;
    /** A wild arthropod its hive claimed at spawn: not in the hive's count (see {@link HiveDweller#claimForHive}). */
    private boolean claimed;
    private boolean guardSet;
    /** Shots fired so far: decides which shot is the next web shot. */
    private int shots;

    public Spitter(EntityType<? extends Spitter> type, Level level) {
        super(type, level);
        this.xpReward = 8;
        setPathfindingMalus(PathType.DAMAGE_FIRE, 0f);
        setPathfindingMalus(PathType.DANGER_FIRE, 0f);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 24)
                .add(Attributes.ARMOR, 4)
                .add(Attributes.ATTACK_DAMAGE, 5)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.FOLLOW_RANGE, 28)
                .add(Attributes.STEP_HEIGHT, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STANCE, FREE);
    }

    private byte stance() {
        return entityData.get(STANCE);
    }

    private void setStance(byte stance) {
        entityData.set(STANCE, stance);
    }

    @Override
    public HiveWorkers.Kind kind() {
        return HiveWorkers.Kind.SPITTER;
    }

    /** Applies the [spitter] config: health, armor, damage and speed. */
    private void applyStats() {
        AttributeInstance health = getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            float share = getMaxHealth() > 0 ? getHealth() / getMaxHealth() : 1f;
            health.setBaseValue(InfestationConfig.SPITTER_HEALTH.get());
            setHealth(Math.max(1f, share * getMaxHealth()));
        }
        setBase(Attributes.ARMOR, InfestationConfig.SPITTER_ARMOR.get());
        setBase(Attributes.ATTACK_DAMAGE, InfestationConfig.SPITTER_DAMAGE.get());
        setBase(Attributes.MOVEMENT_SPEED, InfestationConfig.SPITTER_SPEED.get());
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

    /** Guards the hive's planned rooms, out to guardRange blocks past the farthest one. */
    private void setGuardArea(ServerLevel level) {
        if (hiveCore == null || !(level.getBlockEntity(hiveCore) instanceof HiveCoreBlockEntity core)) return;
        HivePlan plan = core.plan();
        if (plan == null) return;
        restrictTo(hiveCore, (int) Math.ceil(core.reachRadius()) + InfestationConfig.SPITTER_GUARD_RANGE.get());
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
        goalSelector.addGoal(2, new SentryGoal());
        goalSelector.addGoal(5, new MoveTowardsRestrictionGoal(this, 1.0));
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 12f));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                p -> HiveMobs.isIntruder(p) && inGuardArea(p)));
        // Anti-air: an intruder aboard a vehicle over its hive is a target even out of sight inside the hull.
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Player.class, 10, false, false,
                p -> HiveMobs.isIntruder(p) && inGuardArea(p) && SableCompat.isOnVehicle(p)));
    }

    private boolean inGuardArea(LivingEntity e) {
        return !hasRestriction() || isWithinRestriction(e.blockPosition());
    }

    /** A planted Spitter cannot be pushed around. */
    @Override
    public boolean isPushable() {
        return stance() == FREE && super.isPushable();
    }

    /**
     * Walks into range and sight of its target, plants itself, then fires on a fixed rhythm while it turns slowly
     * to follow the target. Unplants when the target gets away or comes too close.
     */
    private final class SentryGoal extends Goal {
        private enum State { MOVE, PLANTING, PLANTED, FIRING, UNPLANTING }

        private State state = State.MOVE;
        private int ticks;
        /** Ticks until the next shot may start. */
        private int reload;
        /** Ticks the target has been out of reach (out of sight, range or aim) or too close. */
        private int lost, close;
        private boolean firingWeb;
        /** After backing away from a target that came too close, it plants again where it stopped. */
        private int retreat;
        /**
         * A vehicle hull or wall shielding a target it can't see: it fires at that instead. Looked for twice a second
         * while the target is out of sight.
         */
        @Nullable
        private Breach.Obstacle wall;
        private int wallCheck;
        /** The wall the shot in hand is aimed at, or null when it is aimed at the target. */
        @Nullable
        private Breach.Obstacle shotWall;

        SentryGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = getTarget();
            return t != null && t.isAlive();
        }

        @Override
        public boolean canContinueToUse() {
            // Finish the shot or the stance change in hand, and never leave the goal planted.
            return state != State.MOVE || canUse();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void start() {
            state = State.MOVE;
            lost = close = retreat = 0;
        }

        @Override
        public void stop() {
            state = State.MOVE;
            setStance(FREE);
            wall = shotWall = null;
            getNavigation().stop();
        }

        /** Turns towards the target, or towards the hull or wall shielding it. */
        private void aimAt(LivingEntity t, float maxTurn) {
            Breach.Obstacle w = shotWall != null ? shotWall : wall;
            if (w != null) turnTowards(w.point().x, w.point().z, maxTurn);
            else turnTowards(t, maxTurn);
        }

        /** The hull or wall between it and an unseen target, refreshed every 10 ticks; null while the target is in sight. */
        @Nullable
        private Breach.Obstacle wall(LivingEntity t, boolean seen) {
            if (seen) {
                wall = null;
                return null;
            }
            if (wall != null && level().getBlockState(wall.pos()).isAir()) wall = null;
            if (--wallCheck <= 0) {
                wallCheck = 10;
                // Only blocks acid eats into: no point spitting at glass.
                wall = Breach.between(Spitter.this, t, range() + 2, state -> !state.is(ModTags.ACID_RESISTANT));
            }
            return wall;
        }

        private double range() {
            return InfestationConfig.SPITTER_RANGE.get();
        }

        @Override
        public void tick() {
            if (reload > 0) reload--;
            LivingEntity t = getTarget();
            boolean valid = t != null && t.isAlive() && canAttack(t);
            if (valid && wall == null) getLookControl().setLookAt(t, 30f, 30f);
            else if (valid) getLookControl().setLookAt(wall.point().x, wall.point().y, wall.point().z, 30f, 30f);
            switch (state) {
                case MOVE -> move(t, valid);
                case PLANTING -> {
                    getNavigation().stop();
                    if (valid) aimAt(t, PLANTED_TURN);
                    if (++ticks >= PLANT_TICKS) state = State.PLANTED;
                }
                case PLANTED -> planted(t, valid);
                case FIRING -> {
                    getNavigation().stop();
                    if (valid) aimAt(t, PLANTED_TURN);
                    ticks++;
                    if (ticks == (firingWeb ? WEB_RELEASE : ACID_RELEASE) && valid) {
                        if (shotWall != null) shootAt(shotWall.point(), !shotWall.vehicle());
                        else shoot(t, firingWeb);
                    }
                    if (ticks >= (firingWeb ? WEB_LENGTH : ACID_LENGTH)) {
                        state = State.PLANTED;
                        shotWall = null;
                    }
                }
                case UNPLANTING -> {
                    getNavigation().stop();
                    if (++ticks >= UNPLANT_TICKS) {
                        state = State.MOVE;
                        setStance(FREE);
                        if (retreat > 0) backOff(t);
                    }
                }
            }
        }

        private void move(@Nullable LivingEntity t, boolean valid) {
            if (!valid) return;
            if (retreat > 0) {
                // Backing away from a target that came too close: plant again once it stops or the time is up.
                if (--retreat > 0 && !getNavigation().isDone()) return;
                retreat = 0;
            }
            if (inGuardArea(t)) lost = 0;
            else if (++lost > 60) {
                setTarget(null); // a sentry does not leave its hive for long
                return;
            }
            double dist = distanceTo(t);
            boolean seen = getSensing().hasLineOfSight(t);
            // Too close: back off first, unless there is nowhere to go.
            if (seen && dist <= TOO_CLOSE && backOff(t)) return;
            // In range of a target it can't see behind a hull or wall: it plants and fires at that.
            boolean shielded = !seen && dist <= range() * 0.85 && wall(t, false) != null;
            if ((seen || shielded) && dist <= range() * 0.85) {
                lost = close = 0;
                getNavigation().stop();
                state = State.PLANTING;
                ticks = 0;
                setStance(PLANTED);
                playSound(SoundEvents.SPIDER_STEP, 1.0f, 0.5f);
                return;
            }
            if (inGuardArea(t) && (getNavigation().isDone() || tickCount % 10 == 0)) getNavigation().moveTo(t, 1.0);
        }

        private void planted(@Nullable LivingEntity t, boolean valid) {
            getNavigation().stop();
            if (!valid) {
                unplant();
                return;
            }
            double dist = distanceTo(t);
            boolean seen = getSensing().hasLineOfSight(t);
            Breach.Obstacle shield = wall(t, seen);
            aimAt(t, PLANTED_TURN);
            boolean aimed = shield != null ? facing(shield.point().x, shield.point().z, FIRE_HALF_ANGLE)
                    : facing(t.getX(), t.getZ(), FIRE_HALF_ANGLE);
            boolean engageable = seen || shield != null;
            // It cannot chase while planted: give up the spot when the target stays out of reach a while.
            lost = (!engageable || dist > range() + 2 || !inGuardArea(t)) ? lost + 1 : 0;
            close = dist < TOO_CLOSE ? close + 1 : 0;
            if (lost > 40 || close > 20) {
                if (close > 20) retreat = 40;
                unplant();
                return;
            }
            if (reload <= 0 && engageable && aimed && dist <= range() + 2) {
                // At a wall it fires only acid: a web trap is for the target's feet.
                shotWall = seen ? null : shield;
                firingWeb = shotWall == null && shots % WEB_EVERY == WEB_EVERY - 1;
                shots++;
                state = State.FIRING;
                ticks = 0;
                reload = SHOT_INTERVAL;
                triggerAnim("attack", firingWeb ? "web_shot" : "acid_spit");
            }
        }

        private void unplant() {
            state = State.UNPLANTING;
            ticks = 0;
            setStance(UNPLANTING);
        }

        /** Scuttles a few blocks away from the target. False if it found nowhere to go. */
        private boolean backOff(@Nullable LivingEntity t) {
            retreat = 0;
            if (t == null) return false;
            Vec3 away = DefaultRandomPos.getPosAway(Spitter.this, 8, 4, t.position());
            if (away == null || (hasRestriction() && !isWithinRestriction(BlockPos.containing(away)))) return false;
            if (!getNavigation().moveTo(away.x, away.y, away.z, 1.2)) return false;
            retreat = 40;
            return true;
        }
    }

    /** Spits from its fangs: an acid glob at the target, or a silk wad lobbed at its feet. */
    private void shoot(LivingEntity t, boolean web) {
        double yaw = Math.toRadians(yBodyRot);
        Vec3 mouth = position().add(-Math.sin(yaw) * 1.3, 0.45, Math.cos(yaw) * 1.3);
        double dx = t.getX() - mouth.x, dz = t.getZ() - mouth.z;
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (web) {
            // A lob that lands at the target's feet: pick a flight time, then solve the launch speed for the
            // projectile's gravity (0.05) and drag (0.99 per tick).
            WebShot shot = new WebShot(level(), this);
            shot.setPos(mouth);
            double dy = t.getY() - mouth.y;
            int time = Mth.clamp((int) Math.round(dist * 1.5), 12, 40);
            double reach = (1 - Math.pow(0.99, time)) / 0.01;
            double horizontal = dist / reach;
            double vy = (dy + 0.025 * time * time) / reach;
            if (dist > 1e-3) shot.setDeltaMovement(dx / dist * horizontal, vy, dz / dist * horizontal);
            else shot.setDeltaMovement(0, vy, 0);
            level().addFreshEntity(shot);
            playSound(SoundEvents.WOOL_PLACE, 1.2f, 0.5f);
        } else {
            float damage = (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * InfestationConfig.SPITTER_ACID_MULTIPLIER.get());
            AcidSpit spit = new AcidSpit(level(), this, damage, 0, 1)
                    .hull(InfestationConfig.SPITTER_ACID_HULL_MULTIPLIER.get().floatValue(), false);
            spit.setPos(mouth);
            double dy = t.getY(0.5) - mouth.y;
            spit.shoot(dx, dy + dist * 0.2, dz, 1.6f, 3f);
            level().addFreshEntity(spit);
            playSound(SoundEvents.LLAMA_SPIT, 1.0f, 0.8f);
        }
    }

    /**
     * An acid glob at a hull or wall shielding its target ({@code siege}: it eats into whatever block it hits). Aimed
     * straight at the point with the same small lift as a normal shot.
     */
    private void shootAt(Vec3 point, boolean siege) {
        double yaw = Math.toRadians(yBodyRot);
        Vec3 mouth = position().add(-Math.sin(yaw) * 1.3, 0.45, Math.cos(yaw) * 1.3);
        double dx = point.x - mouth.x, dy = point.y - mouth.y, dz = point.z - mouth.z;
        double dist = Math.sqrt(dx * dx + dz * dz);
        float damage = (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * InfestationConfig.SPITTER_ACID_MULTIPLIER.get());
        AcidSpit spit = new AcidSpit(level(), this, damage, 0, 1)
                .hull(InfestationConfig.SPITTER_ACID_HULL_MULTIPLIER.get().floatValue(), siege);
        spit.setPos(mouth);
        spit.shoot(dx, dy + dist * 0.2, dz, 1.6f, 1.5f);
        level().addFreshEntity(spit);
        playSound(SoundEvents.LLAMA_SPIT, 1.0f, 0.8f);
    }

    /** Whether a point lies within {@code halfAngle} degrees of the way it faces. */
    private boolean facing(double x, double z, double halfAngle) {
        double dx = x - getX(), dz = z - getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-3) return true;
        double yaw = Math.toRadians(yBodyRot);
        return (dx * -Math.sin(yaw) + dz * Math.cos(yaw)) / len >= Math.cos(Math.toRadians(halfAngle));
    }

    private void turnTowards(LivingEntity t, float maxTurn) {
        turnTowards(t.getX(), t.getZ(), maxTurn);
    }

    private void turnTowards(double x, double z, float maxTurn) {
        float wanted = (float) (Mth.atan2(z - getZ(), x - getX()) * Mth.RAD_TO_DEG) - 90f;
        setYRot(Mth.approachDegrees(getYRot(), wanted, maxTurn));
        yBodyRot = getYRot();
        yHeadRot = getYRot();
    }

    @Override
    public void travel(Vec3 input) {
        // Planted, its legs are dug in: no walking, sliding or being shoved (falling still works).
        if (stance() != FREE && onGround()) {
            setDeltaMovement(0, getDeltaMovement().y, 0);
            input = Vec3.ZERO;
        }
        super.travel(input);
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

    // ------------------------------------------------------------------ sounds

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.SPIDER_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SPIDER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SPIDER_DEATH;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.SPIDER_STEP, 0.3f, 1.1f);
    }

    @Override
    public float getVoicePitch() {
        return 0.8f + getRandom().nextFloat() * 0.15f;
    }

    // ------------------------------------------------------------------ save

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (hiveCore != null) tag.putLong("HiveCore", hiveCore.asLong());
        if (claimed) tag.putBoolean("Claimed", true);
        tag.putInt("Shots", shots);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        hiveCore = tag.contains("HiveCore") ? BlockPos.of(tag.getLong("HiveCore")) : null;
        claimed = hiveCore != null && tag.getBoolean("Claimed");
        shots = tag.getInt("Shots");
        adopted = false;
        guardSet = false;
        if (hiveCore != null && !claimed) setPersistenceRequired();
        applyStats();
    }

    // ------------------------------------------------------------------ GeckoLib

    /** Hive members pass by each other instead of shoving. */
    @Override
    protected void doPush(Entity other) {
        if (HiveMobs.shouldPush(this, other)) super.doPush(other);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "movement", 3, state -> switch (stance()) {
            case PLANTED -> state.setAndContinue(PLANT);
            case UNPLANTING -> state.setAndContinue(UNPLANT);
            default -> state.setAndContinue(HiveMobs.isWalking(state) ? WALK : IDLE);
        }));
        controllers.add(new AnimationController<>(this, "attack", 0, state -> PlayState.STOP)
                .triggerableAnim("acid_spit", ACID)
                .triggerableAnim("web_shot", WEB));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
