package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The hive queen: a huge, slow egg-layer who lives in her chamber in front of the hive core. She is not a
 * fighter by nature, but she crawls after intruders inside her chamber and defends herself with a bite, a
 * wide claw swipe that hits everything in front of her, and an acid spit at range.
 * <p>
 * Killing her sterilizes her hive (see {@link HiveCoreBlockEntity#onQueenKilled}). Her health and bite grow
 * with the hive's tier. Like all arthropods she does not burn, so magma and lava floors do not hurt her.
 */
public class HiveQueen extends Monster implements GeoEntity, HiveBound {
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.hive_queen.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.hive_queen.walk");
    private static final RawAnimation BITE = RawAnimation.begin().thenPlay("animation.hive_queen.bite");
    private static final RawAnimation SWIPE = RawAnimation.begin().thenPlay("animation.hive_queen.claw_swipe");
    private static final RawAnimation SPIT = RawAnimation.begin().thenPlay("animation.hive_queen.acid_spit");

    /** Defaults for the attribute table; the real values come from the [queen] config, see {@link #applyStats}. */
    private static final double BASE_HEALTH = 160, BASE_DAMAGE = 8;
    /** Players closer than this see her health bar. */
    private static final double BOSS_BAR_RANGE = 28;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent bossEvent = new ServerBossEvent(getDisplayName(),
            BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);
    private final Set<ServerPlayer> barViewers = new HashSet<>();

    /** The core of the hive she rules, or null for a queen that was not spawned by a hive (spawn egg). */
    @Nullable
    private BlockPos hiveCore;
    private int hiveTier = 1;

    public HiveQueen(EntityType<? extends HiveQueen> type, Level level) {
        super(type, level);
        this.xpReward = 120;
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, BASE_HEALTH)
                .add(Attributes.ARMOR, 12)
                .add(Attributes.ARMOR_TOUGHNESS, 4)
                .add(Attributes.MOVEMENT_SPEED, 0.14)
                .add(Attributes.ATTACK_DAMAGE, BASE_DAMAGE)
                .add(Attributes.ATTACK_KNOCKBACK, 1.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 24)
                .add(Attributes.STEP_HEIGHT, 1.0);
    }

    // ------------------------------------------------------------------ hive link

    /**
     * Binds her to a hive: she keeps to her chamber around {@code home} and her death sterilizes the hive whose
     * core is at {@code core}.
     */
    public void bindToHive(BlockPos core, BlockPos home, int homeRadius, int tier) {
        this.hiveCore = core.immutable();
        restrictTo(home, homeRadius);
        setHiveTier(tier);
        setHealth(getMaxHealth());
    }

    @Override
    @Nullable
    public BlockPos hiveCore() {
        return hiveCore;
    }

    /** Sets her strength for the hive's tier, keeping the share of health she has left. */
    public void setHiveTier(int tier) {
        hiveTier = Mth.clamp(tier, 1, 5);
        applyStats();
    }

    /** Applies the [queen] config for her hive tier: health, armor, damage and speed. */
    private void applyStats() {
        int extra = hiveTier - 1;
        AttributeInstance health = getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            float share = getMaxHealth() > 0 ? getHealth() / getMaxHealth() : 1f;
            health.setBaseValue(InfestationConfig.QUEEN_BASE_HEALTH.get() + InfestationConfig.QUEEN_HEALTH_PER_TIER.get() * extra);
            setHealth(Math.max(1f, share * getMaxHealth()));
        }
        setBase(Attributes.ATTACK_DAMAGE, InfestationConfig.QUEEN_BASE_DAMAGE.get() + InfestationConfig.QUEEN_DAMAGE_PER_TIER.get() * extra);
        setBase(Attributes.ARMOR, InfestationConfig.QUEEN_ARMOR.get());
        setBase(Attributes.ARMOR_TOUGHNESS, InfestationConfig.QUEEN_ARMOR_TOUGHNESS.get());
        setBase(Attributes.MOVEMENT_SPEED, InfestationConfig.QUEEN_SPEED.get());
    }

    private void setBase(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double value) {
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
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel serverLevel && hiveCore != null) {
            HiveCoreBlockEntity.onQueenKilled(serverLevel, hiveCore, blockPosition());
        }
    }

    // ------------------------------------------------------------------ AI

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new QueenAttackGoal());
        goalSelector.addGoal(5, new MoveTowardsRestrictionGoal(this, 1.0));
        goalSelector.addGoal(7, new RandomStrollGoal(this, 0.8, 240));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 16f));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    /** Her attacks, by animation: which tick of the animation the blow lands on, and how long it runs. */
    private enum Attack {
        BITE("bite", 10, 20, 25),
        SWIPE("claw_swipe", 14, 30, 30),
        SPIT("acid_spit", 13, 32, 70);

        final String anim;
        final int hitTick, length, cooldown;

        Attack(String anim, int hitTick, int length, int cooldown) {
            this.anim = anim;
            this.hitTick = hitTick;
            this.length = length;
            this.cooldown = cooldown;
        }
    }

    /** How far past the edge of her hitbox her jaws and claws reach. */
    private static final double MELEE_REACH = 2.2;
    /** Radius of the claw swipe around her centre, and its half-angle in front of her. */
    private static final double SWIPE_RADIUS = 5.0, SWIPE_HALF_ANGLE = 75;
    /** She spits at targets out of melee reach but closer than this. */
    private static final double SPIT_RANGE = 18;

    private final class QueenAttackGoal extends Goal {
        @Nullable
        private Attack attack;
        private int ticks;
        private int meleeCooldown;
        private int spitCooldown = 40;

        QueenAttackGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = getTarget();
            return t != null && t.isAlive();
        }

        @Override
        public boolean canContinueToUse() {
            return attack != null || canUse();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void stop() {
            attack = null;
            getNavigation().stop();
        }

        @Override
        public void tick() {
            if (meleeCooldown > 0) meleeCooldown--;
            if (spitCooldown > 0) spitCooldown--;
            LivingEntity t = getTarget();
            if (t != null) {
                getLookControl().setLookAt(t, 30f, 30f);
                turnTowards(t);
            }
            if (attack != null) {
                getNavigation().stop();
                ticks++;
                if (ticks == attack.hitTick) land(attack, t);
                if (ticks >= attack.length) attack = null;
                return;
            }
            if (t == null || !t.isAlive()) return;
            double gap = edgeDistance(t);
            if (gap <= MELEE_REACH && meleeCooldown <= 0) {
                begin(swipeTargets().size() >= 2 || getRandom().nextFloat() < 0.35f ? Attack.SWIPE : Attack.BITE);
                return;
            }
            if (gap > MELEE_REACH + 1 && gap < SPIT_RANGE && spitCooldown <= 0 && getSensing().hasLineOfSight(t)) {
                begin(Attack.SPIT);
                return;
            }
            // Crawl after the target, but never out of her chamber.
            if (gap > MELEE_REACH * 0.7 && (!hasRestriction() || isWithinRestriction(t.blockPosition()))) {
                getNavigation().moveTo(t, 1.0);
            } else {
                getNavigation().stop();
            }
        }

        private void begin(Attack a) {
            attack = a;
            ticks = 0;
            getNavigation().stop();
            triggerAnim("attack", a.anim);
            if (a == Attack.SPIT) {
                spitCooldown = a.cooldown;
                meleeCooldown = Math.max(meleeCooldown, 10);
            } else {
                meleeCooldown = a.cooldown;
                spitCooldown = Math.max(spitCooldown, 20);
            }
        }

        private void land(Attack a, @Nullable LivingEntity t) {
            switch (a) {
                case BITE -> {
                    playSound(SoundEvents.EVOKER_FANGS_ATTACK, 1.2f, 0.6f);
                    if (t != null && t.isAlive() && edgeDistance(t) <= MELEE_REACH + 0.8 && inFront(t, 60)) {
                        float damage = (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * InfestationConfig.QUEEN_BITE_MULTIPLIER.get());
                        if (t.hurt(damageSources().mobAttack(HiveQueen.this), damage)) {
                            double yaw = Math.toRadians(yBodyRot);
                            t.knockback(0.6, Math.sin(yaw), -Math.cos(yaw));
                            setLastHurtMob(t);
                        }
                    }
                }
                case SWIPE -> {
                    playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.5f, 0.5f);
                    float damage = (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * InfestationConfig.QUEEN_SWIPE_MULTIPLIER.get());
                    double yaw = Math.toRadians(yBodyRot);
                    for (LivingEntity e : swipeTargets()) {
                        if (e.hurt(damageSources().mobAttack(HiveQueen.this), damage)) {
                            e.knockback(1.3, Math.sin(yaw), -Math.cos(yaw));
                        }
                    }
                }
                case SPIT -> {
                    if (t != null && t.isAlive()) spitAt(t);
                }
            }
        }
    }

    /** Distance from the edge of her hitbox to the edge of the target's, ignoring height. */
    private double edgeDistance(LivingEntity t) {
        double dx = t.getX() - getX(), dz = t.getZ() - getZ();
        return Math.sqrt(dx * dx + dz * dz) - getBbWidth() / 2 - t.getBbWidth() / 2;
    }

    private boolean inFront(LivingEntity e, double halfAngle) {
        double dx = e.getX() - getX(), dz = e.getZ() - getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-3) return true;
        double yaw = Math.toRadians(yBodyRot);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        return (dx * fx + dz * fz) / len >= Math.cos(Math.toRadians(halfAngle));
    }

    private List<LivingEntity> swipeTargets() {
        return level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(SWIPE_RADIUS - getBbWidth() / 2, 1, SWIPE_RADIUS - getBbWidth() / 2),
                e -> e != this && e.isAlive() && !e.getType().is(ModTags.HIVE_MEMBERS) && !(e instanceof Player p && (p.isCreative() || p.isSpectator()))
                        && distanceToSqr(e) <= SWIPE_RADIUS * SWIPE_RADIUS && inFront(e, SWIPE_HALF_ANGLE));
    }

    /** Slowly swings her body round to face the target (she is too big to spin on the spot). */
    private void turnTowards(LivingEntity t) {
        float wanted = (float) (Mth.atan2(t.getZ() - getZ(), t.getX() - getX()) * Mth.RAD_TO_DEG) - 90f;
        setYRot(Mth.approachDegrees(getYRot(), wanted, 5f));
        yBodyRot = getYRot();
    }

    private void spitAt(LivingEntity t) {
        double yaw = Math.toRadians(yBodyRot);
        Vec3 mouth = position().add(-Math.sin(yaw) * 2.6, 0.9, Math.cos(yaw) * 2.6);
        AcidSpit spit = new AcidSpit(level(), this);
        spit.setPos(mouth);
        double dx = t.getX() - mouth.x, dy = t.getY(0.4) - mouth.y, dz = t.getZ() - mouth.z;
        double dist = Math.sqrt(dx * dx + dz * dz);
        spit.shoot(dx, dy + dist * 0.12, dz, 1.3f, 4f);
        level().addFreshEntity(spit);
        playSound(SoundEvents.LLAMA_SPIT, 1.5f, 0.5f);
    }

    // ------------------------------------------------------------------ boss bar, despawn, damage

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        bossEvent.setProgress(getHealth() / getMaxHealth());
        if (tickCount % 10 == 0 && level() instanceof ServerLevel serverLevel) {
            for (ServerPlayer p : serverLevel.players()) {
                boolean near = p.distanceToSqr(this) < BOSS_BAR_RANGE * BOSS_BAR_RANGE && !p.isSpectator();
                if (near && barViewers.add(p)) bossEvent.addPlayer(p);
                else if (!near && barViewers.remove(p)) bossEvent.removePlayer(p);
            }
            barViewers.removeIf(p -> {
                if (p.isRemoved() || p.level() != level()) {
                    bossEvent.removePlayer(p);
                    return true;
                }
                return false;
            });
        }
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        if (barViewers.remove(player)) bossEvent.removePlayer(player);
    }

    @Override
    public void remove(RemovalReason reason) {
        bossEvent.removeAllPlayers();
        barViewers.clear();
        super.remove(reason);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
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
        return SoundEvents.RAVAGER_DEATH;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.SPIDER_STEP, 0.6f, 0.5f);
    }

    @Override
    public float getVoicePitch() {
        return 0.45f + getRandom().nextFloat() * 0.1f;
    }

    @Override
    protected float getSoundVolume() {
        return 1.6f;
    }

    // ------------------------------------------------------------------ save

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (hiveCore != null) tag.putLong("HiveCore", hiveCore.asLong());
        tag.putInt("HiveTier", hiveTier);
        if (hasRestriction()) {
            tag.putLong("Home", getRestrictCenter().asLong());
            tag.putInt("HomeRadius", (int) getRestrictRadius());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        hiveCore = tag.contains("HiveCore") ? BlockPos.of(tag.getLong("HiveCore")) : null;
        hiveTier = Mth.clamp(tag.getInt("HiveTier"), 1, 5);
        applyStats();
        if (tag.contains("Home")) restrictTo(BlockPos.of(tag.getLong("Home")), tag.getInt("HomeRadius"));
        if (hasCustomName()) bossEvent.setName(getDisplayName());
    }

    // ------------------------------------------------------------------ GeckoLib

    /** Hive members pass by each other instead of shoving. */
    @Override
    protected void doPush(Entity other) {
        if (HiveMobs.shouldPush(this, other)) super.doPush(other);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "movement", 6,
                state -> state.setAndContinue(HiveMobs.isWalking(state) ? WALK : IDLE)));
        controllers.add(new AnimationController<>(this, "attack", 3, state -> PlayState.STOP)
                .triggerableAnim("bite", BITE)
                .triggerableAnim("claw_swipe", SWIPE)
                .triggerableAnim("acid_spit", SPIT));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
