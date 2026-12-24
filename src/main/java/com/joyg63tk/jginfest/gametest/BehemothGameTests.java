package com.joyg63tk.jginfest.gametest;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.entity.behemoth.Behemoth;
import com.joyg63tk.jginfest.entity.behemoth.Down;
import com.joyg63tk.jginfest.entity.behemoth.Hitbox;
import com.joyg63tk.jginfest.entity.behemoth.PartSpec;
import com.joyg63tk.jginfest.entity.behemoth.Temper.Mood;
import com.joyg63tk.jginfest.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.EnumSet;
import java.util.List;

/** The shared Behemoth systems in a running server, on a stand-in species. Run with ./gradlew runGameTestServer. */
@GameTestHolder(Infestation.MODID)
@PrefixGameTestTemplate(false)
public final class BehemothGameTests {
    private static final String FLOOR = "gametest_floor";

    private BehemothGameTests() {
    }

    /** 1000 health, no armour points, with an armoured horn, a wing that recovers after 40 ticks and a soft belly. */
    private static final class Dummy extends Behemoth {
        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
        private boolean attacking;
        private boolean interruptible = true;

        @SuppressWarnings("unchecked")
        Dummy(Level level) {
            // borrows the Thornreaper's entity type: it never reaches a client, so nothing has to be registered
            super((EntityType<? extends Behemoth>) (EntityType<?>) ModEntities.THORNREAPER.get(), level,
                    List.of(PartSpec.of("horn").breaksAt(0.05f).takes(0.5f, 1f).flinchesAt(0.02f),
                            PartSpec.of("wing").breaksAt(0.06f).topplesAt(0.05f).regrowsAfter(40),
                            PartSpec.of("belly").takes(2f, 2f)),
                    List.of(new Hitbox("horn", 1f, 1f, 4, 4, 0), new Hitbox("wing", 2f, 1f, 0, 6, 3), new Hitbox("belly", 2f, 1f, 0, 0, 0)));
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            getAttribute(Attributes.ARMOR).setBaseValue(0);
            setHealth(1000);
        }

        @Override
        protected void registerGoals() {
            super.registerGoals();
            goalSelector.addGoal(1, new Goal() {
                {
                    setFlags(EnumSet.of(Flag.MOVE));
                }

                @Override
                public boolean canUse() {
                    return true;
                }

                @Override
                public void start() {
                    attacking = true;
                }

                @Override
                public void stop() {
                    attacking = false;
                }
            });
        }

        @Override
        protected boolean canBeInterrupted() {
            return interruptible;
        }

        void phaseStagger() {
            stagger(20);
        }

        /** Hits a part (or the main hitbox, if null) past the invulnerable moment, and returns the health it cost. */
        float hit(String part, float amount, DamageSource source) {
            invulnerableTime = 0;
            float before = getHealth();
            target(part).hurt(source, amount);
            return before - getHealth();
        }

        private Entity target(String part) {
            if (part == null) return this;
            for (Entity box : getParts()) {
                if (((com.joyg63tk.jginfest.entity.behemoth.BehemothPart) box).hitbox().part().equals(part)) return box;
            }
            throw new IllegalArgumentException(part);
        }

        @Override
        public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        }

