package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.registry.ModBlocks;
import com.joyg63tk.jginfest.registry.ModParticles;
import com.joyg63tk.jginfest.registry.ModTags;
import com.joyg63tk.jginfest.siege.HullDamage;
import com.joyg63tk.jginfest.siege.SableCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.entity.PartEntity;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;

/**
 * The Thornreaper, a 9-block giant mantis: the first Behemoth (roaming boss).
 * <p>
 * It waits perfectly still (by a tree, if one is near) until a player comes within ambushRange or hits it, then
 * ambushes: it springs at the spot the player stood and chops both scythes into a 9x9 area (Slowness IV, Poison II),
 * and follows up with a combo of slashes. Out of slash range it holds a high guard that blocks hits from the front
 * (not area hits, or hits from behind or above) and walks after its prey.
 * <p>
 * Every 20% of health it loses, it staggers (guard down, attacks stopped, cooldowns reset) and moves to the next
 * phase, which unlocks an attack. It opens each phase with the new attack, then picks at random from everything it
 * has unlocked: phase 1 invisible ambush (and it no longer gives up a chase; smash through anything it is stuck on),
 * phase 2 needle spray, phase 3 leap slash, phase 4 defensive burrow. Smash is not a random pick: it fires whenever it
 * is stuck while chasing, again and again until it is free.
 */
public class Thornreaper extends Monster implements GeoEntity {
    // ------------------------------------------------------------------ animations (thornreaper.animation.json)
    private static final String A = "animation.thornreaper.";
    private static final RawAnimation IDLE = loop("idle"), WALK = loop("walk"), GUARD = loop("guard"), GUARD_WALK = loop("guard_walk"),
            DEATH = RawAnimation.begin().thenPlayAndHold(A + "death"),
            DAZED = loop("stagger_loop"), SPRAY_LOOP = loop("spray_loop"), LEAP_AIR = loop("leap_air"), BURIED_LOOP = loop("burrow_hidden");

    private static RawAnimation loop(String name) {
        return RawAnimation.begin().thenLoop(A + name);
    }

    private static RawAnimation once(String name) {
        return RawAnimation.begin().thenPlay(A + name);
    }

    /** Animation lengths and key moments, in ticks. */
    private static final int AMBUSH_LENGTH = 36, AMBUSH_LOCK = 9, AMBUSH_LAUNCH = 12, AMBUSH_HIT = 18;
    private static final int SLASH_LENGTH = 42, SLASH_HIT_1 = 17, SLASH_HIT_2 = 27, SLASH_CUT = 8;
    private static final int STAGGER_LENGTH = 24, RECOVER_LENGTH = 18;
    private static final int SMASH_LENGTH = 48, SMASH_HIT = 29;
    private static final int SPRAY_START = 18, SPRAY_FIRE = 80, SPRAY_END = 16;
    private static final int LEAP_START = 14, LEAP_TAKEOFF = 11, LEAP_FLIGHT = 17, LEAP_SPIN = 30, LEAP_SLIDE = 16, LEAP_END = 14;
    private static final int DIG_LENGTH = 44, DIG_UNDER = 40;
    private static final int RISE_LENGTH = 36, RISE_LOCK = 6, RISE_MOVE = 9, RISE_HIT = 17;
    private static final int PULLED_LENGTH = 28;

    /** How far in front of its body the scythes strike, in blocks. */
    private static final double STRIKE_REACH = 5.5;
    /** Slash reach: a player this close (edge to edge, in front) can be slashed. */
    private static final double SLASH_RANGE = 6.0;
    private static final double SPIN_RADIUS = 7.0;
    /** Ticks it must stay buried before it may come out again. */
    private static final int MIN_BURIED = 60;
    /** Ticks from death to removal: the 3 s death animation, then a second lying still. */
    private static final int DEATH_TICKS = 80;
    /** The movement speed the walk animations were keyed for. */
    private static final double WALK_ANIM_SPEED = 0.32;
    /** Extra push per tick toward its path while it swims (water drag holds it to about 4 blocks a second). */
    private static final double SWIM_STROKE = 0.04;
    /** How far up it looks for a ledge to jump onto out of water or a pit. */
    private static final int CLIMB_HEIGHT = 48;
    /** Ticks its target may hide underneath it before it smashes the floor, and how far down it looks and breaks. */
    private static final int UNDER_SMASH_TICKS = 40, UNDER_SMASH_DEPTH = 8;
    private static final double BURY_DEPTH = 7.0;
    private static final double LEAP_SLIDE_DISTANCE = 2.5;

    /** The synced pose the looping animation follows. */
    private static final byte POSE_NORMAL = 0, POSE_GUARD = 1, POSE_DAZED = 2, POSE_SPRAY = 3, POSE_AIR = 4, POSE_BURIED = 5;
    private static final EntityDataAccessor<Byte> POSE = SynchedEntityData.defineId(Thornreaper.class, EntityDataSerializers.BYTE);
    /** Invisible (its invisible ambush): the renderer draws nothing but a shimmer. */
    private static final EntityDataAccessor<Boolean> VEILED = SynchedEntityData.defineId(Thornreaper.class, EntityDataSerializers.BOOLEAN);

    private enum Act { IDLE, AMBUSH, SLASH, CHASE, STAGGER, SMASH, SPRAY_START, SPRAY, SPRAY_END, LEAP_START, LEAP_AIR, LEAP_SPIN,
        LEAP_END, VEILED, DIG, BURIED, RISE, PULLED, DAZED }

