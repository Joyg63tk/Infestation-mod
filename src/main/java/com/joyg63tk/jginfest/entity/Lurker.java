package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.LurkerBurrowBlock;
import com.joyg63tk.jginfest.hive.HiveWorkers;
import com.joyg63tk.jginfest.registry.ModBlocks;
import com.joyg63tk.jginfest.registry.ModTags;
import com.joyg63tk.jginfest.siege.Breach;
import com.joyg63tk.jginfest.siege.HullDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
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
 * The Lurker, a trapdoor spider that ambushes from a burrow in a wall. It fills the spider's role.
 * <p>
 * Hidden, it sits inside its burrow ({@link LurkerBurrowBlock}): the wall shows only a faint trapdoor outline, and the
 * Lurker can't be seen, hit or bumped into. When an intruder comes within triggerRange of the burrow, or someone hits
 * or breaks the trapdoor, it bursts out (the trapdoor becomes a black hole), slams its front legs down on its prey
 * (attackDamage times ambushMultiplier, plus Slowness) and chases and bites it, away from the burrow, out to
 * chaseRange. Once its health falls to retreatHealth it runs back to the burrow, backs in and hides, and heals while
 * it rests there. It also goes home when it loses its prey.
 * <p>
 * A Lurker without a burrow (fresh from a spawn egg, a hive or a wild spawn, or one whose burrow was broken) looks
 * for a spot by a wall nearby and digs one. Hives keep a few in their population (lurkers.perTier).
 */
public class Lurker extends Monster implements GeoEntity, HiveDweller {
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.lurker.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.lurker.walk");
    private static final RawAnimation AMBUSH = RawAnimation.begin().thenPlay("animation.lurker.ambush");
    private static final RawAnimation BITE = RawAnimation.begin().thenPlay("animation.lurker.bite");
    private static final RawAnimation RETREAT = RawAnimation.begin().thenPlayAndHold("animation.lurker.retreat");

    /** True while it hides inside its burrow: not drawn, not hittable, no collision. */
    private static final EntityDataAccessor<Boolean> HIDDEN = SynchedEntityData.defineId(Lurker.class, EntityDataSerializers.BOOLEAN);

    /** Animation lengths and key moments, in ticks (from lurker.animation.json). */
    private static final int AMBUSH_LENGTH = 22, AMBUSH_LEAP = 5, AMBUSH_SLAM = 10;
    private static final int BITE_LENGTH = 18, BITE_HIT = 9, BITE_COOLDOWN = 26;
    private static final int RETREAT_LENGTH = 16;
    /** How far past its hitbox its fangs and front legs reach. */
    private static final double MELEE_REACH = 1.3;
    /** How far from its eyes its fangs reach a block in its way. */
    private static final double BLOCK_REACH = 2.0;
    private static final int HIVE_CHECK_EVERY = 20;
    private static final double ALARM_RANGE = 12;
    /** How far it looks for a wall to dig a burrow into. */
    private static final int BURROW_SEARCH = 8;

    private enum Mode { HIDDEN, EMERGING, HUNTING, RETURNING, ENTERING }

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Nullable
    private BlockPos hiveCore;
    private boolean adopted;
    private boolean claimed;
    /** The burrow it owns, or null while it has none. */
    @Nullable
    private BlockPos burrow;
    private Mode mode = Mode.HUNTING;
    private int modeTicks;
    /** Ticks it has been unable to reach home; it digs a new burrow where it is after a while. */
    private int stuck;

