package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.PupaEggBlock;
import com.joyg63tk.jginfest.registry.ModBlocks;
import com.joyg63tk.jginfest.registry.ModItems;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.hive.HiveWorkers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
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
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;


/**
 * A hive's worker: small, never fights, runs from players. Workers are the hive's population brought to life:
 * the hive core hatches them while the hive is awake, and a worker whose hive goes to sleep or unloads goes
 * back "inside" (it is removed but still counted). Only a worker that is killed lowers the hive's count.
 * <p>
 * Workers open hive doors as they walk up to them, walk through cobwebs, and like all arthropods shrug off the hive's magma
 * floors, lava and fire blocks, though fire from a player's weapon still burns them. A player carrying a
 * Royal Pheromone Gland does not scare them, so they keep working around that player.
 */
public abstract class HiveWorker extends PathfinderMob implements GeoEntity, HiveDweller {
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
    /** A wild arthropod its hive claimed at spawn: not in the hive's count (see {@link HiveDweller#claimForHive}). */
    private boolean claimed;

    /** The room the worker keeps to (Grazers their pen, Repletes their stash), or null to roam the whole hive. */
    @Nullable
    private BlockPos home;
    private int homeRadius;

    protected HiveWorker(EntityType<? extends HiveWorker> type, Level level, String animationPrefix) {
        this(type, level, animationPrefix, "work");
    }

    /** @param workAnimation the name of the animation played while {@link #isWorking()} (looped) */
    protected HiveWorker(EntityType<? extends HiveWorker> type, Level level, String animationPrefix, String workAnimation) {
        super(type, level);
        this.idle = RawAnimation.begin().thenLoop("animation." + animationPrefix + ".idle");
        this.walk = RawAnimation.begin().thenLoop("animation." + animationPrefix + ".walk");
        this.work = RawAnimation.begin().thenLoop("animation." + animationPrefix + "." + workAnimation);
        this.xpReward = 2;
        setPersistenceRequired();
        // Arthropods are at home on the hive's magma floors.
        setPathfindingMalus(PathType.DAMAGE_FIRE, 0f);
        setPathfindingMalus(PathType.DANGER_FIRE, 0f);
    }