    /** The attack each phase unlocks (phase 0 starts with ambush, slash and guard). */
    private enum Attack { SLASH, VEIL, SPRAY, LEAP, BURROW }

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent bossBar = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.NOTCHED_10);

    private Act act = Act.IDLE;
    private int actTicks;
    /** Phase transitions so far (0 to 4). */
    private int phase;
    /** The attack of the phase just reached, used first. */
    @Nullable
    private Attack phaseOpener;
    private boolean veilUsed;
    private int slashCount, slashCooldown, sprayCooldown, leapCooldown, burrowCooldown;
    /** Length of the stagger or daze in hand, in ticks. */
    private int staggerLength;
    /** Where the strike in hand lands, and where the leap took off and lands. */
    private Vec3 strikeAt = Vec3.ZERO, leapFrom = Vec3.ZERO, leapTo = Vec3.ZERO, leapDir = Vec3.ZERO;
    private float aimYaw, aimPitch;
    private float needleCarry;
    /** Ticks without progress while it chases; it smashes through once this reaches stuckSeconds. */
    private int stuckTicks;
    /** Ticks its target has spent underneath it, out of reach (for example under a platform it was lured onto). */
    private int underTicks;
    /** Ticks before it may haul itself up onto another ledge. */
    private int climbCooldown;
    /** Whether the current smash breaks the floor under it instead of the way ahead. */
    private boolean smashDown;
    private Vec3 lastProgressPos = Vec3.ZERO;
    private int unseenTicks;
    /** Buried: the burrow's centre block and the surface height it went under from. */
    @Nullable
    private BlockPos burrow;
    private double surfaceY;
    @Nullable
    private BlockPos hidingTree;
    /** The ground block the burrow's centre block replaced: put back when it comes out. */
    private BlockState burrowGround = Blocks.DIRT.defaultBlockState();

    /** Extra hitboxes past the main one: the raised head, and the long abdomen behind. */
    private final ThornreaperPart head = new ThornreaperPart(this, 3.0f, 5.0f);
    private final ThornreaperPart tailNear = new ThornreaperPart(this, 2.6f, 2.6f);
    private final ThornreaperPart tailEnd = new ThornreaperPart(this, 2.4f, 2.6f);
    private final ThornreaperPart[] parts = {head, tailNear, tailEnd};

    public Thornreaper(EntityType<? extends Thornreaper> type, Level level) {
        super(type, level);
        this.xpReward = 250;
        setPersistenceRequired();
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public PartEntity<?>[] getParts() {
        return parts;
    }

    @Override
    public void setId(int id) {
        super.setId(id);
        for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    /** Keeps the parts on the head and abdomen: the head 2.9 blocks ahead and 5 up, the abdomen 3 and 5 blocks behind. */
    private void placeParts() {
        Vec3 f = forward();
        placePart(head, f.scale(2.9), 5.0);
        placePart(tailNear, f.scale(-3.0), 2.0);
        placePart(tailEnd, f.scale(-5.0), 2.0);
    }

    private void placePart(ThornreaperPart part, Vec3 offset, double up) {
        part.xo = part.getX();
        part.yo = part.getY();
        part.zo = part.getZ();
        part.xOld = part.xo;
        part.yOld = part.yo;
        part.zOld = part.zo;
        part.setPos(getX() + offset.x, getY() + up, getZ() + offset.z);
    }

    /** It turns its whole body itself (the head follows its prey on its own): no lagging body turn. */
    @Override
    protected BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                yBodyRot = getYRot();
            }
        };
    }

    @Override
    public int getMaxHeadYRot() {
        return 50;
    }

    @Override
    public int getMaxHeadXRot() {
        return 35;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 400)
                .add(Attributes.ARMOR, 12)
                .add(Attributes.ATTACK_DAMAGE, 14)
                .add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.FOLLOW_RANGE, 64)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.STEP_HEIGHT, 2.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(POSE, POSE_NORMAL);
        builder.define(VEILED, false);
    }

    public boolean isVeiled() {
        return entityData.get(VEILED);
    }

    public boolean isBuried() {
        return entityData.get(POSE) == POSE_BURIED;
    }

    private void pose(byte pose) {
        entityData.set(POSE, pose);
    }

    /** Buried, it has (next to) no hitbox: nothing to bump into or push. */
    @Override
    public EntityDimensions getDefaultDimensions(Pose pose) {
        return isBuried() ? EntityDimensions.fixed(0.2f, 0.2f) : super.getDefaultDimensions(pose);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (POSE.equals(key)) refreshDimensions();
    }

    /** Applies the [thornreaper] config. */
    private void applyStats() {
        AttributeInstance health = getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            float share = getMaxHealth() > 0 ? getHealth() / getMaxHealth() : 1f;
            health.setBaseValue(InfestationConfig.THORNREAPER_HEALTH.get());
            setHealth(Math.max(1f, share * getMaxHealth()));
        }
        setBase(Attributes.ARMOR, InfestationConfig.THORNREAPER_ARMOR.get());
        setBase(Attributes.ATTACK_DAMAGE, InfestationConfig.THORNREAPER_DAMAGE.get());
        setBase(Attributes.MOVEMENT_SPEED, InfestationConfig.THORNREAPER_SPEED.get());
        setBase(Attributes.FOLLOW_RANGE, InfestationConfig.THORNREAPER_FOLLOW_RANGE.get());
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

    // ------------------------------------------------------------------ phases

    /** Health at which the next stagger (phase transition) happens: 80%, 60%, 40%, 20%. */
    private float nextStaggerHealth() {
        return phase >= 4 ? -1f : getMaxHealth() * (0.8f - 0.2f * phase);
    }

    private static Attack phaseAttack(int phase) {
        return switch (phase) {
            case 1 -> Attack.VEIL;
            case 2 -> Attack.SPRAY;
            case 3 -> Attack.LEAP;
            default -> Attack.BURROW;
        };
    }

    private boolean unlocked(Attack attack) {
        return switch (attack) {
            case SLASH -> true;
            case VEIL -> phase >= 1;
            case SPRAY -> phase >= 2;
            case LEAP -> phase >= 3;
            case BURROW -> phase >= 4;
        };
    }

    private void resetCooldowns() {
        slashCount = 0;
        slashCooldown = sprayCooldown = leapCooldown = burrowCooldown = 0;
    }

    /** Takes 20% of its health: guard down, attacks stopped, cooldowns reset, next phase. */
    private void stagger() {
        endFlight();
        unveil();
        if (phase < 4) {
            phase++;
            phaseOpener = phaseAttack(phase);
            veilUsed = false;
        }
        resetCooldowns();
        staggerLength = Math.max(STAGGER_LENGTH + RECOVER_LENGTH, InfestationConfig.THORNREAPER_STAGGER_SECONDS.get() * 20);
        setAct(Act.STAGGER);
        pose(POSE_DAZED);
        triggerAnim("attack", "stagger");
        playSound(SoundEvents.RAVAGER_STUNNED, 2.0f, 0.6f);
        burst(ModParticles.ICHOR_DROP.get(), position().add(forward().scale(2)).add(0, 5, 0), 30, 1.0, 0.25);
        burst(ModParticles.LEAF_SHRED.get(), position().add(0, 4, 0), 30, 2.0, 0.2);
    }

    // ------------------------------------------------------------------ server tick

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        ServerLevel level = (ServerLevel) level();
        bossBar.setProgress(getHealth() / getMaxHealth());
        bossBar.setVisible(getTarget() != null || act != Act.IDLE && act != Act.BURIED);
        if (slashCooldown > 0) slashCooldown--;
        if (sprayCooldown > 0) sprayCooldown--;
        if (leapCooldown > 0) leapCooldown--;
        if (burrowCooldown > 0) burrowCooldown--;
        LivingEntity below = getTarget();
        underTicks = below != null && (act == Act.CHASE || act == Act.SLASH) && underneath(below) ? underTicks + 1 : 0;
        swim();
        clamber(level);
        if (act == Act.BURIED) buried(level);
        else if (act != Act.DIG && act != Act.STAGGER && act != Act.DAZED && act != Act.PULLED && tickCount % 10 == 0) trample();
        LivingEntity t = getTarget();
        if (t != null && switch (act) {
            case IDLE, CHASE, SLASH, AMBUSH, RISE, SPRAY_START, VEILED, LEAP_START, SMASH -> true;
            default -> false;
        }) getLookControl().setLookAt(t, 30f, 30f);
    }

    /**
     * Vanilla water movement barely shifts something its size, so while it swims it strokes toward the next point of its
     * path (or straight at its target) on top of the usual drift.
     */
    private void swim() {
        if (!isInWater() || isBuried()) return;
        Vec3 goal = null;
        net.minecraft.world.level.pathfinder.Path path = getNavigation().getPath();
        if (path != null && !path.isDone()) goal = Vec3.atBottomCenterOf(path.getNextNodePos());
        else if (getTarget() != null && getTarget().isAlive() && (act == Act.CHASE || act == Act.SLASH)) goal = getTarget().position();
        if (goal == null) return;
        Vec3 to = new Vec3(goal.x - getX(), 0, goal.z - getZ());
        if (to.lengthSqr() < 0.25) return;
        Vec3 stroke = to.normalize().scale(SWIM_STROKE);
        setDeltaMovement(getDeltaMovement().add(stroke.x, 0, stroke.z));
        if (act == Act.CHASE || act == Act.IDLE) face(goal, 10f);
    }

    /**
     * Step height only works on solid ground, so out of water, ice holes and pits it can't step up onto the edge. When it
     * runs into a wall (in water or on the ground) on the way to its prey, it jumps up onto the top of it, however high
     * (up to {@link #CLIMB_HEIGHT}). Anything breakable in the way above it (a roof over the pit) is smashed first.
     */
    private void clamber(ServerLevel level) {
        if (climbCooldown > 0) climbCooldown--;
        if (climbCooldown > 0 || !horizontalCollision || isBuried() || !(isInWater() || onGround())) return;
        if (act != Act.CHASE && act != Act.IDLE && act != Act.SLASH && act != Act.VEILED) return;
        Vec3 goal = null;
        net.minecraft.world.level.pathfinder.Path path = getNavigation().getPath();
        if (path != null && !path.isDone()) goal = Vec3.atBottomCenterOf(path.getNextNodePos());
        else if (getTarget() != null && getTarget().isAlive()) goal = getTarget().position();
        if (goal == null) return;
        LivingEntity prey = getTarget();
        double aim = Math.max(goal.y, prey != null && prey.isAlive() ? prey.getY() : goal.y);
        if (aim < getY() + 1.0) return;                      // only climb when it has to go up, never just because of a wall
        Vec3 dir = new Vec3(goal.x - getX(), 0, goal.z - getZ());
        if (dir.lengthSqr() < 0.25) return;
        dir = dir.normalize();
        // the ledge: the first free block above a solid one, just past its front edge
        Vec3 ahead = position().add(dir.scale(getBbWidth() / 2 + 0.6));
        int feet = Mth.floor(getY() + 0.01);
        int ledge = -1;
        for (int k = 1; k <= CLIMB_HEIGHT; k++) {
            BlockPos below = BlockPos.containing(ahead.x, feet + k - 1, ahead.z);
            BlockPos at = below.above();
            if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()
                    && level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
                ledge = k;
                break;
            }
        }
        if (ledge < 0 || feet + ledge > aim + 3) return;      // no further up than where it is going
        // clear the way up: its own footprint from its head to a body height above the ledge
        AABB shaft = new AABB(getX() - getBbWidth() / 2, getY() + getBbHeight(), getZ() - getBbWidth() / 2,
                getX() + getBbWidth() / 2, feet + ledge + getBbHeight() + 1, getZ() + getBbWidth() / 2).inflate(0.4, 0, 0.4);
        if (!level.noCollision(this, shaft)) {
            clearBox(level, shaft);
            if (!level.noCollision(this, shaft)) return;     // unbreakable (or no griefing): leave it to the smash
            playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.5f, 0.8f);
        }
        double rise = ledge + 0.6 - (getY() - feet);
        setDeltaMovement(dir.x * 0.25, jumpSpeed(Math.max(rise, 0.5)), dir.z * 0.25);
        hasImpulse = true;
        climbCooldown = 15;
        face(goal, 30f);
        burst(ModParticles.BARK_CHIP.get(), ahead.add(0, ledge, 0), 12, 0.8, 0.2);
    }

    /** The upward speed that carries it {@code height} blocks up, with vanilla gravity (0.08) and air drag (0.98). */
    private static double jumpSpeed(double height) {
        double v = 0.42;
        while (v < 6.0) {
            double y = 0, s = v;
            while (s > 0) {
                y += s;
                s = (s - 0.08) * 0.98;
            }
            if (y >= height) return v;
            v += 0.02;
        }
        return v;
    }

    /** Walking into or over something hurts it and shoves it out from under the boss. */
    private void trample() {
        Vec3 moved = getDeltaMovement();
        if (moved.x * moved.x + moved.z * moved.z < 0.0004 && getNavigation().isDone()) return;
        float damage = damage(InfestationConfig.THORNREAPER_TRAMPLE_MULTIPLIER.get());
        double knock = InfestationConfig.THORNREAPER_TRAMPLE_KNOCKBACK.get();
        hitAll(getBoundingBox().inflate(0.4, 0.2, 0.4), damage, e -> {
            Vec3 away = new Vec3(e.getX() - getX(), 0, e.getZ() - getZ());
            if (away.lengthSqr() < 1.0E-4) away = forward();
            e.knockback(knock, -away.x, -away.z);
            e.hurtMarked = true;
        });
    }

    @Override
    public void aiStep() {
        super.aiStep();
        placeParts();
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide && isVeiled() && random.nextInt(3) == 0) {
            level().addParticle(ModParticles.VEIL_SHIMMER.get(), getRandomX(1.5), getY() + random.nextDouble() * 7, getRandomZ(1.5), 0, 0.02, 0);
        }
    }

    private void setAct(Act act) {
        this.act = act;
        this.actTicks = 0;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new BossGoal());
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
    }

    /** Everything it does, as one state machine. */
    private final class BossGoal extends Goal {
        BossGoal() {
            // No JUMP flag: the FloatGoal holds JUMP while it swims, and sharing it would switch this whole goal off in water.
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return true;
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            actTicks++;
            ServerLevel level = (ServerLevel) level();
            switch (act) {
                case IDLE -> idle(level);
                case AMBUSH -> ambush(level);
                case SLASH -> slash(level);
                case CHASE -> chase(level);
                case STAGGER -> staggered();
                case DAZED -> dazed();
                case SMASH -> smash(level);
                case SPRAY_START -> sprayStart();
                case SPRAY -> spray(level);
                case SPRAY_END -> { if (actTicks >= SPRAY_END) setAct(Act.CHASE); }
                case LEAP_START -> leapStart();
                case LEAP_AIR -> leapAir(level);
                case LEAP_SPIN -> leapSpin(level);
                case LEAP_END -> { if (actTicks >= LEAP_END) setAct(Act.CHASE); }
                case VEILED -> veiled();
                case DIG -> dig(level);
                case BURIED -> {}
                case RISE -> rise(level);
                case PULLED -> pulled();
            }
        }
    }

    // ------------------------------------------------------------------ waiting

    private void idle(ServerLevel level) {
        pose(POSE_NORMAL);
        LivingEntity t = getTarget();
        if (t != null && t.isAlive() && canAttack(t)) {
            engage(t);
            return;
        }
        if ((tickCount + getId()) % 5 == 0) {
            Player prey = nearestPrey(level, position(), InfestationConfig.THORNREAPER_AMBUSH_RANGE.get());
            if (prey != null) {
                setTarget(prey);
                startAmbush(prey);
                return;
            }
        }
        // Waiting for prey: perfectly still, behind a tree if one is near.
        if (actTicks % 200 == 100) hidingTree = findTree(level);
        if (hidingTree != null && distanceToSqr(Vec3.atBottomCenterOf(hidingTree)) > 4.5 * 4.5) {
            if (getNavigation().isDone()) getNavigation().moveTo(hidingTree.getX() + 0.5, hidingTree.getY(), hidingTree.getZ() + 0.5, 0.5);
        } else {
            getNavigation().stop();
        }
    }

    @Nullable
    private BlockPos findTree(ServerLevel level) {
        BlockPos here = blockPosition(), best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(here.offset(-16, -3, -16), here.offset(16, 4, 16))) {
            if (!level.getBlockState(p).is(BlockTags.LOGS) || !level.getBlockState(p.below()).isSolid()) continue;
            double d = p.distSqr(here);
            if (d < bestD) {
                bestD = d;
                best = p.immutable();
            }
        }
        return best;
    }

    @Nullable
    private Player nearestPrey(ServerLevel level, Vec3 from, double range) {
        Vec3 eye = from.add(0, 4, 0);
        return level.getNearestPlayer(from.x, from.y, from.z, range,
                e -> e instanceof Player p && HiveMobs.isIntruder(p) && canAttack(p) && clearLine(eye, p.getEyePosition()));
    }

    private boolean clearLine(Vec3 from, Vec3 to) {
        return level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
    }

    /** Someone it wants to fight: close enough, it ambushes; otherwise it chases. */
    private void engage(LivingEntity t) {
        if (distanceTo(t) <= InfestationConfig.THORNREAPER_AMBUSH_RANGE.get() + 4) startAmbush(t);
        else setAct(Act.CHASE);
    }

    // ------------------------------------------------------------------ ambush

    private void startAmbush(LivingEntity t) {
        unveil();
        getNavigation().stop();
        strikeAt = t.position();
        setAct(Act.AMBUSH);
        pose(POSE_NORMAL);
        triggerAnim("attack", "ambush");
        playSound(SoundEvents.RAVAGER_ROAR, 2.5f, 1.4f);
    }

    private void ambush(ServerLevel level) {
        LivingEntity t = getTarget();
        if (actTicks <= AMBUSH_LOCK && t != null) {
            strikeAt = t.position();
            face(strikeAt, 30f);
        }
        if (actTicks == AMBUSH_LAUNCH - 1) burst(ModParticles.LEAF_SHRED.get(), position().add(0, 4, 0), 40, 2.0, 0.25);
        if (actTicks >= AMBUSH_LAUNCH && actTicks < AMBUSH_HIT) {
            lunge(strikeAt, AMBUSH_HIT - actTicks);
            if (actTicks >= AMBUSH_HIT - 2) chopTrail(level);
        }
        if (actTicks == AMBUSH_HIT) {
            setNoGravity(false);
            strike(level, strikeAt);
        }
        if (actTicks >= AMBUSH_LENGTH) startSlashes();
    }

    /** Moves (with collision) so that its scythes land on {@code spot}, over {@code ticksLeft} ticks. */
    private void lunge(Vec3 spot, int ticksLeft) {
        setNoGravity(true);
        Vec3 flat = new Vec3(spot.x - getX(), 0, spot.z - getZ());
        double len = flat.length();
        if (len > STRIKE_REACH + 0.2 && ticksLeft > 0) {
            Vec3 step = flat.scale((len - STRIKE_REACH) / len / ticksLeft);
            move(MoverType.SELF, step.add(0, (spot.y - getY()) / ticksLeft, 0));
        }
        setDeltaMovement(Vec3.ZERO);
        face(spot, 30f);
    }

    /** The ambush chop: a 9x9 area on the spot, Slowness IV and Poison II. */
    private void strike(ServerLevel level, Vec3 spot) {
        float damage = damage(InfestationConfig.THORNREAPER_AMBUSH_MULTIPLIER.get());
        int seconds = InfestationConfig.THORNREAPER_AMBUSH_EFFECT_SECONDS.get();
        AABB area = new AABB(spot.x - 4.5, spot.y - 1.5, spot.z - 4.5, spot.x + 4.5, spot.y + 4, spot.z + 4.5);
        hitAll(area, damage, t -> {
            if (seconds > 0) {
                t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, seconds * 20, 3), this);
                t.addEffect(new MobEffectInstance(MobEffects.POISON, seconds * 20, 1), this);
            }
        });
        playSound(SoundEvents.ANVIL_LAND, 1.5f, 0.5f);
        playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.0f, 1.4f);
        dustRing(level, spot, 4.5, 36);
        burst(ModParticles.BARK_CHIP.get(), spot.add(0, 0.3, 0), 40, 2.0, 0.35);
        burst(ModParticles.VENOM_MIST.get(), spot.add(0, 1, 0), 20, 2.5, 0.05);
    }

    // ------------------------------------------------------------------ slash

    private void startSlashes() {
        slashCount = 0;
        LivingEntity t = getTarget();
        if (t != null && t.isAlive() && slashCooldown <= 0 && inSlashRange(t)) nextSlash();
        else setAct(Act.CHASE);
    }

    private void nextSlash() {
        setAct(Act.SLASH);
        pose(POSE_NORMAL);
        getNavigation().stop();
        triggerAnim("attack", slashCount % 2 == 0 ? "slash_right" : "slash_left");
        slashCount++;
    }

    private boolean inSlashRange(LivingEntity t) {
        return edgeDistance(t) <= SLASH_RANGE;
    }

    private void slash(ServerLevel level) {
        LivingEntity t = getTarget();
        if (actTicks < 9 && t != null) face(t.position(), 12f);
        boolean right = slashCount % 2 == 1;           // slashCount was raised when this slash started
        int lead = right ? 1 : -1;
        cutTrail(level, SLASH_HIT_1, lead);
        cutTrail(level, SLASH_HIT_2, -lead);
        if (actTicks == SLASH_HIT_1 || actTicks == SLASH_HIT_2) {
            float damage = damage(InfestationConfig.THORNREAPER_SLASH_MULTIPLIER.get());
            hitInFront(0, 7.5, 3.5, damage);
            Vec3 floor = local(actTicks == SLASH_HIT_1 ? -lead * 2.5 : lead * 2.5, 0.2, 6);
            burst(ModParticles.BARK_CHIP.get(), floor, 16, 0.6, 0.3);
            playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.0f, 0.5f);
        }
        if (actTicks >= SLASH_LENGTH) {
            if (t != null && t.isAlive() && inSlashRange(t) && underTicks < UNDER_SMASH_TICKS
                    && slashCount < InfestationConfig.THORNREAPER_SLASH_COMBO.get()) {
                nextSlash();
            } else {
                slashCooldown = InfestationConfig.THORNREAPER_SLASH_COOLDOWN.get() * 20;
                setAct(Act.CHASE);
            }
        }
    }

    /** Wind slash along a cut that ends on the floor at tick {@code hit}: from high on one side down across to the other. */
    private void cutTrail(ServerLevel level, int hit, int side) {
        int from = hit - SLASH_CUT;
        if (actTicks < from || actTicks > hit) return;
        for (int k = 0; k < 3; k++) {
            double s = (actTicks - from + k / 3.0) / SLASH_CUT;
            Vec3 p = local(side * 3.2 * Math.cos(Math.PI * s), 8.0 - 7.8 * Math.pow(s, 1.2), 3.0 + 3.0 * s);
            level.sendParticles(ModParticles.WIND_SLASH.get(), p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0);
        }
    }

    /** Wind slash on both scythes as they chop straight down in front. */
    private void chopTrail(ServerLevel level) {
        for (int side = -1; side <= 1; side += 2) {
            for (int k = 0; k < 4; k++) {
                double h = random.nextDouble();
                Vec3 p = local(side * 2.0, 1 + 8 * h, STRIKE_REACH - 1 + 2 * (1 - h));
                level.sendParticles(ModParticles.WIND_SLASH.get(), p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0);
            }
        }
    }

    // ------------------------------------------------------------------ chase, guard, attack choice

    private void chase(ServerLevel level) {
        LivingEntity t = getTarget();
        if (!keepTarget(t)) {
            setTarget(null);
            getNavigation().stop();
            setAct(Act.IDLE);
            return;
        }
        if (underTicks >= UNDER_SMASH_TICKS) {
            startSmash(t, true);
            return;
        }
        Attack pick = chooseAttack(t);
        if (pick != null) {
            start(pick, t);
            return;
        }
        // Nothing to use: walk after it behind a high guard.
        pose(POSE_GUARD);
        getLookControl().setLookAt(t, 20f, 20f);
        if (inSlashRange(t)) {
            getNavigation().stop();
            face(t.position(), 8f);
            stuckTicks = 0;
            return;
        }
        double speed = 0.5;
        if (getNavigation().isDone() || actTicks % 10 == 0) {
            if (!getNavigation().moveTo(t, speed)) stuckTicks += 10;
        }
        trackStuck(level, t);
    }

    /** Whether it keeps chasing: before phase 1 it gives up on a player who gets away; after, only once out of sight. */
    private boolean keepTarget(@Nullable LivingEntity t) {
        if (t == null || !t.isAlive() || !canAttack(t) || t instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
        double d = distanceTo(t);
        if (phase == 0) return d <= InfestationConfig.THORNREAPER_GIVE_UP_DISTANCE.get();
        unseenTicks = getSensing().hasLineOfSight(t) ? 0 : unseenTicks + 1;
        return d <= InfestationConfig.THORNREAPER_FOLLOW_RANGE.get() || unseenTicks < 100;
    }

    /** From phase 1 on, stuck while chasing for stuckSeconds: smash through. */
    private void trackStuck(ServerLevel level, LivingEntity t) {
        if (phase < 1) return;
        if (actTicks % 20 == 0) {
            if (position().distanceToSqr(lastProgressPos) < 0.5 * 0.5) stuckTicks += 20;
            else stuckTicks = 0;
            lastProgressPos = position();
        }
        if (stuckTicks >= InfestationConfig.THORNREAPER_STUCK_SECONDS.get() * 20) {
            stuckTicks = InfestationConfig.THORNREAPER_STUCK_SECONDS.get() * 20 - 20; // still stuck after the smash: again soon
            startSmash(t, false);
        }
    }

    private void startSmash(LivingEntity t, boolean down) {
        smashDown = down;
        underTicks = 0;
        if (!down) face(t.position(), 90f);
        setAct(Act.SMASH);
        pose(POSE_NORMAL);
        getNavigation().stop();
        triggerAnim("attack", "smash");
        playSound(SoundEvents.RAVAGER_ROAR, 2.5f, 0.8f);
    }

    /**
     * Its target is below its feet and close enough that it would be under it or right beside it: where neither the
     * trample nor the slash can reach, so it smashes the floor away instead.
     */
    private boolean underneath(LivingEntity t) {
        double drop = getY() - t.getBoundingBox().maxY;
        if (drop < 0.5 || drop > UNDER_SMASH_DEPTH) return false;
        double reach = getBbWidth() / 2 + 3.0;
        return sq(t.getX() - getX()) + sq(t.getZ() - getZ()) <= reach * reach;
    }

    /** Its next attack: the new phase's attack first, then a random one of everything unlocked that fits. */
    @Nullable
    private Attack chooseAttack(LivingEntity t) {
        if (phaseOpener != null && usable(phaseOpener, t)) {
            Attack a = phaseOpener;
            phaseOpener = null;
            return a;
        }
        List<Attack> options = new ArrayList<>();
        for (Attack a : Attack.values()) if (unlocked(a) && usable(a, t)) options.add(a);
        if (options.isEmpty()) return null;
        return options.get(random.nextInt(options.size()));
    }

    private boolean usable(Attack attack, LivingEntity t) {
        double d = distanceTo(t);
        return switch (attack) {
            case SLASH -> slashCooldown <= 0 && inSlashRange(t);
            case VEIL -> !veilUsed;
            case SPRAY -> sprayCooldown <= 0 && d >= 6 && d <= InfestationConfig.THORNREAPER_NEEDLE_RANGE.get() && getSensing().hasLineOfSight(t);
            case LEAP -> leapCooldown <= 0 && d >= 6 && d <= 24;
            case BURROW -> burrowCooldown <= 0 && onGround() && canBury();
        };
    }

    private void start(Attack attack, LivingEntity t) {
        getNavigation().stop();
        stuckTicks = 0;
        switch (attack) {
            case SLASH -> startSlashes();
            case VEIL -> {
                veilUsed = true;
                entityData.set(VEILED, true);
                setInvisible(true);
                setAct(Act.VEILED);
                pose(POSE_NORMAL);
                playSound(SoundEvents.ILLUSIONER_MIRROR_MOVE, 2.0f, 0.6f);
                burst(ModParticles.VEIL_SHIMMER.get(), position().add(0, 4, 0), 40, 2.5, 0.05);
            }
            case SPRAY -> {
                setAct(Act.SPRAY_START);
                pose(POSE_NORMAL);
                triggerAnim("attack", "spray_start");
                playSound(SoundEvents.RAVAGER_ROAR, 2.0f, 1.8f);
            }
            case LEAP -> {
                setAct(Act.LEAP_START);
                pose(POSE_NORMAL);
                triggerAnim("attack", "leap_start");
            }
            case BURROW -> {
                setAct(Act.DIG);
                pose(POSE_NORMAL);
                triggerAnim("attack", "burrow_dig");
            }
        }
    }

    // ------------------------------------------------------------------ stagger

    private void staggered() {
        getNavigation().stop();
        if (actTicks == staggerLength - RECOVER_LENGTH) {
            pose(POSE_NORMAL);
            triggerAnim("attack", "stagger_recover");
        }
        if (actTicks % 10 == 0) burst(ModParticles.ICHOR_DROP.get(), position().add(0, 3.5, 0), 2, 0.8, 0.02);
        if (actTicks >= staggerLength) setAct(Act.CHASE);
    }

    // ------------------------------------------------------------------ smash

    private void smash(ServerLevel level) {
        if (actTicks >= SMASH_HIT - 3 && actTicks < SMASH_HIT) chopTrail(level);
        if (actTicks == SMASH_HIT) clearHitbox(level);
        if (actTicks == SMASH_HIT && smashDown) {
            smashFloor(level);
        } else if (actTicks == SMASH_HIT) {
            Vec3 spot = local(0, 0, STRIKE_REACH);
            hitInFront(0, 7.5, 3.5, damage(InfestationConfig.THORNREAPER_SMASH_MULTIPLIER.get()));
            breakAhead(level);
            playSound(SoundEvents.GENERIC_EXPLODE.value(), 2.0f, 0.7f);
            dustRing(level, spot, 4.0, 32);
            dustRing(level, spot, 2.5, 20);
            burst(ModParticles.BARK_CHIP.get(), spot.add(0, 0.3, 0), 60, 2.5, 0.45);
            burst(ParticleTypes.LARGE_SMOKE, spot.add(0, 0.5, 0), 20, 2.5, 0.05);
        }
        if (actTicks >= SMASH_LENGTH) setAct(Act.CHASE);
    }

    /** The floor gives way under it: it breaks the blocks below its feet and crashes down on whatever hides there. */
    private void smashFloor(ServerLevel level) {
        double half = getBbWidth() / 2 + 3.0;
        AABB under = new AABB(getX() - half, getY() - UNDER_SMASH_DEPTH - 2, getZ() - half, getX() + half, getY() + 1, getZ() + half);
        hitAll(under, damage(InfestationConfig.THORNREAPER_SMASH_MULTIPLIER.get()), e -> {});
        if (EventHooks.canEntityGrief(level, this)) {
            double foot = getBbWidth() / 2 + 0.5;
            int top = Mth.floor(getY() - 0.01);
            for (int y = top; y > top - UNDER_SMASH_DEPTH; y--) {
                for (double dx = -foot; dx <= foot; dx += 0.5) {
                    for (double dz = -foot; dz <= foot; dz += 0.5) {
                        BlockPos pos = BlockPos.containing(getX() + dx, y + 0.5, getZ() + dz);
                        BlockState state = level.getBlockState(pos);
                        if (state.isAir() || state.getBlock() instanceof LiquidBlock || state.is(ModTags.HIVE_BLOCKS)) continue;
                        if (state.is(ModBlocks.THORNREAPER_BURROW.get())) continue;
                        float hardness = state.getDestroySpeed(level, pos);
                        if (hardness < 0 || hardness >= InfestationConfig.MAX_BREAKABLE_HARDNESS.get()) continue;
                        if (SableCompat.isVehicleBlock(level, pos)) HullDamage.hit(level, pos, damage(InfestationConfig.THORNREAPER_SMASH_MULTIPLIER.get()), this);
                        else level.destroyBlock(pos, true, this);
                    }
                }
            }
        }
        Vec3 spot = position();
        playSound(SoundEvents.GENERIC_EXPLODE.value(), 2.0f, 0.6f);
        dustRing(level, spot, 4.0, 32);
        burst(ModParticles.BARK_CHIP.get(), spot.add(0, 0.3, 0), 60, 2.5, 0.45);
        burst(ParticleTypes.LARGE_SMOKE, spot.add(0, 0.5, 0), 20, 2.5, 0.05);
    }

    /** Breaks (and drops) the blocks in front of it: a gap wide and tall enough for it to walk through. */
    private void breakAhead(ServerLevel level) {
        if (!EventHooks.canEntityGrief(level, this)) return;
        double half = getBbWidth() / 2 + 0.5;
        int height = Mth.ceil(getBbHeight()) + 1;
        for (double f = 0.5; f <= half + 4.0; f += 0.5) {
            for (double s = -half; s <= half; s += 0.5) {
                for (int y = 0; y < height; y++) {
                    Vec3 p = local(s, y + 0.5, f + getBbWidth() / 2);
                    BlockPos pos = BlockPos.containing(p);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir() || state.getBlock() instanceof LiquidBlock || state.is(ModTags.HIVE_BLOCKS)) continue;
                    if (state.is(ModBlocks.THORNREAPER_BURROW.get())) continue;
                    float hardness = state.getDestroySpeed(level, pos);
                    if (hardness < 0 || hardness >= InfestationConfig.MAX_BREAKABLE_HARDNESS.get()) continue;
                    if (SableCompat.isVehicleBlock(level, pos)) HullDamage.hit(level, pos, damage(InfestationConfig.THORNREAPER_SMASH_MULTIPLIER.get()), this);
                    else level.destroyBlock(pos, true, this);
                }
            }
        }
    }

    // ------------------------------------------------------------------ needle spray

    private void sprayStart() {
        LivingEntity t = getTarget();
        if (t != null) face(t.position(), 20f); // the aim tracks the player through the wind-up...
        if (actTicks >= SPRAY_START) {
            aimYaw = getYRot();                   // ...and locks when the firing starts
            Vec3 mouth = mouth();
            Vec3 to = t != null ? t.getEyePosition() : mouth.add(forward().scale(10));
            double flat = Math.sqrt(sq(to.x - mouth.x) + sq(to.z - mouth.z));
            aimPitch = (float) Mth.clamp(Math.toDegrees(Math.atan2(to.y - mouth.y, flat)), -45, 30);
            needleCarry = 0;
            setAct(Act.SPRAY);
            pose(POSE_SPRAY);
        }
    }

    private void spray(ServerLevel level) {
        setYRot(aimYaw);
        yBodyRot = yHeadRot = aimYaw;
        yRotO = aimYaw;
        getNavigation().stop();
        Vec3 mouth = mouth();
        needleCarry += InfestationConfig.THORNREAPER_NEEDLES_PER_SECOND.get() / 20f;
        float damage = damage(InfestationConfig.THORNREAPER_NEEDLE_MULTIPLIER.get());
        double speed = 3.0;
        int life = (int) Math.ceil(InfestationConfig.THORNREAPER_NEEDLE_RANGE.get() / speed);
        double spread = InfestationConfig.THORNREAPER_NEEDLE_SPREAD.get();
        while (needleCarry >= 1f) {
            needleCarry -= 1f;
            float yaw = aimYaw + (float) (random.nextGaussian() * spread * 0.5);
            float pitch = aimPitch + (float) (random.nextGaussian() * spread * 0.5);
            Vec3 dir = Vec3.directionFromRotation(-pitch, yaw);
            ThornNeedle needle = new ThornNeedle(level, this, damage, 60, life);
            needle.setPos(mouth.x, mouth.y, mouth.z);
            needle.setDeltaMovement(dir.scale(speed));
            level.addFreshEntity(needle);
        }
        if (actTicks % 2 == 0) {
            Vec3 d = Vec3.directionFromRotation(-aimPitch, aimYaw);
            level.sendParticles(ModParticles.VENOM_MIST.get(), mouth.x, mouth.y, mouth.z, 0, d.x, d.y, d.z, 0.3);
        }
        if (actTicks % 4 == 0) playSound(SoundEvents.ARROW_SHOOT, 1.2f, 1.6f + random.nextFloat() * 0.3f);
        if (actTicks >= SPRAY_FIRE) {
            sprayCooldown = InfestationConfig.THORNREAPER_SPRAY_COOLDOWN.get() * 20;
            setAct(Act.SPRAY_END);
            pose(POSE_NORMAL);
            triggerAnim("attack", "spray_end");
        }
    }

    /** Where its jaws are while it leans into the spray. */
    private Vec3 mouth() {
        return local(0, 4.6, 4.0);
    }

    // ------------------------------------------------------------------ leap slash

    private void leapStart() {
        LivingEntity t = getTarget();
        if (t != null && actTicks <= LEAP_TAKEOFF) face(t.position(), 15f);
        if (actTicks == LEAP_TAKEOFF) {
            leapFrom = position();
            leapTo = t != null ? t.position() : position().add(forward().scale(8));
            Vec3 flat = new Vec3(leapTo.x - leapFrom.x, 0, leapTo.z - leapFrom.z);
            leapDir = flat.lengthSqr() > 1e-4 ? flat.normalize() : forward();
            burst(ModParticles.LEAF_SHRED.get(), position().add(0, 4, 0), 30, 2.0, 0.25);
            burst(ParticleTypes.POOF, position().add(0, 0.3, 0), 20, 2.0, 0.05);
            playSound(SoundEvents.RAVAGER_ROAR, 2.5f, 1.2f);
            setAct(Act.LEAP_AIR);
            pose(POSE_AIR);
        }
    }

    private void leapAir(ServerLevel level) {
        double u = Math.min(1.0, actTicks / (double) LEAP_FLIGHT);
        double h = 3.0 + leapFrom.distanceTo(leapTo) * 0.15;
        Vec3 want = leapFrom.lerp(leapTo, u).add(0, h * 4 * u * (1 - u), 0);
        setNoGravity(true);
        move(MoverType.SELF, want.subtract(position()));
        setDeltaMovement(Vec3.ZERO);
        face(leapTo, 20f);
        if (actTicks >= LEAP_FLIGHT || (actTicks > 4 && onGround() && u > 0.5)) {
            setNoGravity(false);
            setAct(Act.LEAP_SPIN);
            pose(POSE_NORMAL);
            triggerAnim("attack", "leap_spin");
            playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.5f, 1.2f);
            dustRing(level, position(), 4.0, 32);
            burst(ModParticles.BARK_CHIP.get(), position().add(0, 0.3, 0), 30, 2.0, 0.35);
        }
    }

    private void leapSpin(ServerLevel level) {
        if (actTicks <= LEAP_SLIDE) {   // the leap's momentum carries it on, sliding and spinning
            double k = 1 - (actTicks - 0.5) / LEAP_SLIDE;
            move(MoverType.SELF, leapDir.scale(2 * LEAP_SLIDE_DISTANCE / LEAP_SLIDE * Math.max(0, k)));
        }
        if (actTicks % 2 == 0 && actTicks <= LEAP_SPIN) {
            float damage = damage(InfestationConfig.THORNREAPER_SPIN_MULTIPLIER.get());
            AABB area = getBoundingBox().inflate(SPIN_RADIUS - getBbWidth() / 2, 0.5, SPIN_RADIUS - getBbWidth() / 2);
            hitAll(area, damage, t -> {}, t -> t.distanceToSqr(getX(), t.getY(), getZ()) <= SPIN_RADIUS * SPIN_RADIUS);
            playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2f, 0.7f + random.nextFloat() * 0.3f);
        }
        double spin = actTicks * Math.PI * 2 * 5 / LEAP_SPIN;
        for (int side = 0; side < 2; side++) {
            double a = spin + side * Math.PI;
            Vec3 tip = position().add(Math.cos(a) * 5.5, 1.5, Math.sin(a) * 5.5);
            level.sendParticles(ModParticles.WIND_SLASH.get(), tip.x, tip.y, tip.z, 2, 0.2, 0.1, 0.2, 0);
        }
        double a = random.nextDouble() * Math.PI * 2;
        level.sendParticles(ParticleTypes.SMOKE, getX() + Math.cos(a) * 3, getY() + 0.2, getZ() + Math.sin(a) * 3, 3, 0.6, 0.1, 0.6, 0.04);
        if (actTicks >= LEAP_SPIN) {
            leapCooldown = InfestationConfig.THORNREAPER_LEAP_COOLDOWN.get() * 20;
            setAct(Act.LEAP_END);
            triggerAnim("attack", "leap_end");
        }
    }

    private void endFlight() {
        setNoGravity(false);
        noPhysics = false;
    }

    // ------------------------------------------------------------------ invisible ambush

    private void veiled() {
        LivingEntity t = getTarget();
        int max = InfestationConfig.THORNREAPER_INVISIBLE_SECONDS.get() * 20;
        if (t == null || !t.isAlive()) {
            unveil();
            setAct(Act.CHASE);
            return;
        }
        Vec3 look = t.getLookAngle();
        Vec3 back = new Vec3(look.x, 0, look.z);
        back = back.lengthSqr() > 1e-4 ? back.normalize() : forward().scale(-1);
        Vec3 spot = t.position().subtract(back.scale(2 + getBbWidth() / 2));
        if (getNavigation().isDone() || actTicks % 10 == 0) getNavigation().moveTo(spot.x, spot.y, spot.z, 1.2);
        boolean behind = distanceToSqr(spot.x, getY(), spot.z) < 1.5 * 1.5;
        if (behind || actTicks >= max) {
            if (behind) startAmbush(t);
            else {
                unveil();
                setAct(Act.CHASE);
            }
        }
    }

    private void unveil() {
        if (!isVeiled()) return;
        entityData.set(VEILED, false);
        setInvisible(false);
        burst(ModParticles.VEIL_SHIMMER.get(), position().add(0, 4, 0), 30, 2.5, 0.05);
    }

    // ------------------------------------------------------------------ defensive burrow

    /** It digs into the ground block under its centre: a plain solid block (no chest or machine), with open air above. */
    private boolean canBury() {
        BlockPos ground = blockPosition().below();
        BlockState here = level().getBlockState(blockPosition());
        BlockState floor = level().getBlockState(ground);
        if (!(here.isAir() || here.canBeReplaced()) || !here.getFluidState().isEmpty()) return false;
        if (!floor.isSolid() || level().getBlockEntity(ground) != null || floor.is(ModTags.HIVE_BLOCKS)) return false;
        float hardness = floor.getDestroySpeed(level(), ground);
        return hardness >= 0 && hardness < InfestationConfig.MAX_BREAKABLE_HARDNESS.get();
    }

    private void dig(ServerLevel level) {
        if (actTicks >= 7 && actTicks <= 31 && (actTicks - 7) % 5 == 0) {
            Vec3 spot = local((actTicks / 5) % 2 == 0 ? 2 : -2, 0.2, 4);
            burst(ModParticles.BARK_CHIP.get(), spot, 14, 0.6, 0.3);
            burst(ParticleTypes.SMOKE, spot, 4, 0.6, 0.02);
            playSound(SoundEvents.ROOTED_DIRT_BREAK, 1.5f, 0.6f);
        }
        if (actTicks > 18 && actTicks % 3 == 0) {
            burst(ModParticles.BARK_CHIP.get(), position().add(0, 0.3, 0), 6, 2.0, 0.3);
        }
        if (actTicks == DIG_UNDER) {
            if (!canBury()) {
                setAct(Act.CHASE);
                return;
            }
            burrow = blockPosition().below();
            surfaceY = getY();
            burrowGround = level.getBlockState(burrow);
            level.setBlock(burrow, ModBlocks.THORNREAPER_BURROW.get().defaultBlockState(), Block.UPDATE_ALL);
            dustRing(level, position(), 5.0, 40);
            noPhysics = true;
            setNoGravity(true);
            pose(POSE_BURIED);
            refreshDimensions();
            Vec3 c = Vec3.atBottomCenterOf(burrow);
            setPos(c.x, surfaceY - BURY_DEPTH, c.z);
            setDeltaMovement(Vec3.ZERO);
            setAct(Act.BURIED);
        }
    }

    private void buried(ServerLevel level) {
        getNavigation().stop();
        if (burrow == null || !level.getBlockState(burrow).is(ModBlocks.THORNREAPER_BURROW.get())) {
            pullOut(level);
            return;
        }
        Vec3 c = Vec3.atBottomCenterOf(burrow);
        setPos(c.x, surfaceY - BURY_DEPTH, c.z);   // stays put under its burrow
        setDeltaMovement(Vec3.ZERO);
        if (tickCount % 20 == 0 && getHealth() < getMaxHealth()) {
            heal((float) (getMaxHealth() * InfestationConfig.THORNREAPER_BURROW_HEAL.get()));
        }
        if (tickCount % 30 == 0) level.sendParticles(ParticleTypes.SMOKE, c.x, c.y + 1.1, c.z, 2, 0.3, 0.05, 0.3, 0.01);
        if ((tickCount + getId()) % 5 != 0 || actTicks < MIN_BURIED) return;
        // A player walking over (within ambush range) brings it out at them; fully healed, it comes out anyway.
        double range = InfestationConfig.THORNREAPER_AMBUSH_RANGE.get();
        Player prey = null;
        double best = Double.MAX_VALUE;
        for (Player p : level.players()) {
            if (!HiveMobs.isIntruder(p) || !canAttack(p) || Math.abs(p.getY() - surfaceY) > 6) continue;
            double d = sq(p.getX() - c.x) + sq(p.getZ() - c.z);
            if (d <= range * range && d < best) {
                best = d;
                prey = p;
            }
        }
        if (prey == null && getHealth() < getMaxHealth()) return;
        if (prey != null) setTarget(prey);
        surface(level);
        LivingEntity t = getTarget();
        strikeAt = t != null && t.isAlive() ? t.position() : local(0, 0, STRIKE_REACH + 2);
        setAct(Act.RISE);
        triggerAnim("attack", "burrow_ambush");
        playSound(SoundEvents.RAVAGER_ROAR, 2.5f, 1.0f);
    }

    /** Back up to the surface: the centre block goes, it is solid and hittable again. */
    private void surface(ServerLevel level) {
        Vec3 c = burrow != null ? Vec3.atBottomCenterOf(burrow).add(0, 1, 0) : position();
        if (burrow != null) {
            // The ground goes back the way it was, whether the centre block is still there or was broken.
            BlockState now = level.getBlockState(burrow);
            if (now.is(ModBlocks.THORNREAPER_BURROW.get()) || now.isAir()) level.setBlock(burrow, burrowGround, Block.UPDATE_ALL);
        }
        burrow = null;
        noPhysics = false;
        setNoGravity(false);
        pose(POSE_NORMAL);
        refreshDimensions();
        setPos(c.x, surfaceY, c.z);
        clearInside(level);
        burrowCooldown = InfestationConfig.THORNREAPER_BURROW_COOLDOWN.get() * 20;
        dustRing(level, c, 5.0, 40);
        burst(ModParticles.BARK_CHIP.get(), c.add(0, 0.5, 0), 60, 2.5, 0.5);
        burst(ParticleTypes.LARGE_SMOKE, c.add(0, 0.5, 0), 16, 2.5, 0.03);
    }

    /** Breaks out of anything built around or over it (blocks in its hitbox), like the smash. */
    private void clearInside(ServerLevel level) {
        clearBox(level, getBoundingBox());
    }

    /** Breaks every block inside its hitbox, head and abdomen parts included, but not the floor it stands on. */
    private void clearHitbox(ServerLevel level) {
        clearBox(level, getBoundingBox());
        for (ThornreaperPart part : parts) clearBox(level, part.getBoundingBox());
    }

    private void clearBox(ServerLevel level, AABB area) {
        if (!EventHooks.canEntityGrief(level, this)) return;
        AABB box = area.deflate(0.05);
        double floor = Math.max(box.minY, getY()) + 0.1;
        if (floor > box.maxY) return;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, floor, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.getBlock() instanceof LiquidBlock || state.is(ModTags.HIVE_BLOCKS)) continue;
            if (state.is(ModBlocks.THORNREAPER_BURROW.get())) continue;
            if (state.getCollisionShape(level, pos).isEmpty() && !state.isSolid()) continue;
            float hardness = state.getDestroySpeed(level, pos);
            if (hardness < 0 || hardness >= InfestationConfig.MAX_BREAKABLE_HARDNESS.get()) continue;
            if (SableCompat.isVehicleBlock(level, pos)) HullDamage.hit(level, pos, damage(InfestationConfig.THORNREAPER_SMASH_MULTIPLIER.get()), this);
            else level.destroyBlock(pos, true, this);
        }
    }

    private void rise(ServerLevel level) {
        LivingEntity t = getTarget();
        if (actTicks <= RISE_LOCK && t != null) {
            strikeAt = t.position();
            face(strikeAt, 40f);
        }
        if (actTicks == 9) burst(ModParticles.LEAF_SHRED.get(), position().add(0, 4, 0), 30, 2.0, 0.25);
        if (actTicks >= RISE_MOVE && actTicks < RISE_HIT) {
            lunge(strikeAt, RISE_HIT - actTicks);
            if (actTicks >= RISE_HIT - 2) chopTrail(level);
        }
        if (actTicks == RISE_HIT) {
            setNoGravity(false);
            strike(level, strikeAt);
        }
        if (actTicks >= RISE_LENGTH) startSlashes();
    }

    /** Its centre block was broken: it is dragged out of the ground, dazed, and takes extra damage for a while. */
    private void pullOut(ServerLevel level) {
        surface(level);
        resetCooldowns();
        burrowCooldown = InfestationConfig.THORNREAPER_BURROW_COOLDOWN.get() * 20;
        setAct(Act.PULLED);
        triggerAnim("attack", "burrow_pulled");
        playSound(SoundEvents.RAVAGER_STUNNED, 2.0f, 0.5f);
        burst(ModParticles.LEAF_SHRED.get(), position().add(0, 4, 0), 30, 2.0, 0.25);
        burst(ModParticles.ICHOR_DROP.get(), position().add(0, 4.5, 0), 20, 1.0, 0.25);
    }

    private void pulled() {
        if (actTicks >= PULLED_LENGTH) {
            staggerLength = Math.max(RECOVER_LENGTH + 10, InfestationConfig.THORNREAPER_STAGGER_SECONDS.get() * 20);
            setAct(Act.DAZED);
            pose(POSE_DAZED);
        }
    }

    private void dazed() {
        getNavigation().stop();
        if (actTicks == staggerLength - RECOVER_LENGTH) {
            pose(POSE_NORMAL);
            triggerAnim("attack", "stagger_recover");
        }
        if (actTicks >= staggerLength) setAct(Act.CHASE);
    }

    // ------------------------------------------------------------------ damage taken

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (isBuried() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        if (source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypeTags.IS_DROWNING)) return true;
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING)) return true; // it breaks out instead
        if (HiveMobs.isHiveHazard(source)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide) return super.hurt(source, amount);
        if (blocks(source)) {
            playSound(SoundEvents.SHIELD_BLOCK, 1.5f, 0.6f);
            Vec3 at = source.getSourcePosition();
            if (at != null && level() instanceof ServerLevel level) {
                Vec3 p = position().add(0, 5, 0).add(at.subtract(position()).normalize().scale(2.5));
                level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 8, 0.4, 0.4, 0.4, 0.2);
            }
            return false;
        }
        if (act == Act.DAZED || act == Act.PULLED) amount *= InfestationConfig.THORNREAPER_DAZED_DAMAGE.get().floatValue();
        boolean hurt = super.hurt(source, amount);
        if (!hurt || !isAlive()) return hurt;
        if (source.getEntity() instanceof LivingEntity attacker && attacker != this && canAttack(attacker)
                && !(attacker instanceof Player p && (p.isCreative() || p.isSpectator()))) {
            if (getTarget() == null) setTarget(attacker);
            if (act == Act.IDLE) engage(attacker);
        }
        if (act != Act.STAGGER && act != Act.PULLED && act != Act.DAZED && getHealth() <= nextStaggerHealth()) stagger();
        return hurt;
    }

    /**
     * Its high guard (while it walks after its prey) blocks hits from the front. Area hits (explosions), and hits from
     * behind or from above, get through.
     */
    private boolean blocks(DamageSource source) {
        if (act != Act.CHASE || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.IS_EXPLOSION)) return false;
        Vec3 from = source.getSourcePosition();
        if (from == null) return false;
        if (from.y > getY() + getBbHeight() + 1.5) return false;           // from above
        Vec3 d = new Vec3(from.x - getX(), 0, from.z - getZ());
        if (d.lengthSqr() < 1e-4) return false;
        return d.normalize().dot(forward()) > Math.cos(Math.toRadians(70));
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public void die(DamageSource source) {
        if (burrow != null && level().getBlockState(burrow).is(ModBlocks.THORNREAPER_BURROW.get())) level().setBlock(burrow, burrowGround, Block.UPDATE_ALL);
        super.die(source);
        if (!level().isClientSide) stopTriggeredAnim("attack", null);
        getNavigation().stop();
    }

    /** It plays its 3 s death collapse and lies still for a moment before it goes up in smoke. */
    @Override
    protected void tickDeath() {
        ++deathTime;
        if (deathTime >= DEATH_TICKS && !level().isClientSide && !isRemoved()) {
            level().broadcastEntityEvent(this, (byte) 60);
            remove(RemovalReason.KILLED);
        }
    }

    // ------------------------------------------------------------------ helpers

    private float damage(double multiplier) {
        return (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * multiplier);
    }

    private void hitAll(AABB area, float damage, Consumer<LivingEntity> onHit) {
        hitAll(area, damage, onHit, t -> true);
    }

    private void hitAll(AABB area, float damage, Consumer<LivingEntity> onHit, java.util.function.Predicate<LivingEntity> filter) {
        for (LivingEntity t : level().getEntitiesOfClass(LivingEntity.class, area,
                e -> e != this && e.isAlive() && canAttack(e) && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
            if (!filter.test(t)) continue;
            if (t.hurt(damageSources().mobAttack(this), damage)) {
                onHit.accept(t);
                setLastHurtMob(t);
            }
        }
    }

    /** Hits everything in a box in front of it: {@code near} to {@code far} blocks ahead of its front, up to {@code half} to each side. */
    private void hitInFront(double near, double far, double half, float damage) {
        Vec3 fwd = forward();
        double front = getBbWidth() / 2;
        AABB around = getBoundingBox().inflate(far + 1, 1, far + 1);
        hitAll(around, damage, t -> {}, t -> {
            Vec3 d = t.position().subtract(position());
            double along = d.x * fwd.x + d.z * fwd.z - front;
            double side = Math.abs(d.x * -fwd.z + d.z * fwd.x);
            return along >= near - t.getBbWidth() && along <= far && side <= half + t.getBbWidth() / 2
                    && t.getY() < getY() + getBbHeight() + 2 && t.getY() + t.getBbHeight() > getY() - 1;
        });
    }

    private double edgeDistance(LivingEntity t) {
        return Math.max(0, distanceTo(t) - (getBbWidth() + t.getBbWidth()) / 2);
    }

    private Vec3 forward() {
        double yaw = Math.toRadians(getYRot());
        return new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    /** A point in its own frame: {@code right} to its right, {@code up}, {@code ahead} in front of its centre. */
    private Vec3 local(double right, double up, double ahead) {
        Vec3 f = forward();
        Vec3 r = new Vec3(-f.z, 0, f.x);
        return position().add(f.scale(ahead)).add(r.scale(right)).add(0, up, 0);
    }

    private void face(Vec3 spot, float maxTurn) {
        if (Math.abs(spot.x - getX()) + Math.abs(spot.z - getZ()) < 0.05) return;
        float wanted = (float) (Mth.atan2(spot.z - getZ(), spot.x - getX()) * Mth.RAD_TO_DEG) - 90f;
        setYRot(Mth.approachDegrees(getYRot(), wanted, maxTurn));
        yBodyRot = getYRot();
    }

    private void burst(ParticleOptions particle, Vec3 at, int count, double spread, double speed) {
        if (level() instanceof ServerLevel level) level.sendParticles(particle, at.x, at.y, at.z, count, spread, spread * 0.5, spread, speed);
    }

    /** Dust rolling outward along the ground in a ring. */
    private void dustRing(ServerLevel level, Vec3 c, double radius, int count) {
        for (int i = 0; i < count; i++) {
            double a = Math.PI * 2 * i / count;
            double x = Math.cos(a), z = Math.sin(a);
            level.sendParticles(ModParticles.DUST_WAVE.get(), c.x + x * radius * 0.3, c.y + 0.3, c.z + z * radius * 0.3, 0, x, 0.02, z, radius * 0.12);
        }
    }

    private static double sq(double v) {
        return v * v;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(7, 4, 7);
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        // Other monsters are left alone, so they never have a reason to fight back.
        return !target.getType().is(ModTags.HIVE_MEMBERS) && !(target instanceof net.minecraft.world.entity.monster.Enemy)
                && super.canAttack(target);
    }

    @Override
    protected void doPush(Entity other) {
        if (HiveMobs.shouldPush(this, other)) super.doPush(other);
    }

    @Override
    public boolean isPushable() {
        return !isBuried() && super.isPushable();
    }

    @Override
    public boolean isPickable() {
        return !isBuried() && super.isPickable();
    }

    @Override
    public boolean canBeCollidedWith() {
        return !isBuried() && super.canBeCollidedWith();
    }

    @Override
    public boolean isInWall() {
        return !isBuried() && super.isInWall();
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void baseTick() {
        super.baseTick();
        HiveMobs.clearHiveFire(this);
    }

    // ------------------------------------------------------------------ boss bar

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        bossBar.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bossBar.removePlayer(player);
    }

    // ------------------------------------------------------------------ sounds

    @Override
    @Nullable
    protected SoundEvent getAmbientSound() {
        return act == Act.IDLE || isBuried() || isVeiled() ? null : SoundEvents.SPIDER_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SPIDER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.RAVAGER_DEATH;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        if (!isVeiled()) playSound(SoundEvents.RAVAGER_STEP, 0.6f, 1.2f);
    }

    @Override
    public float getVoicePitch() {
        return 0.4f + getRandom().nextFloat() * 0.1f;
    }

    @Override
    protected float getSoundVolume() {
        return 2.0f;
    }

    // ------------------------------------------------------------------ save

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Phase", phase);
        tag.putBoolean("VeilUsed", veilUsed);
        if (phaseOpener != null) tag.putString("PhaseOpener", phaseOpener.name());
        if (act == Act.BURIED && burrow != null) {
            tag.putLong("Burrow", burrow.asLong());
            tag.putDouble("SurfaceY", surfaceY);
            tag.put("BurrowGround", NbtUtils.writeBlockState(burrowGround));
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        phase = Mth.clamp(tag.getInt("Phase"), 0, 4);
        veilUsed = tag.getBoolean("VeilUsed");
        phaseOpener = null;
        if (tag.contains("PhaseOpener")) {
            try {
                phaseOpener = Attack.valueOf(tag.getString("PhaseOpener"));
            } catch (IllegalArgumentException ignored) {
            }
        }
        applyStats();
        if (tag.contains("Burrow")) {
            burrow = BlockPos.of(tag.getLong("Burrow"));
            surfaceY = tag.getDouble("SurfaceY");
            if (tag.contains("BurrowGround")) burrowGround = NbtUtils.readBlockState(level().holderLookup(Registries.BLOCK), tag.getCompound("BurrowGround"));
            noPhysics = true;
            setNoGravity(true);
            pose(POSE_BURIED);
            refreshDimensions();
            setAct(Act.BURIED);
        }
        if (hasCustomName()) bossBar.setName(getDisplayName());
    }

    @Override
    public void setCustomName(@Nullable net.minecraft.network.chat.Component name) {
        super.setCustomName(name);
        bossBar.setName(getDisplayName());
    }

    // ------------------------------------------------------------------ GeckoLib

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "movement", 4, state -> {
            if (isDeadOrDying()) {
                state.getController().setAnimationSpeed(1.0);
                return state.setAndContinue(DEATH);
            }
            boolean walking = HiveMobs.isWalking(state);
            // The walk cycles were keyed for the old default speed (0.32): play them faster or slower to match, so the feet don't slide.
            state.getController().setAnimationSpeed(walking
                    ? Mth.clamp(getAttributeValue(Attributes.MOVEMENT_SPEED) / WALK_ANIM_SPEED, 0.5, 3.0) : 1.0);
            return state.setAndContinue(switch (entityData.get(POSE)) {
                case POSE_GUARD -> walking ? GUARD_WALK : GUARD;
                case POSE_DAZED -> DAZED;
                case POSE_SPRAY -> SPRAY_LOOP;
                case POSE_AIR -> LEAP_AIR;
                case POSE_BURIED -> BURIED_LOOP;
                default -> walking ? WALK : IDLE;
            });
        }));
        AnimationController<Thornreaper> attack = new AnimationController<>(this, "attack", 2, state -> PlayState.STOP);
        for (String name : new String[]{"ambush", "slash_right", "slash_left", "stagger", "stagger_recover", "smash", "spray_start",
                "spray_end", "leap_start", "leap_spin", "leap_end", "burrow_dig", "burrow_ambush", "burrow_pulled"}) {
            attack.triggerableAnim(name, once(name));
        }
        controllers.add(attack);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
