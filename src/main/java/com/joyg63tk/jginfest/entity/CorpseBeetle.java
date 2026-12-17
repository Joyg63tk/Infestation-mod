package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.hive.HiveWorkers;
import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.registry.ModTags;
import com.joyg63tk.jginfest.siege.Breach;
import com.joyg63tk.jginfest.siege.HullDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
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
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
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
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.EnumSet;

/**
 * The Corpse Beetle, the hive's soldier: a stocky horned beetle that guards its hive. It attacks intruders with a
 * horn toss, which throws its target high into the air and back, and a pincer bite.
 * <p>
 * Weakness: the head and horn are heavily armoured, so blows from the front do little, but the soft abdomen
 * under the back of its shell takes extra damage from hits from behind or above. A hit on the soft spot shows
 * crit sparks; a hit on the armour clanks.
 * <p>
 * Like the workers it is part of its hive's population: the core hatches it while the hive is awake, it goes back
 * inside when the hive sleeps or unloads, and only a death lowers the hive's count. It guards the hive's rooms and
 * chases intruders up to guardRange blocks past them. A Corpse Beetle from a spawn egg has no hive and hunts
 * players anywhere, like a zombie.
 */
public class CorpseBeetle extends Monster implements GeoEntity, HiveDweller {
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.corpse_beetle.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.corpse_beetle.walk");
    private static final RawAnimation HORN = RawAnimation.begin().thenPlay("animation.corpse_beetle.horn_attack");
    private static final RawAnimation BITE = RawAnimation.begin().thenPlay("animation.corpse_beetle.bite");

    /** Ticks between checks that its hive is still there and awake. */
    private static final int HIVE_CHECK_EVERY = 20;
    /** Hive members within this range join in when it is hurt (alarm scent). */
    private static final double ALARM_RANGE = 16;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Nullable
    private BlockPos hiveCore;
    private boolean adopted;
    /** A wild arthropod its hive claimed at spawn: not in the hive's count (see {@link HiveDweller#claimForHive}). */
    private boolean claimed;
    /** Its guard area has been set from the hive plan since it loaded. */
    private boolean guardSet;

