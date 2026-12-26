package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.entity.behemoth.Behemoth;
import com.joyg63tk.jginfest.entity.behemoth.Down;
import com.joyg63tk.jginfest.entity.behemoth.Hitbox;
import com.joyg63tk.jginfest.entity.behemoth.PartSpec;
import com.joyg63tk.jginfest.entity.behemoth.Temper.Mood;
import com.joyg63tk.jginfest.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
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
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Gale Darter, a dragonfly crossed with a dragon: a Behemoth (roaming boss) that fights in the air, on foot and in
 * the water.
 * <p>
 * Where the player stands picks its attack: a horn charge from afar, a tail sweep for anyone behind it, a mandible snap
 * for anyone in its face. From the air it also hovers and spits a row of wind blasts. Every 20% of health it loses it falls into a stagger and unlocks more: the wing gust, the
 * snatch, taking to the water by itself (a breach and a fin wave), and at last its rage combo at all times.
 * <p>
 * Two broken wings ground it, a broken horn shortens its charge (which then no longer goes through shields), and a
 * broken tail fin halves its swimming speed and costs it the fin wave. Its amber belly takes double damage but only shows
 * while it hovers, rears up, lands from a breach or lies toppled. Tired, it lands to drink or eat. At 15% health it flees
 * to a roost, once, and sleeps.
 */
public class GaleDarter extends Behemoth {
    // ------------------------------------------------------------------ animations (gale_darter.animation.json)
    private static final String A = "animation.gale_darter.";
    private static final RawAnimation IDLE = loop("idle"), WALK = loop("walk"), FLY = loop("fly"), SWIM = loop("swim"), HOVER = loop("hover"),
            SNATCH = loop("snatch"), STUCK = loop("stuck"), DRINK = loop("drink"), SLEEP = loop("sleep"), DOWNED = loop("downed"), CHARGE = loop("charge"),
            BREACH = RawAnimation.begin().thenPlayAndHold(A + "breach"), DEATH = RawAnimation.begin().thenPlayAndHold(A + "death");

    private static RawAnimation loop(String name) {
        return RawAnimation.begin().thenLoop(A + name);
    }

    /** Animation lengths and key moments, in ticks. */
    private static final int ROAR_LENGTH = 36, TAKEOFF_LENGTH = 18, TAKEOFF_LIFT = 9, GET_UP_LENGTH = 20;
    private static final int CHARGE_READY = 20, CHARGE_LOCK = 16;
    private static final int GUST_FROM = 18, GUST_TO = 54, GUST_LENGTH = 66;
    /** Warning before the first wind blast, ticks between blasts, and the moment of each animation at which it leaves its mouth. */
    private static final int BLAST_READY = 20, BLAST_EVERY = 14, BLAST_SPIT = 6;
    private static final double BLAST_SPEED = 1.2, BLAST_RANGE = 44;
    private static final int SWEEP_FROM = 15, SWEEP_LENGTH = 38;
    private static final int SNAP_HIT = 12, SNAP_LENGTH = 24;
    private static final int WAVE_HIT = 23, WAVE_LENGTH = 40;
    private static final int CIRCLE_TICKS = 50, BREACH_CIRCLE = 40, BREACH_SINK = 20, BREACH_FLIGHT = 28, CARRY_TICKS = 40;
    /** Ticks from death to removal: the 3 s death animation, then two seconds lying still. */
    private static final int DEATH_TICKS = 100;
    /** Where the tail points on each tick of the sweep, in degrees from straight back to the side it curled to. */
    private static final double[] SWEEP_ANGLES = {53, 50, 39, 24, 9, -5, -13};

    /** Blocks a second its walk cycle was keyed for. */
    private static final double WALK_ANIM_SPEED = 1.3;
    /** Height over the ground it circles at, and hovers at (its tail hangs far down while it hovers). */
    private static final double CRUISE_HEIGHT = 8, HOVER_HEIGHT = 9;
    /** How far under the surface its feet are while it swims: only its fin and back show. */
    private static final double SWIM_DEPTH = 4;
    private static final double CHARGE_SPEED = 1.0, CHARGE_RANGE = 32, BROKEN_HORN_RANGE = 15, GROUND_CHARGE_SPEED = 0.6;
    private static final double GUST_RANGE = 16, WAVE_RANGE = 16, WAVE_SPEED = 0.7, BREACH_RANGE = 24, BREACH_RADIUS = 5;
    /** How far it looks for water, and for something to eat. */
    private static final int WATER_RANGE = 40, PREY_RANGE = 24;
    /** Ticks it fights on foot before it takes off again. */
    private static final int GROUND_TICKS = 120;
    private static final float FLEE_AT = 0.15f;
    /** A hit on the belly for this share of its health makes it let go of whoever it carries. */
    private static final float LET_GO_AT = 0.005f;

    // ------------------------------------------------------------------ parts

    private static final String HEAD = "head", TAIL = "tail", LEGS = "legs", HORN = "horn", TAIL_FIN = "tail_fin", BELLY = "belly",
            FORE_R = "wing_fore_r", FORE_L = "wing_fore_l", HIND_R = "wing_hind_r", HIND_L = "wing_hind_l";
    /** The parts whose bones the renderer hides once broken, with the bone of each (a broken wing keeps its stump). */
    public static final Map<String, String> BREAKABLE = Map.of(HORN, "horn", TAIL_FIN, "tail_fin", FORE_R, "wing_fore_tip_r",
            FORE_L, "wing_fore_tip_l", HIND_R, "wing_hind_tip_r", HIND_L, "wing_hind_tip_l");
    private static final int WING_REGROW = 1200;

    private static PartSpec wing(String name) {
        return PartSpec.of(name).breaksAt(0.06f).topplesAt(0.05f).regrowsAfter(WING_REGROW);
    }

    private static final List<PartSpec> PARTS = List.of(
            PartSpec.of(PartSpec.BODY).takes(0.5f, 0.5f).flinchesAt(0.08f),
            PartSpec.of(HEAD).flinchesAt(0.05f),
            PartSpec.of(TAIL).flinchesAt(0.06f),
            PartSpec.of(LEGS).topplesAt(0.07f),
            PartSpec.of(HORN).breaksAt(0.08f).takes(0.7f, 1f).flinchesAt(0.04f),
            PartSpec.of(TAIL_FIN).breaksAt(0.08f).flinchesAt(0.05f),
            PartSpec.of(BELLY).takes(2f, 2f).flinchesAt(0.1f),
            wing(FORE_R), wing(FORE_L), wing(HIND_R), wing(HIND_L));

    /** Standing on the ground with its wings folded back. {@link #hitboxPosition} moves them for its other poses. */
    private static final List<Hitbox> BOXES = List.of(
            new Hitbox(HEAD, 3f, 3f, 4.5, 1.6, 0), new Hitbox(HEAD, 1.8f, 2.4f, 2.4, 3.2, 0), new Hitbox(HORN, 1.4f, 1.9f, 5.7, 4.2, 0),
            new Hitbox(TAIL, 2.6f, 2.4f, -5.2, 3.3, 0), new Hitbox(TAIL, 2.6f, 2.2f, -9.0, 3.4, 0), new Hitbox(TAIL, 2.4f, 2.2f, -12.4, 2.6, 0),
            new Hitbox(TAIL_FIN, 2.6f, 6f, -15.4, 1.0, 0), new Hitbox(BELLY, 4.2f, 3.6f, 0.9, -0.2, 0),
            new Hitbox(LEGS, 1.6f, 3f, 2.2, 0, 2.6), new Hitbox(LEGS, 1.6f, 3f, 2.2, 0, -2.6),
            new Hitbox(LEGS, 1.8f, 3.4f, -3.0, 0, 2.4), new Hitbox(LEGS, 1.8f, 3.4f, -3.0, 0, -2.4),
            new Hitbox(FORE_R, 3.4f, 3f, -2.6, 6.8, 2.8), new Hitbox(FORE_R, 3.6f, 3f, -6.4, 8.6, 5.2),
            new Hitbox(FORE_L, 3.4f, 3f, -2.6, 6.8, -2.8), new Hitbox(FORE_L, 3.6f, 3f, -6.4, 8.6, -5.2),
            new Hitbox(HIND_R, 3.4f, 2.4f, -5.0, 5.7, 2.2), new Hitbox(HIND_R, 3.6f, 2.4f, -9.0, 6.6, 3.8),
            new Hitbox(HIND_L, 3.4f, 2.4f, -5.0, 5.7, -2.2), new Hitbox(HIND_L, 3.6f, 2.4f, -9.0, 6.6, -3.8));

    // ------------------------------------------------------------------ state

