package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.entity.ai.HiveWalkNodeEvaluator;
import com.joyg63tk.jginfest.hive.HiveAwake;
import com.joyg63tk.jginfest.hive.HiveWorkers;
import com.joyg63tk.jginfest.registry.ModItems;
import com.joyg63tk.jginfest.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Set;

/**
 * A hive's worker: small, never fights, runs from players. Workers are the hive's population brought to life:
 * the hive core hatches them while the hive is awake, and a worker whose hive goes to sleep or unloads goes
 * back "inside" (it is removed but still counted). Only a worker that is killed lowers the hive's count.
 * <p>
 * Workers walk through closed hive doors and cobwebs, and like all arthropods shrug off the hive's magma
 * floors, lava and fire blocks, though fire from a player's weapon still burns them. A player carrying a
 * Royal Pheromone Gland does not scare them, so they keep working around that player.
 */
public abstract class HiveWorker extends PathfinderMob implements GeoEntity, HiveBound {
    private static final EntityDataAccessor<Boolean> WORKING = SynchedEntityData.defineId(HiveWorker.class, EntityDataSerializers.BOOLEAN);
    /** What the worker carries, for the model: 0 nothing; the meaning of other values is up to the kind. */
    private static final EntityDataAccessor<Integer> CARGO = SynchedEntityData.defineId(HiveWorker.class, EntityDataSerializers.INT);
    /** Ticks between checks that the worker's hive is still there and awake. */
    private static final int HIVE_CHECK_EVERY = 20;
    /** Hive members within this range come to a worker's defence when a player hurts it. */
    private static final double ALARM_RANGE = 16;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final RawAnimation idle, walk, work;

    @Nullable
    private BlockPos hiveCore;
    /** Signed in with its hive core since it was loaded or hatched. */
    private boolean adopted;

    protected HiveWorker(EntityType<? extends HiveWorker> type, Level level, String animationPrefix) {
        super(type, level);
        this.idle = RawAnimation.begin().thenLoop("animation." + animationPrefix + ".idle");
        this.walk = RawAnimation.begin().thenLoop("animation." + animationPrefix + ".walk");
        this.work = RawAnimation.begin().thenLoop("animation." + animationPrefix + ".work");
        this.xpReward = 2;
        setPersistenceRequired();
        // Arthropods are at home on the hive's magma floors.
        setPathfindingMalus(PathType.DAMAGE_FIRE, 0f);
        setPathfindingMalus(PathType.DANGER_FIRE, 0f);
    }

    public abstract HiveWorkers.Kind kind();