    public Lurker(EntityType<? extends Lurker> type, Level level) {
        super(type, level);
        this.xpReward = 6;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 22)
                .add(Attributes.ARMOR, 2)
                .add(Attributes.ATTACK_DAMAGE, 4)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 24)
                .add(Attributes.STEP_HEIGHT, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(HIDDEN, false);
    }

    public boolean isHidden() {
        return entityData.get(HIDDEN);
    }

    @Override
    public HiveWorkers.Kind kind() {
        return HiveWorkers.Kind.LURKER;
    }

    /** Applies the [lurker] config: health, armor, damage and speed. */
    private void applyStats() {
        AttributeInstance health = getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            float share = getMaxHealth() > 0 ? getHealth() / getMaxHealth() : 1f;
            health.setBaseValue(InfestationConfig.LURKER_HEALTH.get());
            setHealth(Math.max(1f, share * getMaxHealth()));
        }
        setBase(Attributes.ARMOR, InfestationConfig.LURKER_ARMOR.get());
        setBase(Attributes.ATTACK_DAMAGE, InfestationConfig.LURKER_DAMAGE.get());
        setBase(Attributes.MOVEMENT_SPEED, InfestationConfig.LURKER_SPEED.get());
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
    }

    @Override
    public void claimForHive(BlockPos core) {
        this.hiveCore = core.immutable();
        this.claimed = true;
        this.adopted = true;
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
            case GO_INSIDE -> discard();
            case ORPHANED -> {
                hiveCore = null;
                claimed = false;
            }
            case STAY -> {}
        }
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

    /** Killed, or gone back inside its hive: its burrow goes with it. */
    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && !level().isClientSide) dropBurrow();
        super.remove(reason);
    }

    private void dropBurrow() {
        if (burrow != null && level().getBlockState(burrow).is(ModBlocks.LURKER_BURROW.get())) {
            BlockPos pos = burrow;
            burrow = null; // so the burrow's removal does not rouse us
            level().removeBlock(pos, false);
        }
        burrow = null;
    }

    // ------------------------------------------------------------------ burrow

    /**
     * Someone hit or broke the burrow at {@code pos}: its Lurker, if it is hidden there, bursts out (at the player who
     * hit it, if they are fair game).
     */
    public static void rouse(ServerLevel level, BlockPos pos, @Nullable Player by) {
        for (Lurker lurker : level.getEntitiesOfClass(Lurker.class, new AABB(pos).inflate(2.5),
                l -> pos.equals(l.burrow) && l.mode == Mode.HIDDEN)) {
            LivingEntity target = by != null && HiveMobs.isIntruder(by) ? by : null;
            lurker.emerge(target);
        }
    }

    /** Whether a Lurker still owns the burrow at {@code pos}. */
    public static boolean hasOwner(ServerLevel level, BlockPos pos) {
        double r = InfestationConfig.LURKER_CHASE_RANGE.get() + 16;
        return !level.getEntitiesOfClass(Lurker.class, new AABB(pos).inflate(r), l -> pos.equals(l.burrow)).isEmpty();
    }

    private Direction burrowFacing() {
        BlockState state = burrow == null ? null : level().getBlockState(burrow);
        return state != null && state.is(ModBlocks.LURKER_BURROW.get()) ? state.getValue(LurkerBurrowBlock.FACING) : Direction.NORTH;
    }

    private boolean burrowIntact() {
        return burrow != null && level().getBlockState(burrow).is(ModBlocks.LURKER_BURROW.get());
    }

    private void setBurrowOpen(boolean open) {
        if (!burrowIntact()) return;
        BlockState state = level().getBlockState(burrow);
        if (state.getValue(LurkerBurrowBlock.OPEN) != open) level().setBlock(burrow, state.setValue(LurkerBurrowBlock.OPEN, open), Block.UPDATE_ALL);
    }

    /** Where it stands to come out of, or go into, its burrow: the middle of the burrow block, nudged off the wall. */
    private Vec3 doorstep() {
        Direction f = burrowFacing();
        return Vec3.atBottomCenterOf(burrow).add(f.getStepX() * 0.2, 0, f.getStepZ() * 0.2);
    }

    /**
     * Digs a burrow by a wall near where it stands: a free spot with a solid floor and headroom, against a solid wall
     * that is not a hive door or the core. True if it found one.
     */
    private boolean digBurrow(ServerLevel level) {
        BlockPos here = blockPosition();
        BlockState burrowState = ModBlocks.LURKER_BURROW.get().defaultBlockState();
        for (int attempt = 0; attempt < 24; attempt++) {
            BlockPos p = here.offset(random.nextInt(BURROW_SEARCH * 2 + 1) - BURROW_SEARCH, random.nextInt(5) - 2,
                    random.nextInt(BURROW_SEARCH * 2 + 1) - BURROW_SEARCH);
            BlockState at = level.getBlockState(p);
            if (!(at.isAir() || (at.canBeReplaced() && at.getFluidState().isEmpty()))) continue;
            if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) continue;
            if (!level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) continue;
            if (hasRestriction() && !isWithinRestriction(p)) continue;
            Direction d = Direction.Plane.HORIZONTAL.getRandomDirection(random);
            for (int k = 0; k < 4; k++, d = d.getClockWise()) {
                BlockPos wall = p.relative(d);
                BlockState w = level.getBlockState(wall);
                if (level.getBlockEntity(wall) != null || w.is(ModBlocks.HIVE_DOOR.get()) || !w.isCollisionShapeFullBlock(level, wall)) continue;
                Direction facing = d.getOpposite();
                if (!LurkerBurrowBlock.wallHolds(level, p, facing)) continue;
                level.setBlock(p, burrowState.setValue(LurkerBurrowBlock.FACING, facing).setValue(LurkerBurrowBlock.OPEN, true), Block.UPDATE_ALL);
                burrow = p.immutable();
                return true;
            }
        }
        return false;
    }

    /** Goes inside: hidden, still, out of reach; the trapdoor closes behind it. */
    private void hide() {
        if (!burrowIntact()) {
            setMode(Mode.HUNTING);
            return;
        }
        Vec3 spot = Vec3.atBottomCenterOf(burrow);
        moveTo(spot.x, spot.y, spot.z, burrowFacing().toYRot(), 0f);
        setDeltaMovement(Vec3.ZERO);
        getNavigation().stop();
        setTarget(null);
        setMode(Mode.HIDDEN);
        entityData.set(HIDDEN, true);
        noPhysics = true;
        setBurrowOpen(false);
        playSound(SoundEvents.WOOL_PLACE, 0.6f, 0.6f);
    }

    /** Bursts out of the burrow, at {@code target} if it has one. */
    private void emerge(@Nullable LivingEntity target) {
        if (mode != Mode.HIDDEN) return;
        noPhysics = false;
        entityData.set(HIDDEN, false);
        if (burrowIntact()) {
            Vec3 out = doorstep();
            float yaw = target != null
                    ? (float) (Mth.atan2(target.getZ() - out.z, target.getX() - out.x) * Mth.RAD_TO_DEG) - 90f
                    : burrowFacing().toYRot();
            moveTo(out.x, out.y, out.z, yaw, 0f);
            yBodyRot = yHeadRot = yaw;
            setBurrowOpen(true);
        }
        if (target != null) setTarget(target);
        setMode(Mode.EMERGING);
        triggerAnim("attack", "ambush");
        playSound(SoundEvents.SPIDER_AMBIENT, 1.2f, 0.6f);
    }

    private void setMode(Mode mode) {
        this.mode = mode;
        this.modeTicks = 0;
    }

    // ------------------------------------------------------------------ hidden state

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (mode != Mode.HIDDEN) return;
        // Hidden: its goals stand idle. It rests, heals and listens for prey walking past.
        ServerLevel level = (ServerLevel) level();
        setDeltaMovement(Vec3.ZERO);
        if (!burrowIntact()) {
            emerge(null);
            return;
        }
        if (tickCount % 20 == 0 && getHealth() < getMaxHealth()) heal(InfestationConfig.LURKER_HIDDEN_HEAL.get().floatValue());
        if ((tickCount + getId()) % 5 == 0) {
            double r = InfestationConfig.LURKER_TRIGGER_RANGE.get();
            Vec3 c = Vec3.atCenterOf(burrow);
            Player prey = level.getNearestPlayer(c.x, c.y, c.z, r,
                    e -> e instanceof Player p && HiveMobs.isIntruder(p) && canAttack(p) && hasLineOfSightFrom(c, p));
            if (prey != null) emerge(prey);
        }
    }

    private boolean hasLineOfSightFrom(Vec3 from, Entity to) {
        return level().clip(new net.minecraft.world.level.ClipContext(from, to.getEyePosition(),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, this))
                .getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    @Override
    public boolean isPickable() {
        return !isHidden() && super.isPickable();
    }

    @Override
    public boolean isPushable() {
        return !isHidden() && mode != Mode.EMERGING && super.isPushable();
    }

    @Override
    public boolean canBeCollidedWith() {
        return !isHidden() && super.canBeCollidedWith();
    }

    @Override
    public boolean isAttackable() {
        return !isHidden() && super.isAttackable();
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        return !isHidden() && super.canBeSeenAsEnemy();
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (isHidden() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        if (HiveMobs.isHiveHazard(source)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public void travel(Vec3 input) {
        if (isHidden()) {
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        super.travel(input);
    }

    @Override
    public boolean isInWall() {
        return !isHidden() && mode != Mode.EMERGING && mode != Mode.ENTERING && super.isInWall();
    }

    // ------------------------------------------------------------------ AI

    @Override
    protected PathNavigation createNavigation(Level level) {
        return HiveMobs.navigation(this, level);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new LurkerGoal());
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 10f));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
    }

    private boolean fleeing() {
        return getHealth() <= getMaxHealth() * InfestationConfig.LURKER_RETREAT_HEALTH.get();
    }

    private double edgeDistance(LivingEntity t) {
        return Math.max(0, distanceTo(t) - (getBbWidth() + t.getBbWidth()) / 2);
    }

    private boolean inFront(LivingEntity t, double halfAngle) {
        double dx = t.getX() - getX(), dz = t.getZ() - getZ();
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

    /** Everything it does out of its burrow: the ambush, the chase and bites, and the run home. */
    private final class LurkerGoal extends Goal {
        private int biteTicks = -1;
        private int cooldown;
        private int lostTicks;
        /** The block the bite in hand is aimed at, when it is biting through a hull or wall instead of its prey. */
        @Nullable
        private Breach.Obstacle biteBlock;
        private final Breach.Tracker breach = new Breach.Tracker(Lurker.this, BLOCK_REACH);

        LurkerGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            return mode != Mode.HIDDEN;
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void stop() {
            biteTicks = -1;
            biteBlock = null;
            breach.reset();
            getNavigation().stop();
        }

        @Override
        public void tick() {
            modeTicks++;
            if (cooldown > 0) cooldown--;
            ServerLevel level = (ServerLevel) level();
            switch (mode) {
                case EMERGING -> emerging();
                case HUNTING -> hunting(level);
                case RETURNING -> returning(level);
                case ENTERING -> {
                    getNavigation().stop();
                    if (modeTicks >= RETREAT_LENGTH) hide();
                }
                case HIDDEN -> {}
            }
        }

        private void emerging() {
            getNavigation().stop();
            LivingEntity t = getTarget();
            if (t != null && t.isAlive()) {
                turnTowards(t, 20f);
                if (modeTicks == AMBUSH_LEAP) {
                    // The leap out carries it a little way towards its prey.
                    Vec3 d = new Vec3(t.getX() - getX(), 0, t.getZ() - getZ());
                    double len = d.length();
                    if (len > 1.2) setDeltaMovement(d.scale(Math.min(0.55, (len - 1.0) * 0.18) / len).add(0, 0.28, 0));
                }
                if (modeTicks == AMBUSH_SLAM) slam(t);
            }
            if (modeTicks >= AMBUSH_LENGTH) setMode(Mode.HUNTING);
        }

        /** The ambush: front legs slam down on the prey. It hurts and slows. */
        private void slam(LivingEntity t) {
            if (edgeDistance(t) > MELEE_REACH + 0.6) {
                playSound(SoundEvents.PLAYER_ATTACK_NODAMAGE, 1.0f, 0.6f);
                return;
            }
            float damage = (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * InfestationConfig.LURKER_AMBUSH_MULTIPLIER.get());
            playSound(SoundEvents.SPIDER_STEP, 1.2f, 0.5f);
            if (t.hurt(damageSources().mobAttack(Lurker.this), damage)) {
                int seconds = InfestationConfig.LURKER_SLOW_SECONDS.get();
                if (seconds > 0) t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, seconds * 20,
                        InfestationConfig.LURKER_SLOW_LEVEL.get() - 1), Lurker.this);
                setLastHurtMob(t);
            }
        }

        private void hunting(ServerLevel level) {
            LivingEntity t = getTarget();
            if (biteTicks >= 0) {
                getNavigation().stop();
                if (biteBlock != null) turnTowards(biteBlock.point().x, biteBlock.point().z, 6f);
                else if (t != null) turnTowards(t, 6f);
                biteTicks++;
                if (biteTicks == BITE_HIT) {
                    if (biteBlock != null) biteBlock(level, biteBlock);
                    else bite(t);
                }
                if (biteTicks >= BITE_LENGTH) {
                    biteTicks = -1;
                    biteBlock = null;
                }
                return;
            }
            if (burrow == null && modeTicks % 40 == 1) digBurrow(level);
            if (fleeing() && burrow != null) {
                goHome();
                return;
            }
            boolean valid = t != null && t.isAlive() && canAttack(t);
            if (valid && burrow != null && t.distanceToSqr(Vec3.atCenterOf(burrow)) > sq(InfestationConfig.LURKER_CHASE_RANGE.get())) valid = false;
            if (!valid) {
                if (++lostTicks > 40) {
                    setTarget(null);
                    if (burrow != null) goHome();
                    else if (modeTicks % 40 == 0) digBurrow(level);
                }
                return;
            }
            lostTicks = 0;
            getLookControl().setLookAt(t, 30f, 30f);
            turnTowards(t, 14f);
            // Prey inside a vehicle, or behind a wall it can't get past: it bites through.
            Breach.Obstacle wall = breach.update(t);
            if (wall != null) {
                Vec3 p = wall.point();
                turnTowards(p.x, p.z, 14f);
                if (breach.inReach(wall)) {
                    getNavigation().stop();
                    if (cooldown <= 0) {
                        biteBlock = wall;
                        biteTicks = 0;
                        cooldown = BITE_COOLDOWN;
                        triggerAnim("attack", "bite");
                    }
                } else if (getNavigation().isDone() || tickCount % 8 == 0) {
                    getNavigation().moveTo(p.x, p.y, p.z, 1.2);
                }
                return;
            }
            double gap = edgeDistance(t);
            if (gap <= MELEE_REACH && cooldown <= 0 && inFront(t, 50)) {
                biteTicks = 0;
                cooldown = BITE_COOLDOWN;
                getNavigation().stop();
                triggerAnim("attack", "bite");
                return;
            }
            if (gap > MELEE_REACH * 0.5 && (getNavigation().isDone() || tickCount % 8 == 0)) getNavigation().moveTo(t, 1.2);
        }

        private void biteBlock(ServerLevel level, Breach.Obstacle block) {
            playSound(SoundEvents.SPIDER_AMBIENT, 1.0f, 1.3f);
            float damage = (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * InfestationConfig.LURKER_BITE_MULTIPLIER.get()
                    * InfestationConfig.LURKER_BITE_HULL_MULTIPLIER.get());
            HullDamage.hit(level, block.pos(), damage, Lurker.this);
        }

        private void bite(@Nullable LivingEntity t) {
            if (t == null || !t.isAlive() || edgeDistance(t) > MELEE_REACH + 0.6 || !inFront(t, 65)) {
                playSound(SoundEvents.PLAYER_ATTACK_NODAMAGE, 1.0f, 0.6f);
                return;
            }
            playSound(SoundEvents.SPIDER_AMBIENT, 1.0f, 1.3f);
            float damage = (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * InfestationConfig.LURKER_BITE_MULTIPLIER.get());
            if (t.hurt(damageSources().mobAttack(Lurker.this), damage)) setLastHurtMob(t);
        }

        private void goHome() {
            setMode(Mode.RETURNING);
            stuck = 0;
            getNavigation().stop();
        }

        private void returning(ServerLevel level) {
            if (!burrowIntact()) {
                burrow = null;
                setMode(Mode.HUNTING);
                return;
            }
            Vec3 door = doorstep();
            double d2 = distanceToSqr(door.x, getY(), door.z);
            // Healthy again on the way home with prey close: turn back and fight.
            LivingEntity t = getTarget();
            if (!fleeing() && t != null && t.isAlive() && edgeDistance(t) < 3) {
                setMode(Mode.HUNTING);
                return;
            }
            if (d2 < 0.8 * 0.8 && Math.abs(getY() - door.y) < 1.0) {
                // Back in: face out of the burrow and scuttle backwards into it.
                getNavigation().stop();
                moveTo(door.x, door.y, door.z, burrowFacing().toYRot(), 0f);
                yBodyRot = yHeadRot = getYRot();
                setDeltaMovement(Vec3.ZERO);
                setMode(Mode.ENTERING);
                triggerAnim("attack", "retreat");
                return;
            }
            if (getNavigation().isDone() || tickCount % 10 == 0) {
                double speed = fleeing() ? 1.35 : 1.0;
                if (!getNavigation().moveTo(door.x, door.y, door.z, speed)) stuck += 10;
            }
            if (++stuck > 400) {
                // It can't get home: give the old burrow up and dig a new one where it is.
                dropBurrow();
                digBurrow(level);
                setMode(Mode.HUNTING);
            }
        }
    }

    private static double sq(double v) {
        return v * v;
    }

    // ------------------------------------------------------------------ damage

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
    public void aiStep() {
        super.aiStep();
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
    @Nullable
    protected SoundEvent getAmbientSound() {
        return isHidden() ? null : SoundEvents.SPIDER_AMBIENT;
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
        playSound(SoundEvents.SPIDER_STEP, 0.3f, 0.9f);
    }

    @Override
    public float getVoicePitch() {
        return 0.7f + getRandom().nextFloat() * 0.15f;
    }

    // ------------------------------------------------------------------ save

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (hiveCore != null) tag.putLong("HiveCore", hiveCore.asLong());
        if (claimed) tag.putBoolean("Claimed", true);
        if (burrow != null) tag.putLong("Burrow", burrow.asLong());
        tag.putBoolean("Hidden", mode == Mode.HIDDEN);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        hiveCore = tag.contains("HiveCore") ? BlockPos.of(tag.getLong("HiveCore")) : null;
        claimed = hiveCore != null && tag.getBoolean("Claimed");
        burrow = tag.contains("Burrow") ? BlockPos.of(tag.getLong("Burrow")) : null;
        adopted = false;
        if (hiveCore != null && !claimed) setPersistenceRequired();
        applyStats();
        if (tag.getBoolean("Hidden") && burrow != null) {
            mode = Mode.HIDDEN;
            entityData.set(HIDDEN, true);
            noPhysics = true;
        }
    }

    // ------------------------------------------------------------------ GeckoLib

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "movement", 3, state -> {
            if (isHidden()) return PlayState.STOP;
            return state.setAndContinue(HiveMobs.isWalking(state) ? WALK : IDLE);
        }));
        controllers.add(new AnimationController<>(this, "attack", 0, state -> PlayState.STOP)
                .triggerableAnim("ambush", AMBUSH)
                .triggerableAnim("bite", BITE)
                .triggerableAnim("retreat", RETREAT));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
