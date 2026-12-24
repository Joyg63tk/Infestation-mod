package com.joyg63tk.jginfest.entity.behemoth;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.entity.HiveMobs;
import com.joyg63tk.jginfest.entity.behemoth.Temper.Mood;
import com.joyg63tk.jginfest.registry.ModParticles;
import com.joyg63tk.jginfest.registry.ModTags;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Predicate;

/**
 * What every Behemoth (roaming boss) shares: body parts with their own health, flinches and topples, and the rhythm of
 * rage and tiredness. A species gives its parts ({@link PartSpec}) and extra hitboxes ({@link Hitbox}) to the
 * constructor, overrides the {@code on...} methods to react (cancel its attack, play an animation, fall out of the
 * air), and uses {@link #isEnraged()}, {@link #isTired()} and {@link #pause(int)} to pace its attacks.
 * <p>
 * Its attack goals need the MOVE or LOOK flag and a priority of 1 or more: while it is down, a priority 0 goal takes
 * both, which stops them.
 * <p>
 * Settings are in the [behemoths] config section.
 */
public abstract class Behemoth extends Monster implements GeoEntity {
    /** Broken parts as bits, by index: the renderer hides or swaps their bones. */
    private static final EntityDataAccessor<Integer> BROKEN = SynchedEntityData.defineId(Behemoth.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> MOOD = SynchedEntityData.defineId(Behemoth.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DOWN = SynchedEntityData.defineId(Behemoth.class, EntityDataSerializers.BYTE);

    private static final ResourceLocation MOOD_MODIFIER = Infestation.id("behemoth_mood");

    private final PartHealth partHealth;
    private final Temper temper = new Temper();
    private final BehemothPart[] hitboxes;
    private final int body;
    /** The part the hit being dealt landed on, or -1 for the main hitbox. */
    private int hitPart = -1;
    private int downTicks;
    private int phase;

    private final ServerBossEvent bossBar = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.NOTCHED_10);

    protected Behemoth(EntityType<? extends Behemoth> type, Level level, List<PartSpec> parts, List<Hitbox> hitboxes) {
        super(type, level);
        List<PartSpec> all = new ArrayList<>(parts);
        if (parts.stream().noneMatch(p -> p.name().equals(PartSpec.BODY))) all.add(PartSpec.of(PartSpec.BODY));
        this.partHealth = new PartHealth(all);
        this.body = partHealth.indexOf(PartSpec.BODY);
        this.hitboxes = hitboxes.stream().map(h -> new BehemothPart(this, h, partHealth.indexOf(h.part()))).toArray(BehemothPart[]::new);
        // the client works out the ids of the hitboxes from its own, so they must follow it (as for the ender dragon)
        setId(ENTITY_COUNTER.getAndAdd(this.hitboxes.length + 1) + 1);
        setPersistenceRequired();
    }

    // ------------------------------------------------------------------ for the species to use

    /** Whether a part is broken. Works on the client too. */
    public final boolean isBroken(String part) {
        return (entityData.get(BROKEN) & 1 << partHealth.indexOf(part)) != 0;
    }

    public final Mood mood() {
        return Mood.byId(entityData.get(MOOD));
    }

    public final boolean isEnraged() {
        return mood() == Mood.RAGE;
    }

    public final boolean isTired() {
        return mood() == Mood.TIRED;
    }

    /** How it is down right now, if it is. */
    public final Down down() {
        return Down.byId(entityData.get(DOWN));
    }

    public final boolean isDown() {
        return down() != Down.NONE;
    }

    /** Length of the pause after an attack: longer while it is tired. */
    protected final int pause(int ticks) {
        return isTired() ? Mth.ceil(ticks * InfestationConfig.BEHEMOTH_TIRED_PAUSE.get()) : ticks;
    }

    /** How many fifths of its health it has lost, 0 to 4. It never goes back when it heals. */
    protected final int phase() {
        return phase;
    }

    /** Topples it for this long, whatever the damage. */
    protected final void stun(int ticks) {
        knockDown(Down.TOPPLE, ticks);
    }

    /** Ends its tiredness early (it ate, or drank). */
    protected final void refresh() {
        if (temper.endTired()) moodChanged(Mood.TIRED);
    }

    /** The stagger between two phases: ends any rage and keeps it down for this long. */
    protected final void stagger(int ticks) {
        if (temper.endRage()) moodChanged(Mood.RAGE);
        knockDown(Down.STAGGER, ticks);
    }

    // ------------------------------------------------------------------ for the species to override

    /** Whether it can be made to flinch or topple now. A flinch earned while it can't be waits for the next hit after. */
    protected boolean canBeInterrupted() {
        return true;
    }

    /** It was just knocked down: stop the attack in hand and play the animation. */
    protected void onDown(Down down, int ticks) {
    }

    /** It is back up. */
    protected void onUp(Down down) {
    }

    protected void onPartBroken(String part) {
    }

    /** Someone hurt a part of it ({@link PartSpec#BODY} for the main hitbox), for this much health. */
    protected void onPartHit(String part, float lost) {
    }

    /** It lost another fifth of its health. */
    protected void onPhase(int phase) {
    }

    /** Whether its boss bar shows. */
    protected boolean isFighting() {
        return getTarget() != null;
    }

    /** A part recovered (see {@link PartSpec#regrowTicks()}). */
    protected void onPartRecovered(String part) {
    }

    protected void onMood(Mood from, Mood to) {
        if (to == Mood.RAGE) playSound(SoundEvents.RAVAGER_ROAR, 3.0f, 0.6f);
        else if (to == Mood.TIRED) playSound(SoundEvents.RAVAGER_STUNNED, 2.0f, 0.5f);
    }

    /** Whether its extra hitboxes can be hit (not while it is hidden, for example). */
    protected boolean canHitParts() {
        return !isDeadOrDying();
    }

    /** Whether this hitbox can be hit now: override for a weak spot that only shows at times. Runs on the client too. */
    protected boolean canHit(Hitbox box) {
        return canHitParts();
    }

    /** Where a hitbox is now. Override to follow a body that pitches or rolls. */
    protected Vec3 hitboxPosition(Hitbox box) {
        Vec3 f = Vec3.directionFromRotation(0, yBodyRot);
        return position().add(f.x * box.forward() - f.z * box.right(), box.up(), f.z * box.forward() + f.x * box.right());
    }

    /** Where its breath and drool come from. */
    protected Vec3 mouthPosition() {
        return getEyePosition().add(Vec3.directionFromRotation(0, yBodyRot).scale(getBbWidth() / 2 + 0.5));
    }

    // ------------------------------------------------------------------ hitboxes

    @Override
    public final boolean isMultipartEntity() {
        return true;
    }

    @Override
    public final PartEntity<?>[] getParts() {
        return hitboxes;
    }

    @Override
    public void setId(int id) {
        super.setId(id);
        if (hitboxes != null) for (int i = 0; i < hitboxes.length; i++) hitboxes[i].setId(id + i + 1);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        for (BehemothPart part : hitboxes) {
            part.xo = part.xOld = part.getX();
            part.yo = part.yOld = part.getY();
            part.zo = part.zOld = part.getZ();
            part.setPos(hitboxPosition(part.hitbox()));
        }
    }

    // ------------------------------------------------------------------ damage taken

    /** A hit on one of its extra hitboxes. Goes through {@link #hurt}, so a species' own rules (a guard) apply to it. */
    final boolean hurtPart(BehemothPart part, DamageSource source, float amount) {
        hitPart = part.part();
        try {
            return hurt(source, amount);
        } finally {
            hitPart = -1;
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!(level() instanceof ServerLevel level) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
        int part = hitPart >= 0 ? hitPart : body;
        // An explosion reaches every hitbox it touches. Its health only takes the blast once (the hits after the first
        // fall in the same invulnerable moment), without weak spots or armour, but each part wears from it.
        boolean blast = source.is(DamageTypeTags.IS_EXPLOSION);
        float takes = blast ? 1f : partHealth.takes(part);
        float before = getHealth();
        boolean hurt = super.hurt(source, amount * takes);
        if (!isAlive() || isInvulnerableTo(source)) return hurt;
        float lost = Math.max(0f, before - getHealth());
        temper.hurt(lost / getMaxHealth());
        // fire, drowning and the like land on no part in particular
        if (source.getEntity() == null && source.getSourcePosition() == null) return hurt;
        float wear = blast ? Math.max(lost, amount) : lost;
        if (wear <= 0) return hurt;
        onPartHit(partHealth.spec(part).name(), lost);
        Vec3 at = hitPosition(source, part);
        if (!blast) feedback(level, takes, at);
        PartHealth.Hit hit = partHealth.hit(part, wear / getMaxHealth(), isDown(), canBeInterrupted(),
                InfestationConfig.BEHEMOTH_TOPPLE_GROWTH.get().floatValue());
        if (hit.broke()) {
            entityData.set(BROKEN, partHealth.brokenMask());
            PartSpec spec = partHealth.spec(part);
            playSound(SoundEvents.ITEM_BREAK, 2.5f, 0.5f);
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 40, 0.6, 0.6, 0.6, 0.5);
            level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, at.x, at.y, at.z, 12, 0.5, 0.5, 0.5, 0.2);
            if (!partHealth.regrown(part)) dropPart(level, spec, source, at);
            onPartBroken(spec.name());
        }
        if (hit.down() == Down.FLINCH) knockDown(Down.FLINCH, ticks(InfestationConfig.BEHEMOTH_FLINCH_SECONDS.get()));
        else if (hit.down() == Down.TOPPLE) knockDown(Down.TOPPLE, ticks(InfestationConfig.BEHEMOTH_TOPPLE_SECONDS.get()));
        return hurt;
    }