    public static AttributeSupplier.Builder createWorkerAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 10)
                .add(Attributes.ARMOR, 0)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.FOLLOW_RANGE, 48)
                .add(Attributes.STEP_HEIGHT, 1.0);
    }

    /** Applies the [workers] config: health, armor and speed. */
    protected abstract void applyStats();

    protected void setStats(double health, double armor, double speed) {
        AttributeInstance h = getAttribute(Attributes.MAX_HEALTH);
        if (h != null) {
            float share = getMaxHealth() > 0 ? getHealth() / getMaxHealth() : 1f;
            h.setBaseValue(health);
            setHealth(Math.max(1f, share * getMaxHealth()));
        }
        setBase(Attributes.ARMOR, armor);
        setBase(Attributes.MOVEMENT_SPEED, speed);
    }

    private void setBase(Holder<Attribute> attribute, double value) {
        AttributeInstance instance = getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(WORKING, false);
        builder.define(CARGO, 0);
    }

    public boolean isWorking() {
        return entityData.get(WORKING);
    }

    public void setWorking(boolean working) {
        entityData.set(WORKING, working);
    }

    public int cargo() {
        return entityData.get(CARGO);
    }

    protected void setCargo(int cargo) {
        entityData.set(CARGO, cargo);
    }

    @Override
    public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(net.minecraft.world.level.ServerLevelAccessor level,
                                                                   net.minecraft.world.DifficultyInstance difficulty,
                                                                   net.minecraft.world.entity.MobSpawnType spawnType,
                                                                   @Nullable net.minecraft.world.entity.SpawnGroupData spawnData) {
        net.minecraft.world.entity.SpawnGroupData data = super.finalizeSpawn(level, difficulty, spawnType, spawnData);
        applyStats();
        setHealth(getMaxHealth());
        return data;
    }

    // ------------------------------------------------------------------ hive link

    /** Makes this worker one of the hive's; called by the core when it hatches the worker. */
    public void bindToHive(BlockPos core) {
        this.hiveCore = core.immutable();
        this.adopted = true;
        applyStats();
        setHealth(getMaxHealth());
    }

    @Override
    @Nullable
    public BlockPos hiveCore() {
        return hiveCore;
    }

    /** The worker's hive core, if its chunk is loaded. */
    @Nullable
    public HiveCoreBlockEntity core() {
        if (hiveCore == null || !level().isLoaded(hiveCore)) return null;
        return level().getBlockEntity(hiveCore) instanceof HiveCoreBlockEntity core ? core : null;
    }

    /** A Weaver called out to a rebuild site; other workers ignore it. */
    public void sendOnErrand(BlockPos site) {}

    /**
     * Keeps the worker in step with its hive: a worker whose hive is asleep or unloaded goes back inside (it
     * is removed, not killed), and one whose hive was destroyed is left on its own.
     */
    private void checkHive(ServerLevel level) {
        if (hiveCore == null) return;
        if (!level.isLoaded(hiveCore)) {
            discard();
            return;
        }
        if (!(level.getBlockEntity(hiveCore) instanceof HiveCoreBlockEntity core)) {
            hiveCore = null; // the hive was eradicated: its workers scatter
            return;
        }
        if (!HiveAwake.isAwake(level, hiveCore)) {
            discard();
            return;
        }
        if (!adopted) {
            if (core.adopt(level, this)) adopted = true;
            else discard();
        }
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel level && hiveCore != null) HiveWorkers.onDied(level, hiveCore, kind());
    }

    // ------------------------------------------------------------------ AI

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new GroundPathNavigation(this, level) {
            @Override
            protected PathFinder createPathFinder(int maxVisitedNodes) {
                this.nodeEvaluator = new HiveWalkNodeEvaluator();
                this.nodeEvaluator.setCanPassDoors(true);
                return new PathFinder(this.nodeEvaluator, maxVisitedNodes);
            }
        };
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.6));
        int flee = InfestationConfig.FLEE_DISTANCE.get();
        if (flee > 0) {
            goalSelector.addGoal(2, new AvoidEntityGoal<>(this, Player.class, flee, 1.2, 1.5, HiveWorker::scaresWorkers));
        }
        registerWorkGoals();
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
    }

    /** Adds the kind's work goals, at priorities 3 to 6. */
    protected abstract void registerWorkGoals();

    /** Players make workers flee, unless they carry a Royal Pheromone Gland (or are in creative or spectator). */
    public static boolean scaresWorkers(LivingEntity entity) {
        if (!(entity instanceof Player player) || player.isCreative() || player.isSpectator()) return false;
        return !player.getInventory().hasAnyOf(Set.of(ModItems.ROYAL_PHEROMONE_GLAND.get()));
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (level() instanceof ServerLevel level && (tickCount + getId()) % HIVE_CHECK_EVERY == 0) checkHive(level);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && source.getEntity() instanceof Player player && !player.isCreative()) raiseAlarm(player);
        return hurt;
    }

    /** A hurt worker calls for help: hostile hive members nearby turn on the attacker. */
    private void raiseAlarm(Player attacker) {
        for (Mob mob : level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(ALARM_RANGE),
                m -> m != this && m instanceof Enemy && m.getType().is(ModTags.HIVE_MEMBERS) && m.getTarget() == null)) {
            mob.setTarget(attacker);
        }
    }

    // ------------------------------------------------------------------ hazards

    /** The hive's own hazards don't hurt arthropods: magma floors, lava and fire blocks. */
    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (source.is(DamageTypes.HOT_FLOOR) || source.is(DamageTypes.LAVA) || source.is(DamageTypes.IN_FIRE)
                || source.is(DamageTypes.CAMPFIRE)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public void baseTick() {
        super.baseTick();
        // Lava and fire blocks don't set a worker alight; a player's fire (Fire Aspect, Flame) still does.
        if (!level().isClientSide && getRemainingFireTicks() > 0 && (isInLava()
                || level().getBlockStatesIfLoaded(getBoundingBox()).anyMatch(s -> s.is(BlockTags.FIRE)))) {
            clearFire();
        }
    }

    @Override
    public void makeStuckInBlock(BlockState state, Vec3 motionMultiplier) {
        if (state.is(Blocks.COBWEB)) return; // arthropods walk through webs
        super.makeStuckInBlock(state, motionMultiplier);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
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
        playSound(SoundEvents.SILVERFISH_STEP, 0.15f, 1.0f);
    }

    @Override
    public float getVoicePitch() {
        return 0.7f + getRandom().nextFloat() * 0.2f;
    }

    @Override
    protected float getSoundVolume() {
        return 0.5f;
    }

    // ------------------------------------------------------------------ save

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (hiveCore != null) tag.putLong("HiveCore", hiveCore.asLong());
        tag.putInt("Cargo", cargo());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        hiveCore = tag.contains("HiveCore") ? BlockPos.of(tag.getLong("HiveCore")) : null;
        adopted = false;
        setCargo(tag.getInt("Cargo"));
        applyStats();
    }

    // ------------------------------------------------------------------ GeckoLib

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "movement", 4,
                state -> state.setAndContinue(isWorking() ? work : state.isMoving() ? walk : idle)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