    @Override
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
    @Override
    public void bindToHive(BlockPos core) {
        this.hiveCore = core.immutable();
        this.adopted = true;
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

    /** The worker's hive core, if its chunk is loaded. */
    @Nullable
    public HiveCoreBlockEntity core() {
        if (hiveCore == null || !level().isLoaded(hiveCore)) return null;
        return level().getBlockEntity(hiveCore) instanceof HiveCoreBlockEntity core ? core : null;
    }

    /** Keeps the worker within {@code radius} blocks of {@code center} (its home room). */
    public void setHome(BlockPos center, int radius) {
        this.home = center.immutable();
        this.homeRadius = radius;
        restrictTo(home, radius);
    }

    /**
     * The worker leaves its hive for good (a Grazer led away by a player): the hive counts one fewer, as if it had
     * died, and the worker stays in the world with no hive and no home room.
     */
    protected void leaveHive() {
        if (!(level() instanceof ServerLevel level) || hiveCore == null) return;
        HiveCoreBlockEntity core = core();
        if (!claimed) {
            if (core != null) core.forget(kind(), getUUID());
            HiveWorkers.onDied(level, hiveCore, kind());
        }
        hiveCore = null;
        claimed = false;
        home = null;
        clearRestriction();
    }

    /** A Weaver called out to a rebuild site; other workers ignore it. */
    public void sendOnErrand(BlockPos site) {}

    private void checkHive(ServerLevel level) {
        switch (HiveMobs.checkHive(level, this, hiveCore, adopted, claimed)) {
            case ADOPTED -> adopted = true;
            case GO_INSIDE -> discard();
            case ORPHANED -> { // the hive was eradicated: its workers scatter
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

    // ------------------------------------------------------------------ AI

    @Override
    protected PathNavigation createNavigation(Level level) {
        return HiveMobs.navigation(this, level);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.6));
        int flee = InfestationConfig.FLEE_DISTANCE.get();
        if (flee > 0 && fleesPlayers()) {
            goalSelector.addGoal(2, new AvoidEntityGoal<>(this, Player.class, flee, 1.2, 1.5, HiveWorker::scaresWorkers));
        }
        registerWorkGoals();
        goalSelector.addGoal(6, new MoveTowardsRestrictionGoal(this, 0.9));
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
    }

    /** Adds the kind's work goals, at priorities 3 to 6. */
    protected abstract void registerWorkGoals();

    /** Whether the worker runs from players (all but the slow Repletes do). */
    protected boolean fleesPlayers() {
        return true;
    }

    /** Players make workers flee, unless they carry a Royal Pheromone Gland (or are in creative or spectator). */
    public static boolean scaresWorkers(LivingEntity entity) {
        return HiveMobs.isIntruder(entity);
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
        HiveMobs.raiseAlarm(this, attacker, ALARM_RANGE);
    }

    // ------------------------------------------------------------------ pupae

    /**
     * A Worker Pupa used on the worker becomes an egg beside it that hatches into the same kind (see
     * {@link PupaEggBlock}). Hive arthropods cannot be bred; this is how players grow their livestock.
     */
    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        PupaEggBlock.Hatchling kind = PupaEggBlock.Hatchling.of(getType());
        if (!held.is(ModItems.WORKER_PUPA.get()) || kind == null) return super.mobInteract(player, hand);
        if (level().isClientSide) return InteractionResult.SUCCESS;
        BlockPos spot = eggSpot();
        if (spot == null) return InteractionResult.FAIL;
        level().setBlock(spot, ModBlocks.PUPA_EGG.get().defaultBlockState().setValue(PupaEggBlock.KIND, kind), Block.UPDATE_ALL);
        level().playSound(null, spot, SoundEvents.FROGSPAWN_PLACE, SoundSource.NEUTRAL, 1.0f, 1.0f);
        if (!player.getAbilities().instabuild) held.shrink(1);
        return InteractionResult.CONSUME;
    }

    /** A free spot on solid ground next to the worker for an egg, or null if there is none. */
    @Nullable
    private BlockPos eggSpot() {
        BlockPos at = blockPosition();
        for (int r = 1; r <= 2; r++) {
            for (int dy = 0; dy >= -1; dy--) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        BlockPos p = at.offset(dx, dy, dz);
                        if (level().getBlockState(p).canBeReplaced()
                                && ModBlocks.PUPA_EGG.get().defaultBlockState().canSurvive(level(), p)) return p;
                    }
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ hazards

    /** The hive's own hazards don't hurt arthropods: magma floors, lava and fire blocks. */
    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (HiveMobs.isHiveHazard(source)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public void baseTick() {
        super.baseTick();
        HiveMobs.clearHiveFire(this);
    }

    @Override
    public void makeStuckInBlock(BlockState state, Vec3 motionMultiplier) {
        if (state.getBlock() instanceof WebBlock) return; // arthropods walk through webs (trap webs too)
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
        if (claimed) tag.putBoolean("Claimed", true);
        if (home != null) {
            tag.putLong("Home", home.asLong());
            tag.putInt("HomeRadius", homeRadius);
        }
        tag.putInt("Cargo", cargo());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        hiveCore = tag.contains("HiveCore") ? BlockPos.of(tag.getLong("HiveCore")) : null;
        claimed = hiveCore != null && tag.getBoolean("Claimed");
        adopted = false;
        if (tag.contains("Home")) setHome(BlockPos.of(tag.getLong("Home")), tag.getInt("HomeRadius"));
        setCargo(tag.getInt("Cargo"));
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
        controllers.add(new AnimationController<>(this, "movement", 4,
                state -> state.setAndContinue(isWorking() ? work : HiveMobs.isWalking(state) ? walk : idle)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