    private static int ticks(double seconds) {
        return (int) Math.round(seconds * 20);
    }

    /** Where a hit landed, near enough for sparks: the middle of the hitbox it hit, or of the main one. */
    private Vec3 hitPosition(DamageSource source, int part) {
        Vec3 from = source.getSourcePosition();
        Vec3 best = getBoundingBox().getCenter();
        double bestDistance = Double.MAX_VALUE;
        if (part != body) {
            for (BehemothPart box : hitboxes) {
                if (box.part() != part) continue;
                Vec3 centre = box.getBoundingBox().getCenter();
                double distance = from == null ? 0 : centre.distanceToSqr(from);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = centre;
                }
            }
        }
        return best;
    }

    /** Armour clangs and sparks, a weak spot squelches and bleeds: players learn the soft parts by ear. */
    private void feedback(ServerLevel level, float takes, Vec3 at) {
        if (takes < 1f) {
            level.playSound(null, at.x, at.y, at.z, SoundEvents.SHIELD_BLOCK, getSoundSource(), 1.0f, 1.5f);
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.4, 0.4, 0.4, 0.3);
        } else if (takes > 1f) {
            level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, getSoundSource(), 1.2f, 0.8f);
            level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, at.x, at.y, at.z, 5, 0.3, 0.3, 0.3, 0.2);
        }
    }

    /** Rolls the loot table {@code entities/<species>/<part>}, if there is one, where the part broke off. */
    private void dropPart(ServerLevel level, PartSpec spec, DamageSource source, Vec3 at) {
        if (!level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) return;
        ResourceLocation species = BuiltInRegistries.ENTITY_TYPE.getKey(getType());
        LootTable table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE,
                species.withPath("entities/" + species.getPath() + "/" + spec.name())));
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.THIS_ENTITY, this)
                .withParameter(LootContextParams.ORIGIN, at)
                .withParameter(LootContextParams.DAMAGE_SOURCE, source)
                .withOptionalParameter(LootContextParams.ATTACKING_ENTITY, source.getEntity())
                .withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, source.getDirectEntity())
                .create(LootContextParamSets.ENTITY);
        table.getRandomItems(params, stack -> level.addFreshEntity(new ItemEntity(level, at.x, at.y, at.z, stack)));
    }

    private void knockDown(Down down, int ticks) {
        if (ticks <= 0 || down.compareTo(down()) < 0) return;
        downTicks = ticks;
        entityData.set(DOWN, (byte) down.ordinal());
        getNavigation().stop();
        onDown(down, ticks);
    }

    // ------------------------------------------------------------------ server tick

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new DownGoal());
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        bossBar.setProgress(getHealth() / getMaxHealth());
        bossBar.setVisible(isFighting());
        if (phase < 4 && getHealth() <= getMaxHealth() * (0.8f - 0.2f * phase)) onPhase(++phase);
        if (downTicks > 0 && --downTicks == 0) {
            Down was = down();
            entityData.set(DOWN, (byte) Down.NONE.ordinal());
            onUp(was);
        }
        for (int part : partHealth.tick()) {
            entityData.set(BROKEN, partHealth.brokenMask());
            onPartRecovered(partHealth.spec(part).name());
        }
        Mood from = temper.mood();
        if (temper.tick(!isDown(), InfestationConfig.BEHEMOTH_RAGE_AT.get().floatValue(), InfestationConfig.BEHEMOTH_RAGE_SECONDS.get() * 20,
                InfestationConfig.BEHEMOTH_TIRED_SECONDS.get() * 20)) moodChanged(from);
        if (tickCount % 4 == 0 && level() instanceof ServerLevel level && mood() != Mood.CALM) {
            ParticleOptions breath = isEnraged() ? ParticleTypes.LARGE_SMOKE : ParticleTypes.FALLING_WATER;
            Vec3 mouth = mouthPosition();
            level.sendParticles(breath, mouth.x, mouth.y, mouth.z, 2, 0.2, 0.1, 0.2, 0.01);
        }
    }

    private void moodChanged(Mood from) {
        applyMood();
        onMood(from, temper.mood());
    }

    private void applyMood() {
        entityData.set(MOOD, (byte) temper.mood().ordinal());
        double speed = switch (temper.mood()) {
            case CALM -> 1.0;
            case RAGE -> InfestationConfig.BEHEMOTH_RAGE_SPEED.get();
            case TIRED -> InfestationConfig.BEHEMOTH_TIRED_SPEED.get();
        };
        scale(Attributes.MOVEMENT_SPEED, speed);
        scale(Attributes.FLYING_SPEED, speed);
        scale(Attributes.ATTACK_DAMAGE, temper.mood() == Mood.RAGE ? InfestationConfig.BEHEMOTH_RAGE_DAMAGE.get() : 1.0);
    }

    /** Multiplies an attribute for as long as its mood lasts. */
    private void scale(Holder<Attribute> attribute, double factor) {
        AttributeInstance instance = getAttribute(attribute);
        if (instance == null) return;
        instance.removeModifier(MOOD_MODIFIER);
        if (factor != 1.0) {
            instance.addTransientModifier(new AttributeModifier(MOOD_MODIFIER, factor - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    /** Holds it still while it is down, and stops the goals that steer it. */
    private final class DownGoal extends Goal {
        DownGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return isDown();
        }

        @Override
        public boolean isInterruptable() {
            return false;
        }

        @Override
        public void start() {
            getNavigation().stop();
        }
    }

    // ------------------------------------------------------------------ helpers for attacks

    /** Damage of an attack: its multiplier times the attack damage. */
    protected final float damage(double multiplier) {
        return (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * multiplier);
    }

    /** Whether it may hurt this: no monsters, no creative players. */
    protected final boolean isFoe(LivingEntity e) {
        return e != this && e.isAlive() && canAttack(e) && !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
    }

    /** Hits every foe in a box that passes the filter, and returns those it hurt. */
    protected final List<LivingEntity> hitAll(AABB area, float damage, Predicate<LivingEntity> filter) {
        List<LivingEntity> hit = new ArrayList<>();
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, area, e -> isFoe(e) && filter.test(e))) {
            if (!e.hurt(damageSources().mobAttack(this), damage)) continue;
            setLastHurtMob(e);
            hit.add(e);
        }
        return hit;
    }

    protected final Vec3 forward() {
        double yaw = Math.toRadians(getYRot());
        return new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    /** A point in its own frame: {@code right} to its right, {@code up}, {@code ahead} in front of its centre. */
    protected final Vec3 local(double right, double up, double ahead) {
        Vec3 f = forward();
        return position().add(f.x * ahead - f.z * right, up, f.z * ahead + f.x * right);
    }

    /** Turns its body towards a spot, by at most {@code maxTurn} degrees. */
    protected final void face(Vec3 spot, float maxTurn) {
        if (Math.abs(spot.x - getX()) + Math.abs(spot.z - getZ()) < 0.05) return;
        float wanted = (float) (Mth.atan2(spot.z - getZ(), spot.x - getX()) * Mth.RAD_TO_DEG) - 90f;
        setYRot(Mth.approachDegrees(getYRot(), wanted, maxTurn));
        yBodyRot = getYRot();
    }

    protected final void burst(ParticleOptions particle, Vec3 at, int count, double spread, double speed) {
        if (level() instanceof ServerLevel level) level.sendParticles(particle, at.x, at.y, at.z, count, spread, spread * 0.5, spread, speed);
    }

    /** Dust rolling outward along the ground in a ring. */
    protected final void dustRing(Vec3 c, double radius, int count) {
        if (!(level() instanceof ServerLevel level)) return;
        for (int i = 0; i < count; i++) {
            double a = Math.PI * 2 * i / count, x = Math.cos(a), z = Math.sin(a);
            level.sendParticles(ModParticles.DUST_WAVE.get(), c.x + x * radius * 0.3, c.y + 0.3, c.z + z * radius * 0.3, 0, x, 0.02, z, radius * 0.12);
        }
    }

    // ------------------------------------------------------------------ what every giant does

    /** It turns its whole body itself (its head follows its prey on its own): no lagging body turn. */
    @Override
    protected BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                yBodyRot = getYRot();
            }
        };
    }

    /** Other monsters are left alone, so they never have a reason to fight back. */
    @Override
    public boolean canAttack(LivingEntity target) {
        return !target.getType().is(ModTags.HIVE_MEMBERS) && !(target instanceof Enemy) && super.canAttack(target);
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypeTags.IS_DROWNING) || source.is(DamageTypes.IN_WALL)
                || source.is(DamageTypes.CRAMMING) || HiveMobs.isHiveHazard(source) || super.isInvulnerableTo(source);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    protected void doPush(Entity other) {
        if (HiveMobs.shouldPush(this, other)) super.doPush(other);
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

    @Override
    public void setCustomName(@Nullable Component name) {
        super.setCustomName(name);
        if (bossBar != null) bossBar.setName(getDisplayName());
    }

    // ------------------------------------------------------------------ data

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BROKEN, 0);
        builder.define(MOOD, (byte) 0);
        builder.define(DOWN, (byte) 0);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        CompoundTag parts = new CompoundTag();
        for (int i = 0; i < partHealth.size(); i++) {
            ListTag values = new ListTag();
            for (float value : partHealth.save(i)) values.add(FloatTag.valueOf(value));
            parts.put(partHealth.spec(i).name(), values);
        }
        tag.put("Parts", parts);
        tag.putInt("Phase", phase);
        tag.putInt("Topples", partHealth.topples());
        tag.putInt("Mood", temper.mood().ordinal());
        tag.putFloat("Anger", temper.anger());
        tag.putInt("MoodTicks", temper.ticksLeft());
        tag.putInt("Down", down().ordinal());
        tag.putInt("DownTicks", downTicks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        CompoundTag parts = tag.getCompound("Parts");
        for (int i = 0; i < partHealth.size(); i++) {
            ListTag values = parts.getList(partHealth.spec(i).name(), Tag.TAG_FLOAT);
            float[] saved = new float[values.size()];
            for (int k = 0; k < saved.length; k++) saved[k] = values.getFloat(k);
            partHealth.load(i, saved);
        }
        phase = Mth.clamp(tag.getInt("Phase"), 0, 4);
        if (hasCustomName()) bossBar.setName(getDisplayName());
        partHealth.setTopples(tag.getInt("Topples"));
        temper.load(tag.getInt("Mood"), tag.getFloat("Anger"), tag.getInt("MoodTicks"));
        downTicks = tag.getInt("DownTicks");
        entityData.set(BROKEN, partHealth.brokenMask());
        entityData.set(DOWN, downTicks > 0 ? (byte) tag.getInt("Down") : 0);
        applyMood();
    }
}