    /** Where it moves: on foot, flying, or swimming. Synced, like the pose, for the animations and hitboxes. */
    private static final byte LAND = 0, AIR = 1, WATER = 2;
    private static final byte POSE_NORMAL = 0, POSE_CHARGE = 1, POSE_STUCK = 2, POSE_HOVER = 3, POSE_SNATCH = 4, POSE_BREACH = 5, POSE_DRINK = 6,
            POSE_SLEEP = 7, POSE_GUST = 8;
    private static final EntityDataAccessor<Byte> MODE = SynchedEntityData.defineId(GaleDarter.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> POSE = SynchedEntityData.defineId(GaleDarter.class, EntityDataSerializers.BYTE);

    private enum Act { IDLE, ROAR, STALK, RECOVER, TAKEOFF, LANDING, CHARGE_READY, CHARGE, STUCK, SNATCH_CIRCLE, SNATCH_DIVE, SNATCH_CARRY, GUST, BLAST,
        SWEEP, SNAP, WAVE, BREACH_CIRCLE, BREACH_SINK, LEAP, TO_WATER, MEAL_GO, MEAL, FLEE, SLEEP }

    /** Its attacks, with the phase that unlocks each and the seconds it rests after. In the water it always has all it can do there. */
    public enum Attack {
        CHARGE(0, 4), SNAP(0, 2), SWEEP(0, 3), BLAST(0, 10), GUST(1, 12), SNATCH(2, 16), BREACH(0, 6), WAVE(0, 8);

        private final int phase, rest;

        Attack(int phase, int rest) {
            this.phase = phase;
            this.rest = rest;
        }
    }

    /** From this phase it takes to the water by itself; from the last one it always chains its combo. */
    private static final int WATER_PHASE = 3, COMBO_PHASE = 4;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private Act act = Act.IDLE;
    private int actTicks;
    /** Tick from which each attack may be used again. */
    private final Map<Attack, Integer> readyAt = new EnumMap<>(Attack.class);
    @Nullable
    private Attack phaseOpener;
    /** Ticks left before it may attack again, how long the pause in hand lasts, and how long it has been in this mode. */
    private int wait, recoverTicks, modeTicks;
    /** Attacks since it took off or went into the water: it does not stay up there forever. */
    private int modeAttacks;
    private int spin = 1;
    private int unseenTicks, stuckTicks;
    /** The attack in hand: where it is going, where from, and what it already hit. */
    private Vec3 goal = Vec3.ZERO, from = Vec3.ZERO, heading = Vec3.ZERO;
    private double range, travelled, approach;
    private final Set<Integer> hit = new HashSet<>();
    private int sweepSide = 1;
    /** The leap in hand was forced by a blast: it hits nobody, and lands stunned. */
    private boolean thrown;
    private boolean crashing;
    private double surface;
    /** The fin wave rolling outward, if one is. */
    private int waveTicks = -1;
    private Vec3 waveFrom = Vec3.ZERO;
    /** Where it sleeps: chosen when it flees. */
    @Nullable
    private BlockPos roost;
    private boolean fled;
    private boolean mealTried;
    @Nullable
    private BlockPos drinkAt;
    @Nullable
    private Animal prey;
    private int waterSearchAt;
    /** How fast it moves over the ground in blocks a tick, on the client, for the walk cycle. */
    private double walkSpeed;

    public GaleDarter(EntityType<? extends GaleDarter> type, Level level) {
        super(type, level, PARTS, BOXES);
        this.xpReward = 250;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 400)
                .add(Attributes.ARMOR, 4)
                .add(Attributes.ATTACK_DAMAGE, 14)
                .add(Attributes.MOVEMENT_SPEED, 0.28)
                .add(Attributes.FLYING_SPEED, 0.5)
                .add(Attributes.FOLLOW_RANGE, 96)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.STEP_HEIGHT, 2.0);
    }

    /** Applies the [gale_darter] config. */
    private void applyStats() {
        float share = getMaxHealth() > 0 ? getHealth() / getMaxHealth() : 1f;
        setBase(Attributes.MAX_HEALTH, InfestationConfig.GALE_DARTER_HEALTH.get());
        setHealth(Math.max(1f, share * getMaxHealth()));
        setBase(Attributes.ARMOR, InfestationConfig.GALE_DARTER_ARMOR.get());
        setBase(Attributes.ATTACK_DAMAGE, InfestationConfig.GALE_DARTER_DAMAGE.get());
        setBase(Attributes.MOVEMENT_SPEED, InfestationConfig.GALE_DARTER_SPEED.get());
        setBase(Attributes.FLYING_SPEED, InfestationConfig.GALE_DARTER_FLYING_SPEED.get());
        setBase(Attributes.FOLLOW_RANGE, InfestationConfig.GALE_DARTER_FOLLOW_RANGE.get());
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

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(MODE, LAND);
        builder.define(POSE, POSE_NORMAL);
    }

    private byte mode() {
        return entityData.get(MODE);
    }

    private void setMode(byte mode) {
        if (mode() != mode) {
            modeTicks = 0;
            modeAttacks = 0;
        }
        entityData.set(MODE, mode);
        setNoGravity(mode != LAND);
        getNavigation().stop();
    }

    private byte pose() {
        return entityData.get(POSE);
    }

    private void pose(byte pose) {
        entityData.set(POSE, pose);
    }

    public boolean isFlying() {
        return mode() == AIR;
    }

    public boolean isSwimmingDeep() {
        return mode() == WATER;
    }

    /** Whether it has someone in its claws (who can't just climb out of them). */
    public boolean isHolding() {
        return act == Act.SNATCH_CARRY && isAlive();
    }

    /** Whether its horn is stuck in a wall. */
    public boolean isStuck() {
        return pose() == POSE_STUCK;
    }

    public boolean isAsleep() {
        return pose() == POSE_SLEEP;
    }

    private int brokenWings() {
        int broken = 0;
        for (String wing : List.of(FORE_R, FORE_L, HIND_R, HIND_L)) if (isBroken(wing)) broken++;
        return broken;
    }

    /** One broken wing makes its flight wobble; two ground it until they recover. */
    public boolean canFly() {
        return brokenWings() < 2;
    }

    // ------------------------------------------------------------------ hitboxes

    private boolean wingsSpread() {
        return mode() == AIR || pose() == POSE_CHARGE || pose() == POSE_GUST || pose() == POSE_STUCK;
    }

    /** Whether its belly shows: it hovers, rears up in a gust, comes down from a breach, or lies toppled. */
    public boolean isBellyExposed() {
        if (down().compareTo(Down.TOPPLE) >= 0) return true;
        return pose() == POSE_HOVER || pose() == POSE_GUST || pose() == POSE_BREACH || pose() == POSE_SNATCH;
    }

    @Override
    protected boolean canHit(Hitbox box) {
        if (!super.canHit(box)) return false;
        return switch (box.part()) {
            case BELLY -> isBellyExposed();
            case LEGS -> mode() == LAND;
            case HORN, TAIL_FIN, FORE_R, FORE_L, HIND_R, HIND_L -> !isBroken(box.part());
            default -> true;
        };
    }

    @Override
    protected Vec3 hitboxPosition(Hitbox box) {
        double f = box.forward(), u = box.up(), r = box.right();
        boolean wing = box.part().startsWith("wing_");
        if (down().compareTo(Down.TOPPLE) >= 0) {
            // on its side: the wings come within reach of a sword
            if (wing) {
                u = 1.0;
                f *= 0.8;
                r = Math.signum(r) * 3.6;
            } else if (!box.part().equals(LEGS)) {
                u = Math.max(0, u - 0.8);
            }
        } else if (wing && wingsSpread()) {
            boolean outer = f < -6 && box.part().startsWith("wing_fore") || f < -8;
            boolean fore = box.part().startsWith("wing_fore");
            f = fore ? 0.6 : outer ? -4.5 : -2.6;
            u = fore ? 6.0 : 5.0;
            r = Math.signum(r) * (outer ? 9.5 : 5.0);
        } else if (pose() == POSE_HOVER) {
            // reared up in the air: head high, tail hanging
            switch (box.part()) {
                case HEAD -> u += 1.7;
                case HORN -> u += 0.9;
                case TAIL -> {
                    u = 5.4 + f * 0.8;
                    f *= 0.86;
                }
                case TAIL_FIN -> {
                    u = -8.0;
                    f = -12.8;
                }
                default -> {
                }
            }
        } else if (pose() == POSE_GUST) {
            if (box.part().equals(HEAD) || box.part().equals(HORN)) {
                u += 2.4;
                f -= 1.0;
            }
        }
        if (mode() == WATER || pose() == POSE_SLEEP) u -= 1.7;
        Vec3 ahead = Vec3.directionFromRotation(0, yBodyRot);
        return position().add(ahead.x * f - ahead.z * r, u, ahead.z * f + ahead.x * r);
    }

    @Override
    protected Vec3 mouthPosition() {
        return local(0, mode() == WATER ? 0.8 : 2.4, 6.4);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(17, 9, 17);
    }

    @Override
    public int getMaxHeadYRot() {
        return 45;
    }

    @Override
    public int getMaxHeadXRot() {
        return 35;
    }

    // ------------------------------------------------------------------ movement

    /** In the air and in the water it goes exactly where it steers, with no drag or gravity. */
    @Override
    public void travel(Vec3 input) {
        if (mode() == LAND) {
            super.travel(input);
        } else if (isControlledByLocalInstance()) {
            move(MoverType.SELF, getDeltaMovement());
            calculateEntityAnimation(true);
        }
    }

    @Override
    public boolean isPushedByFluid(net.neoforged.neoforge.fluids.FluidType type) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean onClimbable() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            double dx = getX() - xo, dz = getZ() - zo;
            walkSpeed += (Math.sqrt(dx * dx + dz * dz) - walkSpeed) * 0.3;
        }
    }

    /** Blends its velocity towards {@code want}, by at most {@code push} a tick. */
    private void steer(Vec3 want, double push) {
        Vec3 change = want.subtract(getDeltaMovement());
        double length = change.length();
        setDeltaMovement(length <= push ? want : getDeltaMovement().add(change.scale(push / length)));
    }

    private double flyingSpeed() {
        return getAttributeValue(Attributes.FLYING_SPEED) * (brokenWings() > 0 ? 0.8 : 1);
    }

    /** Flies towards a point, over anything in the way, tearing through leaves. */
    private void flyTo(Vec3 to, double speed) {
        Vec3 way = to.subtract(position());
        double distance = way.length();
        Vec3 want = distance < 1.0E-3 ? Vec3.ZERO : way.scale(Math.min(speed, distance * 0.25) / distance);
        if (horizontalCollision && !verticalCollision) want = new Vec3(want.x * 0.5, 0.35, want.z * 0.5);
        if (brokenWings() > 0) {
            Vec3 f = forward();
            double sway = Math.sin(tickCount * 0.31) * 0.12;
            want = want.add(-f.z * sway, Math.sin(tickCount * 0.47) * 0.1, f.x * sway);
        }
        steer(want, 0.06);
        if (tickCount % 4 == 0) tearLeaves();
    }

    private void tearLeaves() {
        if (!EventHooks.canEntityGrief(level(), this)) return;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(getBoundingBox().inflate(0.8).getMinPosition()),
                BlockPos.containing(getBoundingBox().inflate(0.8).getMaxPosition()))) {
            if (level().getBlockState(pos).is(BlockTags.LEAVES)) level().destroyBlock(pos.immutable(), false, this);
        }
    }

    /** Circles a point, always at the given height, and faces it (dragonflies strafe) or the way it goes. */
    private void orbit(Vec3 centre, double radius, double height, double speed, boolean faceCentre) {
        Vec3 out = new Vec3(getX() - centre.x, 0, getZ() - centre.z);
        if (out.lengthSqr() < 0.01) out = forward().scale(-1);
        out = out.normalize();
        Vec3 along = new Vec3(-out.z * spin, 0, out.x * spin);
        Vec3 to = centre.add(out.scale(radius)).add(along.scale(6));
        flyTo(new Vec3(to.x, height, to.z), speed);
        if (horizontalCollision && actTicks % 20 == 0) spin = -spin;
        face(faceCentre ? centre : position().add(getDeltaMovement().scale(20)), 7f);
    }

    /** Height it should fly at to be {@code above} over both the ground under it and its target. */
    private double altitude(@Nullable LivingEntity t, double above) {
        double ground = floorBelow(position());
        return Math.max(Double.isNaN(ground) ? getY() - above : ground, t == null ? level().getMinBuildHeight() : t.getY() - 1) + above;
    }

    /** The top of the ground or water under a point (it may be up to 3 blocks above it), or NaN if that is inside a block or bottomless. */
    private double floorBelow(Vec3 p) {
        Vec3 top = p.add(0, 3, 0);
        if (level().getBlockState(BlockPos.containing(top)).isCollisionShapeFullBlock(level(), BlockPos.containing(top))) return Double.NaN;
        BlockHitResult hit = level().clip(new ClipContext(top, p.add(0, -48, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
        return hit.getType() == HitResult.Type.MISS ? Double.NaN : hit.getLocation().y;
    }

    /** The surface height of water at least 4 blocks deep and open to the sky at this column, or NaN. */
    private double deepWater(double x, double z) {
        BlockPos at = BlockPos.containing(x, 0, z);
        if (!level().hasChunkAt(at)) return Double.NaN;
        BlockPos top = level().getHeightmapPos(Heightmap.Types.WORLD_SURFACE, at).below();
        if (!level().getFluidState(top).is(FluidTags.WATER) || !level().getFluidState(top.below(3)).is(FluidTags.WATER)) return Double.NaN;
        return top.getY() + 0.9;
    }

    /** The nearest spot with room for it to swim, or null. */
    @Nullable
    private Vec3 findWater() {
        for (int ring = 2; ring <= WATER_RANGE; ring += 4) {
            int steps = Math.max(8, ring);
            for (int i = 0; i < steps; i++) {
                double a = Math.PI * 2 * i / steps, x = getX() + Math.cos(a) * ring, z = getZ() + Math.sin(a) * ring;
                double y = deepWater(x, z);
                if (Double.isNaN(y) || Math.abs(y - getY()) > WATER_RANGE) continue;
                if (!Double.isNaN(deepWater(x + 4, z)) && !Double.isNaN(deepWater(x - 4, z)) && !Double.isNaN(deepWater(x, z + 4))
                        && !Double.isNaN(deepWater(x, z - 4))) return new Vec3(x, y, z);
            }
        }
        return null;
    }

    /** Swims towards a point, staying in deep water: it slides along the shore. */
    private void swimTo(Vec3 to, double speed) {
        if (isBroken(TAIL_FIN)) speed *= 0.5;
        Vec3 way = new Vec3(to.x - getX(), 0, to.z - getZ());
        Vec3 want = Vec3.ZERO;
        if (way.lengthSqr() > 1) {
            way = way.normalize();
            for (int turn : new int[]{0, 40, -40, 80, -80}) {
                Vec3 d = way.yRot(turn * Mth.DEG_TO_RAD);
                if (Double.isNaN(deepWater(getX() + d.x * 4, getZ() + d.z * 4))) continue;
                want = d.scale(speed);
                break;
            }
        }
        steer(want.add(0, swimLift(SWIM_DEPTH), 0), 0.05);
    }

    private double swimLift(double depth) {
        double y = deepWater(getX(), getZ());
        if (!Double.isNaN(y)) surface = y;
        return Mth.clamp((surface - depth - getY()) * 0.2, -0.3, 0.3);
    }

    private boolean clearLine(Vec3 a, Vec3 b) {
        return level().clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
    }

    private static Vec3 middle(Entity e) {
        return e.getBoundingBox().getCenter();
    }

    /** Horizontal distance. */
    private double flat(Entity e) {
        return Math.hypot(e.getX() - getX(), e.getZ() - getZ());
    }

    /** Angle between the way it faces and a target: 0 in front, 180 behind. */
    private double bearing(Entity e) {
        Vec3 d = new Vec3(e.getX() - getX(), 0, e.getZ() - getZ());
        return d.lengthSqr() < 0.01 ? 0 : Math.toDegrees(Math.acos(Mth.clamp(d.normalize().dot(forward()), -1, 1)));
    }

    /** 1 if a target is to its right, -1 to its left. */
    private int side(Entity e) {
        Vec3 f = forward();
        return (e.getX() - getX()) * -f.z + (e.getZ() - getZ()) * f.x >= 0 ? 1 : -1;
    }

    // ------------------------------------------------------------------ server tick

    @Override
    protected void registerGoals() {
        super.registerGoals();
        goalSelector.addGoal(1, new BossGoal());
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        modeTicks++;
        if (wait > 0) wait--;
        LivingEntity t = getTarget();
        if (t != null && !isDown() && act != Act.CHARGE && act != Act.SLEEP && act != Act.STUCK) getLookControl().setLookAt(t, 20f, 20f);
        rollWave();
        if (mode() == AIR && !canFly() && act != Act.LEAP) fall();
        if (mode() == LAND && onGround() && crashing) crash();
        if (isDown()) {
            if (mode() == WATER) setDeltaMovement(getDeltaMovement().scale(0.8).multiply(1, 0, 1).add(0, swimLift(3), 0));
            else if (mode() == AIR) setDeltaMovement(getDeltaMovement().scale(0.85));
            return;
        }
        if (mode() == LAND && isInWater() && (act == Act.STALK || act == Act.IDLE || act == Act.TO_WATER) && !Double.isNaN(deepWater(getX(), getZ()))) {
            enterWater();
        }
        if (!fled && getHealth() <= getMaxHealth() * FLEE_AT && (act == Act.STALK || act == Act.RECOVER)) startFleeing();
        if (tickCount % 10 == 0 && mode() == LAND && !getNavigation().isDone()) trample();
    }

    @Override
    protected boolean isFighting() {
        return getTarget() != null || act != Act.IDLE;
    }

    private void setAct(Act act) {
        this.act = act;
        this.actTicks = 0;
    }

    private void play(String animation) {
        triggerAnim("attack", animation);
    }

    /** Back to choosing its next move, after a pause to breathe in this stance. */
    private void recover(int ticks) {
        setAct(Act.RECOVER);
        recoverTicks = pause(isEnraged() ? ticks * 2 / 3 : ticks);
    }

    private void stalk() {
        pose(POSE_NORMAL);
        setAct(Act.STALK);
        wait = Math.max(wait, pause(isEnraged() ? 10 : 20 + random.nextInt(20)));
    }

    private final class BossGoal extends Goal {
        BossGoal() {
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
            LivingEntity t = getTarget();
            if (needsTarget() && !keepTarget(t)) {
                releasePrey();
                setTarget(null);
                pose(POSE_NORMAL);
                setAct(Act.IDLE);
                return;
            }
            switch (act) {
                case IDLE -> idle();
                case ROAR -> {
                    stand(t, 6f);
                    if (actTicks >= ROAR_LENGTH) stalk();
                }
                case STALK -> {
                    switch (mode()) {
                        case AIR -> stalkInAir(t);
                        case WATER -> stalkInWater(t);
                        default -> stalkOnFoot(t);
                    }
                }
                case RECOVER -> {
                    stand(null, 0);
                    if (pose() == POSE_BREACH && actTicks >= 14) pose(POSE_NORMAL);
                    if (actTicks >= recoverTicks) stalk();
                }
                case TAKEOFF -> takeoff();
                case LANDING -> landing(t);
                case CHARGE_READY -> chargeReady(t);
                case CHARGE -> charge(t);
                case STUCK -> {
                    stand(null, 0);
                    if (actTicks >= InfestationConfig.GALE_DARTER_STUCK_SECONDS.get() * 20) {
                        pose(POSE_NORMAL);
                        recover(10);
                    }
                }
                case SNATCH_CIRCLE -> snatchCircle(t);
                case SNATCH_DIVE -> snatchDive(t);
                case SNATCH_CARRY -> snatchCarry();
                case GUST -> gust(t);
                case BLAST -> blast(t);
                case SWEEP -> sweep();
                case SNAP -> snap(t);
                case WAVE -> wave(t);
                case BREACH_CIRCLE, BREACH_SINK -> breachReady(t);
                case LEAP -> leap();
                case TO_WATER -> toWater();
                case MEAL_GO -> goToMeal();
                case MEAL -> eat();
                case FLEE -> flee();
                case SLEEP -> sleep();
            }
        }
    }

    private boolean needsTarget() {
        return switch (act) {
            case ROAR, STALK, CHARGE_READY, SNATCH_CIRCLE, SNATCH_DIVE, GUST, BLAST, SNAP, WAVE, BREACH_CIRCLE, BREACH_SINK -> true;
            default -> false;
        };
    }

    private boolean keepTarget(@Nullable LivingEntity t) {
        if (t == null || !isFoe(t) || t.level() != level()) return false;
        unseenTicks = getSensing().hasLineOfSight(t) ? 0 : unseenTicks + 1;
        return distanceTo(t) <= getAttributeValue(Attributes.FOLLOW_RANGE) && unseenTicks < 600;
    }

    /** Stays where it is, in whatever it is in, and turns towards {@code t} if given. */
    private void stand(@Nullable LivingEntity t, float turn) {
        getNavigation().stop();
        if (mode() == AIR) flyTo(position(), 0);
        else if (mode() == WATER) swimTo(position(), 0);
        if (t != null) face(t.position(), turn);
    }

    private void trample() {
        hitAll(getBoundingBox().inflate(0.6, 0.2, 0.6), damage(InfestationConfig.GALE_DARTER_TRAMPLE_MULTIPLIER.get()), e -> true)
                .forEach(e -> knock(e, 0.8, 0.2));
    }

    private void knock(LivingEntity e, double push, double up) {
        Vec3 away = new Vec3(e.getX() - getX(), 0, e.getZ() - getZ());
        away = away.lengthSqr() < 1.0E-4 ? forward() : away.normalize();
        shove(e, away.scale(push).add(0, up, 0));
    }

    private static void shove(LivingEntity e, Vec3 push) {
        double keep = 1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        if (keep <= 0) return;
        e.push(push.x * keep, push.y * keep, push.z * keep);
        e.hurtMarked = true;
    }

    // ------------------------------------------------------------------ waiting and choosing

    private void idle() {
        LivingEntity t = getTarget();
        if (t == null && (tickCount + getId()) % 10 == 0) {
            t = level().getNearestPlayer(getX(), getY(), getZ(), InfestationConfig.GALE_DARTER_NOTICE_RANGE.get(),
                    e -> e instanceof Player p && HiveMobs.isIntruder(p) && canAttack(p) && clearLine(position().add(0, 5, 0), p.getEyePosition()));
            if (t != null) setTarget(t);
        }
        if (t != null && isFoe(t)) {
            roar();
            return;
        }
        if (mode() == AIR) setAct(Act.LANDING);
        else stand(null, 0);
    }

    private void roar() {
        pose(POSE_NORMAL);
        setAct(Act.ROAR);
        modeTicks = Math.max(modeTicks, GROUND_TICKS);      // straight into the air after it
        play("roar");
        playSound(SoundEvents.ENDER_DRAGON_GROWL, 3.0f, 1.3f);
    }

    private void stalkInAir(LivingEntity t) {
        if (isTired() || modeAttacks >= 3 || modeTicks > 900) {
            setAct(Act.LANDING);
            return;
        }
        if (wantsWater()) return;
        // the last second before an attack it hangs in the air, facing its prey, belly to the front
        boolean hover = wait <= 25 && flat(t) > 9 && flat(t) < 28;
        if (hover) {
            pose(POSE_HOVER);
            flyTo(new Vec3(getX(), altitude(t, HOVER_HEIGHT), getZ()), flyingSpeed());
            face(t.position(), 8f);
        } else {
            pose(POSE_NORMAL);
            orbit(t.position(), 15, altitude(t, CRUISE_HEIGHT), flyingSpeed(), true);
        }
        if (actTicks % 8 == 0) playSound(SoundEvents.ENDER_DRAGON_FLAP, 2.0f, isEnraged() ? 1.8f : 1.4f);
        if (wait <= 0) {
            Attack pick = choose(t);
            if (pick != null) start(pick, t);
            else if (actTicks > 200) setAct(Act.LANDING);
        }
    }

    private void stalkOnFoot(LivingEntity t) {
        if (isTired() && !mealTried && startMeal()) return;
        // it would rather fight from the air: it only stays down for a few exchanges at a time
        if (canFly() && !isTired() && wait <= 0 && (modeTicks > GROUND_TICKS || phaseOpener == Attack.SNATCH || stuckTicks > 40 || flat(t) > 40)) {
            stuckTicks = 0;
            setAct(Act.TAKEOFF);
            play("takeoff");
            return;
        }
        if (wait <= 0) {
            Attack pick = choose(t);
            if (pick != null) {
                start(pick, t);
                return;
            }
        }
        if (wantsWater()) return;
        boolean near = flat(t) < 5 && Math.abs(t.getY() - getY()) < 6;
        if (near) {
            getNavigation().stop();
            // slow to turn: whoever gets behind it stays there, until the tail comes
            face(t.position(), 3f);
            stuckTicks = 0;
        } else if (actTicks % 10 == 1) {
            boolean moving = getNavigation().moveTo(t, 1.0);
            stuckTicks = moving && walkedSince() ? 0 : stuckTicks + 10;
        }
    }

    /** Whether it moved over the last half second (called every 10 ticks). */
    private boolean walkedSince() {
        boolean moved = position().distanceToSqr(from) > 0.25;
        from = position();
        return moved;
    }

    private void stalkInWater(LivingEntity t) {
        if (flat(t) > 6) swimTo(t.position(), 0.35);
        else swimTo(position(), 0);
        face(flat(t) > 24 && getDeltaMovement().horizontalDistanceSqr() > 0.01 ? position().add(getDeltaMovement().scale(20)) : t.position(), 5f);
        if (actTicks % 5 == 0) burst(ParticleTypes.SPLASH, new Vec3(getX(), surface, getZ()).subtract(forward().scale(8)), 12, 1.0, 0.1);
        if (wait > 0) return;
        Attack pick = isTired() ? null : choose(t);
        if (pick != null) {
            start(pick, t);
        } else if (modeTicks > 300 && !isTired() || flat(t) > 40) {
            leapAshore(t, false);
        }
    }

    /** Goes to deep water if it has reason to: grounded by broken wings, or from its water phase on, now and then. */
    private boolean wantsWater() {
        if (isTired() || tickCount < waterSearchAt || mode() == LAND && modeTicks < 100) return false;
        if (canFly() && phase() < WATER_PHASE) return false;
        waterSearchAt = tickCount + 200;
        Vec3 water = findWater();
        if (water == null) return false;
        waterSearchAt = tickCount + 900;
        goal = water;
        pose(POSE_NORMAL);
        setAct(Act.TO_WATER);
        return true;
    }

    private void toWater() {
        if (mode() == WATER || actTicks > 300) {
            stalk();
            return;
        }
        Vec3 to = goal.subtract(0, SWIM_DEPTH, 0);
        if (mode() == LAND && canFly()) {
            play("takeoff");
            setMode(AIR);
        }
        if (mode() == AIR) {
            boolean over = Math.hypot(goal.x - getX(), goal.z - getZ()) < 3;
            flyTo(over ? to : new Vec3(goal.x, Math.max(altitude(null, 4), goal.y + 3), goal.z), flyingSpeed());
            face(goal, 8f);
            if (over && getY() < goal.y - 0.5) enterWater();
        } else if (actTicks % 20 == 1) {
            getNavigation().moveTo(goal.x, goal.y, goal.z, 1.2);
        }
    }

    private void enterWater() {
        setMode(WATER);
        surface = deepWater(getX(), getZ());
        if (Double.isNaN(surface)) surface = getY() + SWIM_DEPTH;
        playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 3.0f, 0.5f);
        burst(ParticleTypes.SPLASH, new Vec3(getX(), surface, getZ()), 120, 3.0, 0.3);
        if (act == Act.TO_WATER) stalk();
    }

    /** Its next attack: the one the new phase brought first, then a random one of those that fit where its prey stands. */
    @Nullable
    private Attack choose(LivingEntity t) {
        if (phaseOpener != null && fits(phaseOpener, t)) {
            Attack a = phaseOpener;
            phaseOpener = null;
            return a;
        }
        List<Attack> options = new ArrayList<>();
        for (Attack a : Attack.values()) {
            if (phase() >= a.phase && tickCount >= readyAt.getOrDefault(a, 0) && fits(a, t)) options.add(a);
        }
        return options.isEmpty() ? null : options.get(random.nextInt(options.size()));
    }

    /** Where its prey stands decides what it can do: behind it the tail, in its face the jaws, far away the horn. */
    private boolean fits(Attack attack, LivingEntity t) {
        double d = flat(t), bearing = bearing(t), dy = t.getY() - getY();
        byte mode = mode();
        return switch (attack) {
            case CHARGE -> mode != WATER && d >= 8 && d <= 30 && Math.abs(dy) < 14 && getSensing().hasLineOfSight(t);
            case SNAP -> mode != AIR && d <= 8 && bearing < 40 && dy > -4 && dy < 6;
            case SWEEP -> mode == LAND && d <= 15 && bearing > 115 && Math.abs(dy) < 5;
            case GUST -> mode != WATER && !isTired() && d <= GUST_RANGE - 2 && bearing < 60;
            case BLAST -> mode == AIR && !isTired() && d >= 8 && d <= BLAST_RANGE && getSensing().hasLineOfSight(t);
            case SNATCH -> mode == AIR && d <= 26 && getSensing().hasLineOfSight(t) && !t.isPassenger();
            case BREACH -> mode == WATER && d <= BREACH_RANGE && d >= 6;
            case WAVE -> mode == WATER && !isBroken(TAIL_FIN) && d <= WAVE_RANGE && t.getY() < surface + 2;
        };
    }

    /** Starts an attack. Public for the game tests. */
    public void start(Attack attack, LivingEntity t) {
        getNavigation().stop();
        pose(POSE_NORMAL);
        hit.clear();
        modeAttacks++;
        readyAt.put(attack, tickCount + attack.rest * 20);
        switch (attack) {
            case CHARGE -> {
                setAct(Act.CHARGE_READY);
                play("charge_ready");
                playSound(SoundEvents.BEE_LOOP_AGGRESSIVE, 4.0f, 0.5f);
            }
            case SNAP -> {
                setAct(Act.SNAP);
                play("snap");
                playSound(SoundEvents.CROSSBOW_LOADING_END.value(), 2.5f, 0.5f);
            }
            case SWEEP -> {
                setAct(Act.SWEEP);
                sweepSide = side(t);
                play(sweepSide > 0 ? "sweep_right" : "sweep_left");
                playSound(SoundEvents.RAVAGER_AMBIENT, 2.0f, 0.6f);
            }
            case GUST -> {
                setAct(Act.GUST);
                if (mode() == AIR) pose(POSE_HOVER);
                else play("gust");
                playSound(SoundEvents.BREEZE_INHALE, 3.0f, 0.5f);
            }
            case BLAST -> {
                setAct(Act.BLAST);
                pose(POSE_HOVER);
                playSound(SoundEvents.BREEZE_CHARGE, 4.0f, 0.5f);
            }
            case SNATCH -> {
                setAct(Act.SNATCH_CIRCLE);
                pose(POSE_SNATCH);
                spin = random.nextBoolean() ? 1 : -1;
                playSound(SoundEvents.PHANTOM_AMBIENT, 3.0f, 0.5f);
            }
            case BREACH -> {
                setAct(Act.BREACH_CIRCLE);
                spin = random.nextBoolean() ? 1 : -1;
            }
            case WAVE -> {
                setAct(Act.WAVE);
                play("wave");
            }
        }
    }

    // ------------------------------------------------------------------ take-off and landing

    private void takeoff() {
        if (actTicks == 1) playSound(SoundEvents.ENDER_DRAGON_FLAP, 3.0f, 0.8f);
        if (actTicks == TAKEOFF_LIFT) {
            setMode(AIR);
            dustRing(position(), 5, 32);
        }
        if (actTicks > TAKEOFF_LIFT) steer(new Vec3(0, 0.45, 0), 0.08);
        if (actTicks >= TAKEOFF_LENGTH) {
            stalk();
            wait = pause(90);
        }
    }

    /** Down to the ground: straight down over dry land, otherwise towards its prey until there is some. */
    private void landing(@Nullable LivingEntity t) {
        pose(POSE_NORMAL);
        if (mode() != AIR) {
            stalkOrIdle();
            return;
        }
        double ground = floorBelow(position());
        boolean dry = !Double.isNaN(ground) && !level().getFluidState(BlockPos.containing(getX(), ground - 0.2, getZ())).is(FluidTags.WATER);
        if (dry || actTicks > 200) {
            flyTo(new Vec3(getX(), dry ? ground - 1 : getY() - 4, getZ()), 0.35);
            if (onGround() || dry && getY() - ground < 0.4) touchDown();
        } else {
            Vec3 to = t != null ? t.position() : roost != null ? Vec3.atCenterOf(roost) : position().add(forward().scale(12));
            flyTo(new Vec3(to.x, altitude(null, 5), to.z), flyingSpeed());
            face(to, 6f);
        }
        if (actTicks > 400) touchDown();
    }

    private void touchDown() {
        setMode(LAND);
        dustRing(position(), 4, 24);
        playSound(SoundEvents.RAVAGER_STEP, 2.0f, 0.5f);
        stalkOrIdle();
    }

    private void stalkOrIdle() {
        if (getTarget() == null) setAct(Act.IDLE);
        else stalk();
    }

    /** Its wings give out: it drops like a stone. */
    private void fall() {
        setMode(LAND);
        crashing = true;
        if (down().compareTo(Down.TOPPLE) < 0) stun(60);
    }

    private void crash() {
        crashing = false;
        dustRing(position(), 7, 48);
        burst(ParticleTypes.LARGE_SMOKE, position().add(0, 1, 0), 30, 3.0, 0.05);
        playSound(SoundEvents.GENERIC_EXPLODE.value(), 2.0f, 0.6f);
    }

    // ------------------------------------------------------------------ horn charge

    /** Wings at full speed, head down: it follows its prey until just before it goes. */
    private void chargeReady(LivingEntity t) {
        stand(actTicks <= CHARGE_LOCK ? t : null, 12f);
        if (actTicks < CHARGE_READY) return;
        heading = forward();
        travelled = 0;
        range = Math.min(isBroken(HORN) ? BROKEN_HORN_RANGE : CHARGE_RANGE, flat(t) + 10);
        approach = flat(t);
        goal = t.position();
        if (canFly()) setMode(AIR);
        pose(POSE_CHARGE);
        setAct(Act.CHARGE);
        playSound(SoundEvents.RAVAGER_ROAR, 3.0f, 1.3f);
        playSound(SoundEvents.TRIDENT_RIPTIDE_3.value(), 2.0f, 0.6f);
    }

    /** Straight ahead, down to its prey's height and then along the ground. */
    private void charge(@Nullable LivingEntity t) {
        double speed = mode() == AIR ? CHARGE_SPEED : GROUND_CHARGE_SPEED;
        if (isEnraged()) speed *= 1.15;
        double rise = getDeltaMovement().y;
        if (mode() == AIR) {
            double here = floorBelow(position()), ahead = floorBelow(position().add(heading.scale(4)));
            double floor = Double.isNaN(here) ? Double.isNaN(ahead) ? goal.y : ahead : Double.isNaN(ahead) ? here : Math.max(here, ahead);
            double wanted = Math.max(floor + 0.1, goal.y - 1) - getY();
            double left = Math.max(4, (approach - travelled) / speed - 4);
            rise = wanted < 0 ? Math.max(wanted, Math.min(wanted / left, -0.05)) : Math.min(wanted, 0.7);
        }
        Vec3 before = position();
        setDeltaMovement(heading.x * speed, rise, heading.z * speed);
        travelled += speed;
        AABB horn = AABB.ofSize(local(0, 2.8, 4.8), 0, 0, 0).inflate(2.4, 3.0, 2.4).minmax(getBoundingBox().inflate(0.3, 0, 0.3));
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, horn, e -> isFoe(e) && !hit.contains(e.getId()))) {
            hit.add(e.getId());
            if (!isBroken(HORN) && e.isBlocking()) {      // the horn goes through shields
                if (e instanceof Player p) p.disableShield();
                else e.stopUsingItem();
            }
            if (e.hurt(damageSources().mobAttack(this), damage(InfestationConfig.GALE_DARTER_CHARGE_MULTIPLIER.get()))) {
                shove(e, heading.scale(1.4).add(0, 0.5, 0));
            }
        }
        if (actTicks % 2 == 0) burst(ModParticles.WIND_SLASH.get(), local(0, 4, 6), 3, 0.6, 0);
        if (level() instanceof ServerLevel && getY() - floorOr(before) < 2) burst(ModParticles.DUST_WAVE.get(), position(), 2, 1.5, 0.05);
        boolean wall = solid(local(0, 2.2, 7.0)) && solid(local(0, 3.4, 6.6));
        if (actTicks > 3 && (wall || horizontalCollision && actTicks > 6)) {
            boolean sticks = wall && !isBroken(HORN) && getY() - floorOr(position()) < 3;
            setMode(LAND);
            setDeltaMovement(Vec3.ZERO);
            playSound(SoundEvents.ANVIL_LAND, 2.0f, 0.5f);
            burst(ParticleTypes.CRIT, local(0, 3.5, 6.6), 30, 0.6, 0.4);
            if (sticks) {
                pose(POSE_STUCK);
                setAct(Act.STUCK);
            } else {
                pose(POSE_NORMAL);
                recover(40);
            }
            return;
        }
        if (travelled < range) return;
        pose(POSE_NORMAL);
        setDeltaMovement(heading.scale(0.3));
        if (mode() == AIR && getY() - floorOr(position()) > 4) {
            stalk();                                       // it never got down to the ground
            return;
        }
        setMode(LAND);
        if ((isEnraged() || phase() >= COMBO_PHASE) && t != null && fits(Attack.SWEEP, t)) start(Attack.SWEEP, t);
        else recover(40);
    }

    private double floorOr(Vec3 at) {
        double floor = floorBelow(at);
        return Double.isNaN(floor) ? at.y : floor;
    }

    private boolean solid(Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        BlockState state = level().getBlockState(pos);
        return !state.is(BlockTags.LEAVES) && !state.getCollisionShape(level(), pos).isEmpty();
    }

    // ------------------------------------------------------------------ snatch and drop

    /** Circles once with its legs unfolding. Out of sight at the end of it, its prey is safe. */
    private void snatchCircle(LivingEntity t) {
        orbit(t.position(), 13, altitude(t, 7), flyingSpeed() * 1.4, false);
        if (actTicks % 6 == 0) playSound(SoundEvents.ENDER_DRAGON_FLAP, 2.5f, 1.7f);
        if (actTicks < CIRCLE_TICKS) return;
        if (!getSensing().hasLineOfSight(t)) {
            stalk();
            return;
        }
        setAct(Act.SNATCH_DIVE);
        playSound(SoundEvents.PHANTOM_SWOOP, 4.0f, 0.5f);
    }

    /** Claws first at its prey; it can only bend its path a little. */
    private void snatchDive(LivingEntity t) {
        face(t.position(), actTicks < 6 ? 30f : 4f);
        Vec3 claws = local(0, 0.2, 3.2);
        Vec3 way = t.position().add(0, 1.2, 0).subtract(claws);
        if (actTicks <= 14) steer(way.normalize().scale(0.95), 0.22);
        if (t.getBoundingBox().intersects(AABB.ofSize(claws, 3.4, 3.4, 3.4)) && !t.isPassenger()) {
            t.hurt(damageSources().mobAttack(this), damage(InfestationConfig.GALE_DARTER_SNATCH_MULTIPLIER.get()));
            if (t.isAlive() && t.startRiding(this, true)) {
                setAct(Act.SNATCH_CARRY);
                from = position();
                playSound(SoundEvents.PHANTOM_BITE, 3.0f, 0.5f);
                return;
            }
        }
        if (actTicks > 6 && (onGround() || verticalCollision || horizontalCollision || getY() < t.getY() - 0.5) || actTicks > 36) {
            pose(POSE_NORMAL);
            if (getY() - floorOr(position()) > 4) {
                stalk();
                return;
            }
            setMode(LAND);                                 // it missed: a hard landing
            dustRing(position(), 5, 32);
            playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.0f, 1.2f);
            recover(60);
        }
    }

    private void snatchCarry() {
        if (getPassengers().isEmpty()) {
            stalk();
            return;
        }
        double height = InfestationConfig.GALE_DARTER_SNATCH_HEIGHT.get();
        steer(forward().scale(0.25).add(0, Math.min(0.5, height / 25), 0), 0.08);
        if (getY() - from.y >= height || verticalCollision && actTicks > 5 || actTicks >= CARRY_TICKS) {
            stalk();
            releasePrey();
            wait = pause(50);
        }
    }

    private void releasePrey() {
        if (!isVehicle()) return;
        if (act == Act.SNATCH_CARRY) setAct(Act.STALK);     // the claws only open once it no longer holds on
        ejectPassengers();
        playSound(SoundEvents.PHANTOM_FLAP, 2.0f, 0.6f);
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        Vec3 at = local(0, -1.3, 3.2);
        move.accept(passenger, at.x, at.y, at.z);
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return passenger.position();
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    /** Nobody steers it from its claws. */
    @Override
    @Nullable
    public LivingEntity getControllingPassenger() {
        return null;
    }

    /** Someone logging off in its claws must not take the boss along. */
    @Override
    public boolean hasExactlyOnePlayerPassenger() {
        return false;
    }

    // ------------------------------------------------------------------ wing gust

    private void gust(LivingEntity t) {
        if (mode() == AIR) flyTo(new Vec3(getX(), altitude(t, HOVER_HEIGHT), getZ()), 0.3);
        else getNavigation().stop();
        face(t.position(), actTicks < GUST_FROM ? 5f : 1.5f);
        if (mode() != AIR && actTicks == 8) pose(POSE_GUST);
        if (actTicks >= GUST_FROM && actTicks <= GUST_TO && (actTicks - GUST_FROM) % 4 == 0) beat((actTicks - GUST_FROM) % 8 == 0);
        if (actTicks == GUST_LENGTH - 6) pose(POSE_NORMAL);
        if (actTicks >= GUST_LENGTH) recover(15);
    }

    /** One beat: shoves (and every other time hurts) everything in the cone ahead that has no cover. */
    private void beat(boolean hurts) {
        playSound(SoundEvents.ENDER_DRAGON_FLAP, 4.0f, 0.7f);
        Vec3 chest = local(0, 4, 2), f = forward();
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(GUST_RANGE), this::isFoe)) {
            Vec3 to = new Vec3(e.getX() - getX(), 0, e.getZ() - getZ());
            double d = to.length();
            if (d < 0.1 || d > GUST_RANGE || to.dot(f) / d < 0.64 || !clearLine(chest, middle(e))) continue;
            if (hurts) e.hurt(damageSources().mobAttack(this), damage(InfestationConfig.GALE_DARTER_GUST_MULTIPLIER.get()));
            shove(e, to.scale(0.5 * (1.2 - d / GUST_RANGE) / d).add(0, 0.08, 0));
        }
        if (level() instanceof ServerLevel level) {
            for (int i = 0; i < 24; i++) {
                Vec3 d = f.yRot((random.nextFloat() - 0.5f) * 1.7f);
                Vec3 p = position().add(d.scale(3 + random.nextDouble() * 5));
                double y = Math.max(floorOr(p), p.y - HOVER_HEIGHT) + 0.3 + random.nextDouble() * 2;
                level.sendParticles(random.nextBoolean() ? ModParticles.DUST_WAVE.get() : ParticleTypes.CLOUD, p.x, y, p.z, 0, d.x, 0.03, d.z, 0.7);
            }
        }
    }

    // ------------------------------------------------------------------ wind blasts

    /** Hovers facing its prey and spits blast after blast, each at where its prey is as it leaves: keep moving, or take cover. */
    private void blast(LivingEntity t) {
        flyTo(new Vec3(getX(), altitude(t, HOVER_HEIGHT), getZ()), 0.3);
        face(t.position(), 8f);
        Vec3 mouth = local(0, 4.4, 6.8);
        if (actTicks < BLAST_READY) {                        // it breathes in
            if (level() instanceof ServerLevel level) {
                for (int i = 0; i < 4; i++) {
                    Vec3 d = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize();
                    level.sendParticles(ParticleTypes.CLOUD, mouth.x + d.x * 3, mouth.y + d.y * 3, mouth.z + d.z * 3, 0, -d.x, -d.y, -d.z, 0.3);
                }
            }
            return;
        }
        int shots = InfestationConfig.GALE_DARTER_BLAST_COUNT.get() + (isEnraged() ? 2 : 0);
        int step = actTicks - BLAST_READY, moment = step % BLAST_EVERY;
        if (step >= shots * BLAST_EVERY) {
            stalk();
            wait = pause(50);
            return;
        }
        if (moment == 0) play("blast");
        if (moment != BLAST_SPIT) return;
        WindBlast shot = new WindBlast(level(), this, damage(InfestationConfig.GALE_DARTER_BLAST_MULTIPLIER.get()));
        shot.setPos(mouth.x, mouth.y - shot.getBbHeight() / 2, mouth.z);
        shot.setDeltaMovement(middle(t).subtract(mouth).normalize().scale(BLAST_SPEED));
        level().addFreshEntity(shot);
        playSound(SoundEvents.BREEZE_SHOOT, 4.0f, 0.6f);
        burst(ParticleTypes.CLOUD, mouth, 8, 0.3, 0.1);
    }

    // ------------------------------------------------------------------ tail sweep and mandible snap

    /**
     * The tail curls to the side its prey is on, then whips from there to just past straight behind. The other side is
     * safe, and so is anyone who jumps the tip.
     */
    private void sweep() {
        getNavigation().stop();
        int step = actTicks - SWEEP_FROM;
        if (step >= 0 && step < SWEEP_ANGLES.length) {
            double a = SWEEP_ANGLES[step] + 9, b = SWEEP_ANGLES[Math.min(step + 1, SWEEP_ANGLES.length - 1)] - 9;
            Vec3 root = local(0, 0, -3), back = forward().scale(-1);
            for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(16, 2, 16), e -> isFoe(e) && !hit.contains(e.getId()))) {
                Vec3 to = new Vec3(e.getX() - root.x, 0, e.getZ() - root.z);
                double d = to.length();
                if (d < 1.5 || d > 14.5 || e.getY() > getY() + 6) continue;
                double right = to.x * back.z - to.z * back.x;      // back is behind it, so its right is on that side
                double angle = Math.toDegrees(Math.atan2(right * sweepSide, to.dot(back)));
                if (angle > a || angle < b) continue;
                if (d > 9 && e.getY() - getY() > 0.8 && !e.onGround()) continue;
                hit.add(e.getId());
                if (e.hurt(damageSources().mobAttack(this), damage(InfestationConfig.GALE_DARTER_SWEEP_MULTIPLIER.get()))) knock(e, 1.1, 0.45);
            }
            Vec3 tip = root.add(back.yRot((float) Math.toRadians(SWEEP_ANGLES[step] * sweepSide)).scale(11));
            burst(ModParticles.WIND_SLASH.get(), tip.add(0, 2.5, 0), 5, 0.8, 0);
            burst(ModParticles.DUST_WAVE.get(), tip.add(0, 0.2, 0), 4, 0.8, 0.05);
        }
        if (step == 0) playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 3.0f, 0.4f);
        if (actTicks >= SWEEP_LENGTH) recover(30);
    }

    private void snap(LivingEntity t) {
        stand(actTicks < SNAP_HIT - 4 ? t : null, 6f);
        if (actTicks == SNAP_HIT) {
            Vec3 f = forward();
            double low = mode() == WATER ? 5 : 2;
            hitAll(getBoundingBox().inflate(9, 3, 9), damage(InfestationConfig.GALE_DARTER_SNAP_MULTIPLIER.get()), e -> {
                double ahead = (e.getX() - getX()) * f.x + (e.getZ() - getZ()) * f.z, side = Math.abs((e.getX() - getX()) * f.z - (e.getZ() - getZ()) * f.x);
                return ahead > 1 && ahead < 8.2 && side < 2 + e.getBbWidth() / 2 && e.getY() < getY() + 5.5 && e.getY() + e.getBbHeight() > getY() - low;
            }).forEach(e -> knock(e, 0.5, 0.1));
            playSound(SoundEvents.EVOKER_FANGS_ATTACK, 3.0f, 0.6f);
        }
        if (actTicks >= SNAP_LENGTH) recover(20);
    }

    // ------------------------------------------------------------------ in the water: fin wave and breach

    private void wave(LivingEntity t) {
        stand(t, 2f);
        if (actTicks == WAVE_HIT) {
            Vec3 tail = local(0, 0, -11);
            waveFrom = new Vec3(tail.x, surface, tail.z);
            waveTicks = 0;
            playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 4.0f, 0.4f);
            playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.5f, 0.7f);
            burst(ParticleTypes.SPLASH, waveFrom, 200, 3.0, 0.5);
            hit.clear();
        }
        if (actTicks >= WAVE_LENGTH) recover(30);
    }

    /** The wave rolls outward from where the tail struck. Cover stops it, and it does not climb. */
    private void rollWave() {
        if (waveTicks < 0 || !(level() instanceof ServerLevel level)) return;
        double r = 2 + ++waveTicks * WAVE_SPEED;
        if (r > WAVE_RANGE + 11) {
            waveTicks = -1;
            return;
        }
        for (int i = 0; i < 12 + r * 4; i++) {
            double a = random.nextDouble() * Math.PI * 2, x = waveFrom.x + Math.cos(a) * r, z = waveFrom.z + Math.sin(a) * r;
            level.sendParticles(ParticleTypes.SPLASH, x, waveFrom.y + 0.4, z, 3, 0.3, 0.3, 0.3, 0.2);
            if (i % 3 == 0) level.sendParticles(ParticleTypes.CLOUD, x, waveFrom.y + 0.6, z, 0, Math.cos(a), 0.05, Math.sin(a), 0.4);
        }
        AABB area = AABB.ofSize(waveFrom, r * 2 + 2, 6, r * 2 + 2);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, e -> isFoe(e) && !hit.contains(e.getId()))) {
            Vec3 to = new Vec3(e.getX() - waveFrom.x, 0, e.getZ() - waveFrom.z);
            double d = to.length();
            if (Math.abs(d - r) > 1.2 || d < 0.1 || e.getY() > waveFrom.y + 1.6 || !clearLine(waveFrom.add(0, 1.2, 0), e.getEyePosition())) continue;
            hit.add(e.getId());
            if (e.hurt(damageSources().mobAttack(this), damage(InfestationConfig.GALE_DARTER_WAVE_MULTIPLIER.get()))) shove(e, to.scale(1.2 / d).add(0, 0.4, 0));
        }
    }

    /** Its fin circles, then goes under: a second later it comes up through the water at its prey. */
    private void breachReady(LivingEntity t) {
        if (act == Act.BREACH_CIRCLE) {
            Vec3 out = new Vec3(getX() - t.getX(), 0, getZ() - t.getZ());
            Vec3 along = new Vec3(-out.z * spin, 0, out.x * spin).normalize();
            swimTo(position().add(along.scale(8)).subtract(out.normalize().scale(2)), 0.4);
            if (getDeltaMovement().horizontalDistanceSqr() > 0.01) face(position().add(getDeltaMovement().scale(20)), 9f);
            Vec3 fin = local(0, 0, -14);
            burst(ParticleTypes.SPLASH, new Vec3(fin.x, surface, fin.z), 20, 0.6, 0.2);
            if (actTicks % 10 == 0) playSound(SoundEvents.PLAYER_SPLASH, 2.0f, 0.6f);
            if (actTicks >= BREACH_CIRCLE) setAct(Act.BREACH_SINK);
            return;
        }
        steer(new Vec3(0, swimLift(SWIM_DEPTH + 4), 0), 0.08);
        face(t.position(), 15f);
        burst(ParticleTypes.BUBBLE_POP, new Vec3(getX(), surface + 0.1, getZ()), 10, 2.0, 0.05);
        if (actTicks >= BREACH_SINK) startLeap(t.position().subtract(forward().scale(2)), false);
    }

    private void startLeap(Vec3 to, boolean thrown) {
        this.thrown = thrown;
        from = position();
        goal = to;
        hit.clear();
        setMode(AIR);
        pose(thrown ? POSE_HOVER : POSE_BREACH);
        setAct(Act.LEAP);
        playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 4.0f, 0.5f);
        if (!thrown) playSound(SoundEvents.RAVAGER_ROAR, 3.0f, 0.9f);
        burst(ParticleTypes.SPLASH, new Vec3(getX(), surface, getZ()), 250, 3.0, 0.6);
    }

    private void leap() {
        double u = Math.min(1, actTicks / (double) BREACH_FLIGHT);
        double height = 6 + from.distanceTo(goal) * 0.12;
        Vec3 want = from.lerp(goal, u).add(0, height * 4 * u * (1 - u), 0);
        setDeltaMovement(want.subtract(position()));
        if (!thrown) face(goal, 20f);
        if (actTicks < BREACH_FLIGHT + 1 && !(u > 0.5 && onGround())) return;
        setDeltaMovement(Vec3.ZERO);
        setMode(LAND);
        dustRing(position(), BREACH_RADIUS, 40);
        burst(ParticleTypes.SPLASH, position().add(0, 0.5, 0), 150, 3.0, 0.4);
        playSound(SoundEvents.GENERIC_EXPLODE.value(), 2.0f, 0.7f);
        if (thrown) {
            stalk();
            stun(60);
            return;
        }
        AABB area = getBoundingBox().inflate(BREACH_RADIUS - getBbWidth() / 2, 0, BREACH_RADIUS - getBbWidth() / 2).expandTowards(0, -1, 0);
        hitAll(area, damage(InfestationConfig.GALE_DARTER_BREACH_MULTIPLIER.get()), e -> flat(e) <= BREACH_RADIUS && e.getY() < getY() + 3)
                .forEach(e -> knock(e, 1.0, 0.5));
        recover(40);
    }

    /** Leaves the water in a leap to the nearest shore, towards {@code t} if there is land that way. */
    private void leapAshore(@Nullable Entity t, boolean thrown) {
        Vec3 way = t == null ? forward() : new Vec3(t.getX() - getX(), 0, t.getZ() - getZ());
        way = way.lengthSqr() < 0.01 ? forward() : way.normalize();
        for (int turn = 0; turn <= 180; turn += 20) {
            for (int s = -1; s <= 1; s += 2) {
                Vec3 d = way.yRot(turn * s * Mth.DEG_TO_RAD);
                for (int r = 4; r <= BREACH_RANGE; r += 2) {
                    double x = getX() + d.x * r, z = getZ() + d.z * r;
                    BlockPos top = level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(x, 0, z));
                    if (!level().getFluidState(top.below()).isEmpty() || top.getY() > surface + 10) continue;
                    startLeap(new Vec3(x + d.x * 2, top.getY(), z + d.z * 2), thrown);
                    return;
                }
            }
        }
        if (thrown) {
            stun(60);                                      // open water all round: it floats there, stunned
        } else if (canFly()) {
            setMode(AIR);
            stalk();
            wait = pause(60);
        } else {
            modeTicks = 0;
        }
    }

    // ------------------------------------------------------------------ tired: a drink or a meal

    /** Goes for the nearest water to drink, or else the nearest animal. Being hit there spoils it, and it stays tired. */
    private boolean startMeal() {
        mealTried = true;
        drinkAt = null;
        prey = null;
        double best = WATER_RANGE * WATER_RANGE;
        for (int x = -28; x <= 28; x += 2) {
            for (int z = -28; z <= 28; z += 2) {
                BlockPos at = blockPosition().offset(x, 0, z);
                if (!level().hasChunkAt(at)) continue;
                BlockPos top = level().getHeightmapPos(Heightmap.Types.WORLD_SURFACE, at).below();
                double d = top.distToCenterSqr(position());
                if (d >= best || Math.abs(top.getY() - getY()) > 8 || !level().getFluidState(top).is(FluidTags.WATER)) continue;
                best = d;
                drinkAt = top;
            }
        }
        if (drinkAt == null) {
            for (Animal a : level().getEntitiesOfClass(Animal.class, getBoundingBox().inflate(PREY_RANGE, 6, PREY_RANGE), a -> a.isAlive() && isFoe(a))) {
                if (prey == null || distanceToSqr(a) < distanceToSqr(prey)) prey = a;
            }
        }
        if (drinkAt == null && prey == null) return false;
        setAct(Act.MEAL_GO);
        return true;
    }

    private void goToMeal() {
        if (!isTired() || actTicks > 240 || prey != null && !prey.isAlive()) {
            stalkOrIdle();
            return;
        }
        Vec3 food = prey != null ? prey.position() : Vec3.atCenterOf(drinkAt);
        double d = Math.hypot(food.x - getX(), food.z - getZ());
        if (d <= 6.5) {
            getNavigation().stop();
            face(food, 6f);
            Vec3 way = food.subtract(position());
            if (new Vec3(way.x, 0, way.z).normalize().dot(forward()) < 0.95) return;
            setAct(Act.MEAL);
            if (prey != null) play("snap");
            else pose(POSE_DRINK);
        } else if (actTicks % 20 == 1) {
            getNavigation().moveTo(food.x, food.y + 1, food.z, 1.3);
        }
    }

    private void eat() {
        getNavigation().stop();
        if (prey != null && actTicks == SNAP_HIT) {
            playSound(SoundEvents.EVOKER_FANGS_ATTACK, 3.0f, 0.6f);
            prey.hurt(damageSources().mobAttack(this), Float.MAX_VALUE);
            pose(POSE_DRINK);
        }
        if (actTicks % 12 == 0) playSound(prey != null ? SoundEvents.GENERIC_EAT : SoundEvents.GENERIC_DRINK, 2.0f, 0.5f);
        if (actTicks < 100) return;
        refresh();
        stalkOrIdle();
    }

    // ------------------------------------------------------------------ limping home

    /** At 15% health, once: off to a roost by the water, away from whoever hurt it. */
    private void startFleeing() {
        fled = true;
        LivingEntity t = getTarget();
        roost = findRoost(t);
        pose(POSE_NORMAL);
        if (mode() == WATER) setMode(canFly() ? AIR : LAND);
        else if (mode() == LAND && canFly()) {
            play("takeoff");
            setMode(AIR);
        }
        setAct(Act.FLEE);
        playSound(SoundEvents.RAVAGER_STUNNED, 3.0f, 0.5f);
    }

    /** Dry ground beside water 25 to 60 blocks away, or failing that any dry ground, on the far side from {@code t} if it can. */
    private BlockPos findRoost(@Nullable LivingEntity t) {
        Vec3 away = t == null ? forward() : new Vec3(getX() - t.getX(), 0, getZ() - t.getZ());
        BlockPos best = blockPosition();
        double bestScore = -1.0E9;
        for (int i = 0; i < 160; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = 25 + random.nextDouble() * 35;
            BlockPos at = BlockPos.containing(getX() + Math.cos(a) * r, 0, getZ() + Math.sin(a) * r);
            if (!level().hasChunkAt(at)) continue;
            BlockPos top = level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
            if (!level().getFluidState(top.below()).isEmpty() || top.getY() <= level().getMinBuildHeight()) continue;
            boolean water = false;
            for (int k = 0; k < 8 && !water; k++) {
                BlockPos near = at.offset((int) Math.round(Math.cos(k * Math.PI / 4) * 7), 0, (int) Math.round(Math.sin(k * Math.PI / 4) * 7));
                if (level().hasChunkAt(near)) water = level().getFluidState(level().getHeightmapPos(Heightmap.Types.WORLD_SURFACE, near).below()).is(FluidTags.WATER);
            }
            Vec3 way = new Vec3(at.getX() - getX(), 0, at.getZ() - getZ());
            double score = (water ? 2 : 0) + way.normalize().dot(away.normalize()) - Math.abs(top.getY() - getY()) * 0.03;
            if (score > bestScore) {
                bestScore = score;
                best = top;
            }
        }
        return best;
    }

    private void flee() {
        Vec3 home = roost == null ? position() : Vec3.atBottomCenterOf(roost);
        double d = Math.hypot(home.x - getX(), home.z - getZ());
        if (mode() == AIR) {
            if (d > 2.5 && actTicks < 500) {
                flyTo(new Vec3(home.x, Math.max(altitude(null, 7), home.y + 4), home.z), flyingSpeed() * 1.1);
                face(home, 6f);
                return;
            }
            double ground = floorOr(position());
            flyTo(new Vec3(getX(), ground - 1, getZ()), 0.35);
            if (!onGround() && getY() - ground > 0.4 && actTicks < 700) return;
            setMode(LAND);
        } else if (d > 5 && actTicks < 500) {
            if (actTicks % 20 == 1) getNavigation().moveTo(home.x, home.y, home.z, 1.2);
            return;
        }
        getNavigation().stop();
        setTarget(null);
        setLastHurtByMob(null);
        pose(POSE_SLEEP);
        setAct(Act.SLEEP);
    }

    private void sleep() {
        getNavigation().stop();
        if (actTicks % 20 == 0) {
            heal((float) (getMaxHealth() * InfestationConfig.GALE_DARTER_SLEEP_HEAL.get()));
            burst(ParticleTypes.HAPPY_VILLAGER, position().add(0, 4, 0), 4, 2.0, 0);
        }
        if (actTicks % 60 == 0) playSound(SoundEvents.FOX_SLEEP, 3.0f, 0.4f);
        if (actTicks >= 1200) {
            pose(POSE_NORMAL);
            setAct(Act.IDLE);
        }
    }

    // ------------------------------------------------------------------ damage taken

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide) return super.hurt(source, amount);
        boolean asleep = act == Act.SLEEP;
        boolean hurt = super.hurt(source, asleep ? amount * 2 : amount);
        if (!hurt || !isAlive()) return hurt;
        if (source.getEntity() instanceof LivingEntity attacker && isFoe(attacker) && getTarget() == null) setTarget(attacker);
        if (asleep && act == Act.SLEEP) {
            pose(POSE_NORMAL);
            if (getTarget() != null) roar();
            else setAct(Act.IDLE);
        }
        // a loud blast drives it out of the water
        if (source.is(DamageTypeTags.IS_EXPLOSION) && mode() == WATER && down().compareTo(Down.TOPPLE) < 0) {
            leapAshore(source.getEntity(), true);
        }
        return hurt;
    }

    @Override
    protected boolean canBeInterrupted() {
        return act != Act.LEAP && act != Act.SLEEP;
    }

    @Override
    protected void onPartHit(String part, float lost) {
        if (act == Act.SNATCH_CARRY && part.equals(BELLY) && lost >= getMaxHealth() * LET_GO_AT) {
            releasePrey();
            stalk();
        }
        if (act == Act.MEAL || act == Act.MEAL_GO && lost >= getMaxHealth() * 0.01f) stalk();
    }

    @Override
    protected void onDown(Down down, int ticks) {
        releasePrey();
        boolean stuck = act == Act.STUCK;
        if (down == Down.FLINCH) {
            if (act == Act.FLEE) return;
            play("flinch");
            if (stuck) return;                             // a flinch does not free the horn
            pose(POSE_NORMAL);
            setAct(Act.STALK);
            return;
        }
        pose(POSE_NORMAL);
        if (act != Act.FLEE) setAct(Act.STALK);
        play("topple");
        playSound(SoundEvents.RAVAGER_STUNNED, 3.0f, 0.6f);
        burst(ModParticles.ICHOR_DROP.get(), position().add(0, 4, 0), 30, 1.5, 0.2);
        if (mode() == AIR) {
            setMode(LAND);
            crashing = true;
        }
    }

    @Override
    protected void onUp(Down down) {
        if (down == Down.FLINCH) return;
        play("get_up");
        if (act != Act.FLEE) recover(GET_UP_LENGTH);
        else if (mode() == LAND && canFly()) setMode(AIR);
    }

    /** Every 20% of its health: a stagger (which drops it out of the air), and more to fight with. */
    @Override
    protected void onPhase(int phase) {
        phaseOpener = phase == 1 ? Attack.GUST : phase == 2 ? Attack.SNATCH : null;
        if (phase == WATER_PHASE) waterSearchAt = 0;
        readyAt.clear();
        if (act == Act.FLEE || act == Act.SLEEP) return;
        stagger(InfestationConfig.GALE_DARTER_STAGGER_SECONDS.get() * 20);
    }

    @Override
    protected void onMood(Mood from, Mood to) {
        super.onMood(from, to);
        if (to == Mood.TIRED) mealTried = false;
        if (to == Mood.RAGE && (act == Act.STALK || act == Act.RECOVER)) roar();
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level().isClientSide) return;
        releasePrey();
        setMode(LAND);
        stopTriggeredAnim("attack", null);
    }

    /** It plays its 3 s death and lies still for a moment before it goes up in smoke. */
    @Override
    protected void tickDeath() {
        if (++deathTime >= DEATH_TICKS && !level().isClientSide && !isRemoved()) {
            level().broadcastEntityEvent(this, (byte) 60);
            remove(RemovalReason.KILLED);
        }
    }

    // ------------------------------------------------------------------ sounds

    @Override
    @Nullable
    protected SoundEvent getAmbientSound() {
        return act == Act.SLEEP ? null : SoundEvents.PHANTOM_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENDER_DRAGON_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.RAVAGER_DEATH;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.RAVAGER_STEP, 0.8f, 0.8f);
    }

    @Override
    public float getVoicePitch() {
        return 0.6f + getRandom().nextFloat() * 0.1f;
    }

    @Override
    protected float getSoundVolume() {
        return 2.0f;
    }

    // ------------------------------------------------------------------ save

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putByte("Mode", mode());
        tag.putBoolean("Fled", fled);
        tag.putBoolean("Asleep", act == Act.SLEEP);
        if (act == Act.FLEE && roost != null) tag.put("Roost", NbtUtils.writeBlockPos(roost));
        if (phaseOpener != null) tag.putString("PhaseOpener", phaseOpener.name());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setMode((byte) Mth.clamp(tag.getByte("Mode"), LAND, WATER));
        surface = getY() + SWIM_DEPTH;
        fled = tag.getBoolean("Fled");
        if (tag.getBoolean("Asleep")) {
            pose(POSE_SLEEP);
            setAct(Act.SLEEP);
        }
        NbtUtils.readBlockPos(tag, "Roost").ifPresent(pos -> {
            roost = pos;
            setAct(Act.FLEE);
        });
        for (Attack a : Attack.values()) if (a.name().equals(tag.getString("PhaseOpener"))) phaseOpener = a;
        applyStats();
    }

    // ------------------------------------------------------------------ GeckoLib

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "movement", 4, state -> {
            state.getController().setAnimationSpeed(1.0);
            if (isDeadOrDying()) return state.setAndContinue(DEATH);
            if (down().compareTo(Down.TOPPLE) >= 0) return state.setAndContinue(DOWNED);
            RawAnimation animation = switch (pose()) {
                case POSE_STUCK -> STUCK;
                case POSE_HOVER -> HOVER;
                case POSE_SNATCH -> SNATCH;
                case POSE_BREACH -> BREACH;
                case POSE_DRINK -> DRINK;
                case POSE_SLEEP -> SLEEP;
                default -> null;
            };
            if (animation != null) return state.setAndContinue(animation);
            if (mode() == AIR) return state.setAndContinue(FLY);
            if (mode() == WATER) return state.setAndContinue(SWIM);
            if (walkSpeed < 0.012) return state.setAndContinue(IDLE);
            // the feet keep pace with the ground
            state.getController().setAnimationSpeed(Mth.clamp(walkSpeed * 20 / WALK_ANIM_SPEED, 0.5, 4.0));
            return state.setAndContinue(WALK);
        }));
        // attacks play over the movement: some move the whole body, some only the neck or the tail
        AnimationController<GaleDarter> attack = new AnimationController<>(this, "attack", 2, state ->
                pose() == POSE_CHARGE ? state.setAndContinue(CHARGE) : PlayState.STOP);
        for (String name : new String[]{"roar", "flinch", "snap", "sweep_right", "sweep_left", "wave", "blast", "charge_ready", "takeoff", "gust", "topple", "get_up"}) {
            attack.triggerableAnim(name, RawAnimation.begin().thenPlay(A + name));
        }
        controllers.add(attack);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