    public CorpseBeetle(EntityType<? extends CorpseBeetle> type, Level level) {
        super(type, level);
        this.xpReward = 10;
        // Arthropods are at home on the hive's magma floors.
        setPathfindingMalus(PathType.DAMAGE_FIRE, 0f);
        setPathfindingMalus(PathType.DANGER_FIRE, 0f);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 40)
                .add(Attributes.ARMOR, 8)
                .add(Attributes.ARMOR_TOUGHNESS, 2)
                .add(Attributes.ATTACK_DAMAGE, 6)
                .add(Attributes.MOVEMENT_SPEED, 0.22)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8)
                .add(Attributes.FOLLOW_RANGE, 24)
                .add(Attributes.STEP_HEIGHT, 1.0);
    }

    @Override
    public HiveWorkers.Kind kind() {
        return HiveWorkers.Kind.CORPSE_BEETLE;
    }

    /** Applies the [corpse_beetle] config: health, armor, damage and speed. */
    private void applyStats() {
        AttributeInstance health = getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            float share = getMaxHealth() > 0 ? getHealth() / getMaxHealth() : 1f;
            health.setBaseValue(InfestationConfig.CORPSE_BEETLE_HEALTH.get());
            setHealth(Math.max(1f, share * getMaxHealth()));
        }
        setBase(Attributes.ARMOR, InfestationConfig.CORPSE_BEETLE_ARMOR.get());
        setBase(Attributes.ARMOR_TOUGHNESS, InfestationConfig.CORPSE_BEETLE_ARMOR_TOUGHNESS.get());
        setBase(Attributes.ATTACK_DAMAGE, InfestationConfig.CORPSE_BEETLE_DAMAGE.get());
        setBase(Attributes.MOVEMENT_SPEED, InfestationConfig.CORPSE_BEETLE_SPEED.get());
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
                hiveCore = null; // the hive was eradicated: the beetle roams free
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
        restrictTo(hiveCore, (int) Math.ceil(core.reachRadius()) + InfestationConfig.CORPSE_BEETLE_GUARD_RANGE.get());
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
        goalSelector.addGoal(2, new BeetleAttackGoal());
        goalSelector.addGoal(5, new MoveTowardsRestrictionGoal(this, 1.0));
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 10f));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                p -> HiveMobs.isIntruder(p) && inGuardArea(p)));
    }

    private boolean inGuardArea(LivingEntity e) {
        return !hasRestriction() || isWithinRestriction(e.blockPosition());
    }

    /** Its attacks, by animation: the tick of the animation the blow lands on, how long it runs and the cooldown after. */
    private enum Attack {
        HORN("horn_attack", 11, 26, 30),
        BITE("bite", 9, 18, 16);

        final String anim;
        final int hitTick, length, cooldown;

        Attack(String anim, int hitTick, int length, int cooldown) {
            this.anim = anim;
            this.hitTick = hitTick;
            this.length = length;
            this.cooldown = cooldown;
        }
    }

    /** How far past the edge of its hitbox its horn and jaws reach. */
    private static final double MELEE_REACH = 1.5;
    /** How far from its eyes its horn and jaws reach a block in its way. */
    private static final double BLOCK_REACH = 2.8;
    /** Ticks a target may stay outside the guard area before the beetle gives up on it. */
    private static final int GIVE_UP_TICKS = 60;

    private final class BeetleAttackGoal extends Goal {
        @Nullable
        private Attack attack;
        /** The block the attack in hand is aimed at, when it is breaking through a hull or wall instead of hitting its target. */
        @Nullable
        private Breach.Obstacle attackBlock;
        private final Breach.Tracker breach = new Breach.Tracker(CorpseBeetle.this, BLOCK_REACH);
        private int ticks;
        private int cooldown;
        private int outside;
        /** It alternates horn and bite, with a 30% chance of a second horn toss in a row. */
        private boolean lastWasHorn;

        BeetleAttackGoal() {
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
            attackBlock = null;
            outside = 0;
            breach.reset();
            getNavigation().stop();
        }

        @Override
        public void tick() {
            if (cooldown > 0) cooldown--;
            LivingEntity t = getTarget();
            if (attackBlock != null) {
                Vec3 p = attackBlock.point();
                getLookControl().setLookAt(p.x, p.y, p.z, 30f, 30f);
                turnTowards(p.x, p.z, 4f);
            } else if (t != null) {
                getLookControl().setLookAt(t, 30f, 30f);
                turnTowards(t, attack == null ? 14f : 4f);
            }
            if (attack != null) {
                getNavigation().stop();
                ticks++;
                if (ticks == attack.hitTick) {
                    if (attackBlock != null) landOnBlock(attack, attackBlock);
                    else land(attack, t);
                }
                if (ticks >= attack.length) {
                    attack = null;
                    attackBlock = null;
                }
                return;
            }
            if (t == null || !t.isAlive()) return;
            // A guard does not leave its hive for long: it lets an intruder go once it is out of the guard area.
            if (!inGuardArea(t)) {
                if (++outside > GIVE_UP_TICKS) {
                    setTarget(null);
                    return;
                }
            } else {
                outside = 0;
            }
            // A hull shielding its target, or a wall it can't get past: it rams and chews through it.
            Breach.Obstacle wall = breach.update(t);
            if (wall != null) {
                Vec3 p = wall.point();
                turnTowards(p.x, p.z, 14f);
                if (breach.inReach(wall)) {
                    getNavigation().stop();
                    if (cooldown <= 0 && facing(p.x, p.z, 50)) {
                        attackBlock = wall;
                        begin(!lastWasHorn || getRandom().nextFloat() < 0.3f ? Attack.HORN : Attack.BITE);
                    }
                } else if (getNavigation().isDone() || tickCount % 10 == 0) {
                    getNavigation().moveTo(p.x, p.y, p.z, 1.15);
                }
                return;
            }
            double gap = edgeDistance(t);
            if (gap <= MELEE_REACH && cooldown <= 0 && inFront(t, 50)) {
                begin(!lastWasHorn || getRandom().nextFloat() < 0.3f ? Attack.HORN : Attack.BITE);
                return;
            }
            if (gap > MELEE_REACH * 0.6 && inGuardArea(t)) getNavigation().moveTo(t, 1.15);
            else getNavigation().stop();
        }

        private void begin(Attack a) {
            attack = a;
            ticks = 0;
            cooldown = a.cooldown;
            lastWasHorn = a == Attack.HORN;
            getNavigation().stop();
            triggerAnim("attack", a.anim);
        }

        /** The horn or bite lands on a block in its way: hull damage instead of hitting the target. */
        private void landOnBlock(Attack a, Breach.Obstacle block) {
            if (!(level() instanceof ServerLevel level)) return;
            double damage = getAttributeValue(Attributes.ATTACK_DAMAGE);
            double hull = a == Attack.HORN
                    ? InfestationConfig.CORPSE_BEETLE_HORN_MULTIPLIER.get() * InfestationConfig.CORPSE_BEETLE_HORN_HULL_MULTIPLIER.get()
                    : InfestationConfig.CORPSE_BEETLE_BITE_MULTIPLIER.get() * InfestationConfig.CORPSE_BEETLE_BITE_HULL_MULTIPLIER.get();
            playSound(a == Attack.HORN ? SoundEvents.RAVAGER_ATTACK : SoundEvents.EVOKER_FANGS_ATTACK, 1.0f, 0.8f);
            HullDamage.hit(level, block.pos(), (float) (damage * hull), CorpseBeetle.this);
        }

        private void land(Attack a, @Nullable LivingEntity t) {
            if (t == null || !t.isAlive() || edgeDistance(t) > MELEE_REACH + 0.8 || !inFront(t, 65)) {
                playSound(SoundEvents.PLAYER_ATTACK_NODAMAGE, 1.0f, 0.6f);
                return;
            }
            double damage = getAttributeValue(Attributes.ATTACK_DAMAGE);
            if (a == Attack.HORN) {
                playSound(SoundEvents.RAVAGER_ATTACK, 1.2f, 0.9f);
                if (t.hurt(damageSources().mobAttack(CorpseBeetle.this), (float) (damage * InfestationConfig.CORPSE_BEETLE_HORN_MULTIPLIER.get()))) {
                    toss(t);
                    setLastHurtMob(t);
                }
            } else {
                playSound(SoundEvents.EVOKER_FANGS_ATTACK, 1.0f, 0.8f);
                if (t.hurt(damageSources().mobAttack(CorpseBeetle.this), (float) (damage * InfestationConfig.CORPSE_BEETLE_BITE_MULTIPLIER.get()))) {
                    double yaw = Math.toRadians(yBodyRot);
                    t.knockback(0.3, Math.sin(yaw), -Math.cos(yaw));
                    setLastHurtMob(t);
                }
            }
        }
    }

    /**
     * The horn throws the target high into the air and back, away from the beetle. Knockback resistance (such as
     * netherite armour) weakens the throw.
     */
    private void toss(LivingEntity t) {
        double resist = Mth.clamp(t.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0, 1);
        double scale = 1 - resist * 0.6;
        double dx = t.getX() - getX(), dz = t.getZ() - getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-3) {
            double yaw = Math.toRadians(yBodyRot);
            dx = -Math.sin(yaw);
            dz = Math.cos(yaw);
            len = 1;
        }
        double back = InfestationConfig.CORPSE_BEETLE_HORN_KNOCKBACK.get() * scale;
        double up = InfestationConfig.CORPSE_BEETLE_HORN_LAUNCH.get() * scale;
        t.setDeltaMovement(dx / len * back, up, dz / len * back);
        t.hasImpulse = true;
        t.hurtMarked = true; // sends the new motion to a player's client
        t.resetFallDistance();
    }

    /** Distance from the edge of its hitbox to the edge of the target's, ignoring height. */
    private double edgeDistance(LivingEntity t) {
        double dx = t.getX() - getX(), dz = t.getZ() - getZ();
        return Math.sqrt(dx * dx + dz * dz) - getBbWidth() / 2 - t.getBbWidth() / 2;
    }

    /** Whether a point lies within {@code halfAngle} degrees of the way the beetle faces. */
    private boolean facing(double x, double z, double halfAngle) {
        double dx = x - getX(), dz = z - getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-3) return true;
        double yaw = Math.toRadians(yBodyRot);
        return (dx * -Math.sin(yaw) + dz * Math.cos(yaw)) / len >= Math.cos(Math.toRadians(halfAngle));
    }

    private boolean inFront(LivingEntity e, double halfAngle) {
        return facing(e.getX(), e.getZ(), halfAngle);
    }

    /** Swings its body round to face the target; slowly while it is mid-attack. */
    private void turnTowards(LivingEntity t, float maxTurn) {
        turnTowards(t.getX(), t.getZ(), maxTurn);
    }

    private void turnTowards(double x, double z, float maxTurn) {
        float wanted = (float) (Mth.atan2(z - getZ(), x - getX()) * Mth.RAD_TO_DEG) - 90f;
        setYRot(Mth.approachDegrees(getYRot(), wanted, maxTurn));
        yBodyRot = getYRot();
    }

    // ------------------------------------------------------------------ damage: armoured front, soft rear

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (HiveMobs.isHiveHazard(source)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide) amount *= (float) hitZoneMultiplier(source);
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && source.getEntity() instanceof Player player && !player.isCreative()) {
            HiveMobs.raiseAlarm(this, player, ALARM_RANGE);
        }
        return hurt;
    }

    /**
     * Rear and top hits strike the soft abdomen (rearDamageMultiplier), front hits strike the horn and head plates
     * (frontDamageMultiplier). Sides and damage with no direction (fire, poison, falling) count as normal.
     */
    private double hitZoneMultiplier(DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_ARMOR)) return 1;
        Vec3 from = source.getSourcePosition();
        if (from == null) return 1;
        double dx = from.x - getX(), dz = from.z - getZ();
        boolean above = from.y > getY() + getBbHeight() + 0.2 && dx * dx + dz * dz < 2.5 * 2.5;
        if (above || !facing(from.x, from.z, 110)) {
            if (level() instanceof ServerLevel level) {
                double yaw = Math.toRadians(yBodyRot);
                level.sendParticles(ParticleTypes.CRIT, getX() + Math.sin(yaw) * 1.1, getY() + 0.7, getZ() - Math.cos(yaw) * 1.1,
                        10, 0.3, 0.3, 0.3, 0.2);
            }
            return InfestationConfig.CORPSE_BEETLE_REAR_MULTIPLIER.get();
        }
        if (facing(from.x, from.z, 60)) {
            playSound(SoundEvents.SHIELD_BLOCK, 0.6f, 0.7f);
            return InfestationConfig.CORPSE_BEETLE_FRONT_MULTIPLIER.get();
        }
        return 1;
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
        if (state.getBlock() instanceof WebBlock) return; // arthropods walk through webs (trap webs too)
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
        playSound(SoundEvents.SPIDER_STEP, 0.4f, 0.6f);
    }

    @Override
    public float getVoicePitch() {
        return 0.55f + getRandom().nextFloat() * 0.1f;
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

    /** Hive members pass by each other instead of shoving. */
    @Override
    protected void doPush(Entity other) {
        if (HiveMobs.shouldPush(this, other)) super.doPush(other);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "movement", 4,
                state -> state.setAndContinue(HiveMobs.isWalking(state) ? WALK : IDLE)));
        controllers.add(new AnimationController<>(this, "attack", 2, state -> PlayState.STOP)
                .triggerableAnim("horn_attack", HORN)
                .triggerableAnim("bite", BITE));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