        @Override
        public AnimatableInstanceCache getAnimatableInstanceCache() {
            return cache;
        }
    }

    private static Dummy spawn(GameTestHelper helper) {
        Dummy boss = new Dummy(helper.getLevel());
        boss.setPos(helper.absoluteVec(new Vec3(5.5, 2, 5.5)));
        helper.getLevel().addFreshEntity(boss);
        return boss;
    }

    /** Damage from something standing next to it. */
    private static DamageSource melee(GameTestHelper helper) {
        LivingEntity attacker = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 2, 1));
        return helper.getLevel().damageSources().mobAttack(attacker);
    }

    private static void same(GameTestHelper helper, Object expected, Object actual, String what) {
        boolean equal = expected instanceof Number a && actual instanceof Number b
                ? Math.abs(a.doubleValue() - b.doubleValue()) < 0.01 : expected.equals(actual);
        if (!equal) helper.fail(what + ": expected " + expected + " but was " + actual);
    }

    @GameTest(template = FLOOR)
    public static void partsTakeDifferentDamage(GameTestHelper helper) {
        Dummy boss = spawn(helper);
        DamageSource melee = melee(helper);
        same(helper, 10, boss.hit(null, 10, melee), "body");
        same(helper, 5, boss.hit("horn", 10, melee), "horn");
        same(helper, 20, boss.hit("belly", 10, melee), "belly");
        same(helper, 10, boss.hit("belly", 10, helper.getLevel().damageSources().explosion(null, null)), "explosion on the belly");
        helper.succeed();
    }

    @GameTest(template = FLOOR)
    public static void partsFollowTheBody(GameTestHelper helper) {
        Dummy boss = spawn(helper);
        boss.setNoAi(true);
        boss.setYRot(-90); // east
        boss.yBodyRot = -90;
        helper.runAfterDelay(5, () -> {
            Vec3 horn = boss.target("horn").position().subtract(boss.position());
            Vec3 wing = boss.target("wing").position().subtract(boss.position());
            if (horn.distanceTo(new Vec3(4, 4, 0)) > 0.2) helper.fail("horn at " + horn);
            if (wing.distanceTo(new Vec3(0, 6, 3)) > 0.2) helper.fail("wing at " + wing); // facing east, its right is south
            for (int i = 0; i < boss.getParts().length; i++) same(helper, boss.getId() + i + 1, boss.getParts()[i].getId(), "hitbox id");
            helper.succeed();
        });
    }

    @GameTest(template = FLOOR)
    public static void aFlinchInterruptsAndPasses(GameTestHelper helper) {
        Dummy boss = spawn(helper);
        DamageSource melee = melee(helper);
        helper.runAfterDelay(5, () -> {
            same(helper, true, boss.attacking, "attacking at first");
            boss.interruptible = false;
            boss.hit("horn", 44, melee);
            same(helper, Down.NONE, boss.down(), "during an attack that can't be interrupted");
            boss.interruptible = true;
            boss.hit("horn", 1, melee);
            same(helper, Down.FLINCH, boss.down(), "after it");
        });
        helper.runAfterDelay(15, () -> same(helper, false, boss.attacking, "attacking while it flinches"));
        helper.runAfterDelay(35, () -> {
            same(helper, Down.NONE, boss.down(), "a second later");
            same(helper, true, boss.attacking, "attacking again");
            helper.succeed();
        });
    }

    @GameTest(template = FLOOR, timeoutTicks = 200)
    public static void aBrokenWingTopplesItAndRecoversOnce(GameTestHelper helper) {
        Dummy boss = spawn(helper);
        DamageSource melee = melee(helper);
        boss.hit("wing", 61, melee);
        same(helper, true, boss.isBroken("wing"), "broken");
        same(helper, Down.TOPPLE, boss.down(), "down");
        helper.runAfterDelay(20, () -> same(helper, true, boss.isBroken("wing"), "still broken"));
        helper.runAfterDelay(50, () -> {
            same(helper, false, boss.isBroken("wing"), "recovered, so broken");
            same(helper, Down.TOPPLE, boss.down(), "still down");
            boss.hit("wing", 61, melee);
            same(helper, true, boss.isBroken("wing"), "broken again");
        });
        helper.runAfterDelay(150, () -> {
            same(helper, true, boss.isBroken("wing"), "broken for good");
            same(helper, Down.NONE, boss.down(), "up again");
            helper.succeed();
        });
    }

    @GameTest(template = FLOOR)
    public static void anExplosionWearsEveryPartButHurtsOnce(GameTestHelper helper) {
        Dummy boss = spawn(helper);
        DamageSource blast = helper.getLevel().damageSources().explosion(melee(helper).getEntity(), null);
        boss.hurt(blast, 60);
        for (Entity part : boss.getParts()) part.hurt(blast, 60);
        same(helper, 940, boss.getHealth(), "health");
        same(helper, true, boss.isBroken("horn") && boss.isBroken("wing"), "horn and wing broken");
        helper.succeed();
    }

    @GameTest(template = FLOOR, timeoutTicks = 1100)
    public static void itRagesThenTires(GameTestHelper helper) {
        Dummy boss = spawn(helper);
        double speed = boss.getAttributeValue(Attributes.MOVEMENT_SPEED), damage = boss.getAttributeValue(Attributes.ATTACK_DAMAGE);
        boss.hit(null, 260, melee(helper));
        same(helper, Mood.CALM, boss.mood(), "mood in the same tick");
        helper.runAfterDelay(5, () -> {
            same(helper, Mood.RAGE, boss.mood(), "mood after losing a quarter of its health");
            same(helper, speed * 1.2, boss.getAttributeValue(Attributes.MOVEMENT_SPEED), "speed in rage");
            same(helper, damage * 1.25, boss.getAttributeValue(Attributes.ATTACK_DAMAGE), "damage in rage");
        });
        helper.runAfterDelay(620, () -> {
            same(helper, Mood.TIRED, boss.mood(), "mood after 30 seconds");
            same(helper, speed * 0.7, boss.getAttributeValue(Attributes.MOVEMENT_SPEED), "speed while tired");
            same(helper, damage, boss.getAttributeValue(Attributes.ATTACK_DAMAGE), "damage while tired");
        });
        helper.runAfterDelay(920, () -> {
            same(helper, Mood.CALM, boss.mood(), "mood after 15 more");
            same(helper, speed, boss.getAttributeValue(Attributes.MOVEMENT_SPEED), "speed when calm");
            helper.succeed();
        });
    }

    @GameTest(template = FLOOR)
    public static void aPhaseStaggerEndsRage(GameTestHelper helper) {
        Dummy boss = spawn(helper);
        boss.hit(null, 260, melee(helper));
        helper.runAfterDelay(5, () -> {
            same(helper, Mood.RAGE, boss.mood(), "mood");
            boss.phaseStagger();
            same(helper, Mood.CALM, boss.mood(), "mood after the stagger");
            same(helper, Down.STAGGER, boss.down(), "down");
            helper.succeed();
        });
    }

    @GameTest(template = FLOOR)
    public static void aFightSurvivesSavingAndLoading(GameTestHelper helper) {
        Dummy boss = spawn(helper);
        DamageSource melee = melee(helper);
        boss.hit(null, 260, melee);
        helper.runAfterDelay(5, () -> {
            boss.hit("horn", 120, melee);
            CompoundTag saved = boss.saveWithoutId(new CompoundTag());
            Dummy copy = new Dummy(helper.getLevel());
            copy.load(saved);
            same(helper, true, copy.isBroken("horn"), "horn broken");
            same(helper, false, copy.isBroken("wing"), "wing broken");
            same(helper, Mood.RAGE, copy.mood(), "mood");
            same(helper, Down.FLINCH, copy.down(), "down");
            same(helper, boss.getAttributeValue(Attributes.MOVEMENT_SPEED), copy.getAttributeValue(Attributes.MOVEMENT_SPEED), "speed");
            helper.succeed();
        });
    }
}
