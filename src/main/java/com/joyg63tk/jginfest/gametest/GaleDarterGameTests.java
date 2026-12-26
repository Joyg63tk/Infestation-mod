package com.joyg63tk.jginfest.gametest;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.entity.GaleDarter;
import com.joyg63tk.jginfest.entity.GaleDarter.Attack;
import com.joyg63tk.jginfest.entity.behemoth.BehemothPart;
import com.joyg63tk.jginfest.entity.behemoth.Down;
import com.joyg63tk.jginfest.entity.behemoth.Temper.Mood;
import com.joyg63tk.jginfest.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * The Gale Darter in a running server, against a very tough cow. It needs far more room than a test structure, so each
 * test has its own field out on the flat world, well away from the structures.
 */
@GameTestHolder(Infestation.MODID)
@PrefixGameTestTemplate(false)
public final class GaleDarterGameTests {
    private static final String FLOOR = "gametest_floor";
    /** Chunks kept loaded around the middle of a field. */
    private static final int REACH = 5;
    /** Surface of the pool above the ground, and how far it reaches from the middle of the field. */
    private static final int POOL_DEPTH = 8, POOL_HALF = 22;

    private GaleDarterGameTests() {
    }

    /** A field, with a Gale Darter in the middle facing south, and its prey. */
    private static final class Field {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos middle;
        GaleDarter boss;
        Cow prey;

        Field(GameTestHelper helper, int number) {
            this.helper = helper;
            this.level = helper.getLevel();
            BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(400 + number * 256, 0, 400);
            for (int x = -REACH; x <= REACH; x++) {
                for (int z = -REACH; z <= REACH; z++) {
                    level.getChunk((far.getX() >> 4) + x, (far.getZ() >> 4) + z);
                    level.setChunkForced((far.getX() >> 4) + x, (far.getZ() >> 4) + z, true);
                }
            }
            this.middle = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, far);
        }

        void done() {
            boss.discard();
            prey.discard();
            for (int x = -REACH; x <= REACH; x++) {
                for (int z = -REACH; z <= REACH; z++) level.setChunkForced((middle.getX() >> 4) + x, (middle.getZ() >> 4) + z, false);
            }
            helper.succeed();
        }

        Vec3 at(double x, double y, double z) {
            return Vec3.atBottomCenterOf(middle).add(x, y, z);
        }

        /** @param mode 0 on foot, 1 flying, 2 swimming */
        void begin(Vec3 bossAt, int mode, Vec3 preyAt) {
            begin(bossAt, mode, preyAt, tag -> {
            });
        }

        void begin(Vec3 bossAt, int mode, Vec3 preyAt, Consumer<CompoundTag> state) {
            boss = new GaleDarter(ModEntities.GALE_DARTER.get(), level);
            boss.setPos(bossAt);
            CompoundTag tag = boss.saveWithoutId(new CompoundTag());
            tag.putByte("Mode", (byte) mode);
            state.accept(tag);
            boss.load(tag);
            boss.setHealth(boss.getMaxHealth());
            level.addFreshEntity(boss);
            prey = new Cow(EntityType.COW, level);
            prey.setPos(preyAt);
            prey.setNoAi(true);
            prey.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            prey.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            prey.setHealth(1000);
            level.addFreshEntity(prey);
            boss.setTarget(prey);
        }

        boolean preyHurt() {
            return prey.getHealth() < 1000;
        }

        /** Hits a part for this much, past the invulnerable moment. */
        void hit(String part, float amount) {
            boss.invulnerableTime = 0;
            box(part).hurt(source(), amount);
        }

        DamageSource source() {
            return level.damageSources().mobAttack(prey);
        }

        BehemothPart box(String part) {
            for (Entity e : boss.getParts()) if (e instanceof BehemothPart p && p.hitbox().part().equals(part)) return p;
            throw new IllegalArgumentException(part);
        }

        void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
            for (BlockPos p : BlockPos.betweenClosed(middle.offset(x0, y0, z0), middle.offset(x1, y1, z1))) level.setBlock(p, state, Block.UPDATE_CLIENTS);
        }

        /** A raised pool, with a stone shore as high as the water to its south. */
        void pool() {
            int h = POOL_HALF;
            fill(-h - 1, 0, -h - 1, h + 1, POOL_DEPTH - 1, h + 16, Blocks.STONE.defaultBlockState());
            fill(-h, 1, -h, h, POOL_DEPTH - 1, h, Blocks.WATER.defaultBlockState());
        }

        /** Waits until something holds, checking every tick. */
        void until(String what, int within, BooleanSupplier holds, Runnable then) {
            if (holds.getAsBoolean()) then.run();
            else if (within <= 0) {
                helper.fail(what + " never happened; boss " + boss.saveWithoutId(new CompoundTag()).getAsString().replaceAll("Attributes:\\[.*?\\}\\],?", "")
                        + " prey " + prey.position() + " health " + prey.getHealth());
            } else helper.runAfterDelay(1, () -> until(what, within - 1, holds, then));
        }
    }

    @GameTest(template = FLOOR, batch = "gale1", timeoutTicks = 200)
    public static void theHornChargeHits(GameTestHelper helper) {
        Field f = new Field(helper, 1);
        f.begin(f.at(0, 0, 0), 0, f.at(0, 0, 16));
        f.boss.start(Attack.CHARGE, f.prey);
        f.until("the charge hitting", 80, f::preyHurt, () -> f.until("landing", 60, () -> !f.boss.isFlying(), f::done));
    }

    @GameTest(template = FLOOR, batch = "gale2", timeoutTicks = 300)
    public static void itsHornSticksInAWall(GameTestHelper helper) {
        Field f = new Field(helper, 2);
        f.fill(-8, 0, 20, 8, 9, 22, Blocks.STONE.defaultBlockState());
        f.begin(f.at(0, 0, 0), 0, f.at(0, 0, 16));
        f.boss.start(Attack.CHARGE, f.prey);
        f.until("the horn sticking", 80, f.boss::isStuck, () -> f.until("it getting loose", 130, () -> !f.boss.isStuck(), f::done));
    }

    @GameTest(template = FLOOR, batch = "gale3", timeoutTicks = 200)
    public static void theTailSweepsOnlyTheSideItCurlsTo(GameTestHelper helper) {
        Field f = new Field(helper, 3);
        // it faces south, so its right is west
        f.begin(f.at(0, 0, 0), 0, f.at(-5, 0, -10));
        Cow other = new Cow(EntityType.COW, f.level);
        other.setPos(f.at(6, 0, -9));
        other.setNoAi(true);
        f.level.addFreshEntity(other);
        f.boss.start(Attack.SWEEP, f.prey);
        f.until("the sweep hitting", 40, f::preyHurt, () -> helper.runAfterDelay(20, () -> {
            if (other.getHealth() < other.getMaxHealth()) helper.fail("it hit the other side too");
            other.discard();
            f.done();
        }));
    }

    @GameTest(template = FLOOR, batch = "gale4", timeoutTicks = 200)
    public static void theSnapHitsInFront(GameTestHelper helper) {
        Field f = new Field(helper, 4);
        f.begin(f.at(0, 0, 0), 0, f.at(0, 0, 6));
        f.boss.start(Attack.SNAP, f.prey);
        f.until("the snap hitting", 30, f::preyHurt, f::done);
    }

    @GameTest(template = FLOOR, batch = "gale5", timeoutTicks = 200)
    public static void theGustHitsAndShowsItsBelly(GameTestHelper helper) {
        Field f = new Field(helper, 5);
        f.begin(f.at(0, 0, 0), 0, f.at(0, 0, 10));
        float full = f.boss.getHealth();
        f.hit("belly", 20);
        if (f.boss.getHealth() < full) helper.fail("the belly was hit while it was hidden");
        f.boss.start(Attack.GUST, f.prey);
        f.until("the belly showing", 30, f.boss::isBellyExposed, () -> f.until("the gust hitting", 60, f::preyHurt, () -> {
            float before = f.boss.getHealth();
            f.hit("belly", 5);
            if (before - f.boss.getHealth() < 6) helper.fail("the belly only took " + (before - f.boss.getHealth()));
            f.done();
        }));
    }

    @GameTest(template = FLOOR, batch = "gale6", timeoutTicks = 400)
    public static void itSnatchesCarriesAndDrops(GameTestHelper helper) {
        Field f = new Field(helper, 6);
        f.begin(f.at(0, 8, 0), 1, f.at(0, 0, 12));
        f.boss.start(Attack.SNATCH, f.prey);
        f.until("the grab", 120, f.boss::isHolding, () -> f.until("the drop", 60, () -> !f.boss.isHolding(), () -> {
            if (f.prey.isPassenger()) helper.fail("still in its claws");
            if (f.prey.getY() < f.middle.getY() + 5) helper.fail("dropped from only " + (f.prey.getY() - f.middle.getY()));
            f.done();
        }));
    }

    @GameTest(template = FLOOR, batch = "gale7", timeoutTicks = 400)
    public static void aHitOnTheBellyFreesItsPrey(GameTestHelper helper) {
        Field f = new Field(helper, 7);
        f.begin(f.at(0, 8, 0), 1, f.at(0, 0, 12));
        f.boss.start(Attack.SNATCH, f.prey);
        f.until("the grab", 120, f.boss::isHolding, () -> helper.runAfterDelay(3, () -> {
            f.hit("belly", 5);
            if (f.boss.isHolding() || f.prey.isPassenger()) helper.fail("it held on");
            f.done();
        }));
    }

    @GameTest(template = FLOOR, batch = "gale8", timeoutTicks = 300)
    public static void twoBrokenWingsBringItDown(GameTestHelper helper) {
        Field f = new Field(helper, 8);
        f.begin(f.at(0, 9, 0), 1, f.at(0, 0, 20));
        f.boss.getAttribute(Attributes.ARMOR).setBaseValue(0);
        f.hit("wing_fore_r", 25);
        if (!f.boss.isBroken("wing_fore_r") || !f.boss.canFly()) helper.fail("one broken wing must not ground it");
        f.hit("wing_hind_l", 25);
        if (f.boss.canFly() || f.boss.down() != Down.TOPPLE) helper.fail("two broken wings must ground and topple it");
        f.until("the crash", 60, f.boss::onGround, () -> helper.runAfterDelay(200, () -> {
            if (f.boss.isFlying()) helper.fail("it took off with two broken wings");
            f.done();
        }));
    }

    @GameTest(template = FLOOR, batch = "gale9", timeoutTicks = 500)
    public static void itBreachesOntoTheShore(GameTestHelper helper) {
        Field f = new Field(helper, 9);
        f.pool();
        f.begin(f.at(0, POOL_DEPTH - 5, 8), 2, f.at(0, POOL_DEPTH, POOL_HALF + 4));
        f.boss.start(Attack.BREACH, f.prey);
        f.until("the breach hitting", 140, f::preyHurt, () -> {
            if (!f.boss.isBellyExposed()) helper.fail("its belly should show as it lands");
            f.done();
        });
    }

    @GameTest(template = FLOOR, batch = "gale10", timeoutTicks = 500)
    public static void theFinWaveHitsTheShoreAndABlastDrivesItOut(GameTestHelper helper) {
        Field f = new Field(helper, 10);
        f.pool();
        f.begin(f.at(0, POOL_DEPTH - 5, 10), 2, f.at(0, POOL_DEPTH, POOL_HALF + 2));
        f.boss.start(Attack.WAVE, f.prey);
        f.until("the wave hitting", 100, f::preyHurt, () -> {
            if (!f.boss.isSwimmingDeep()) helper.fail("it left the water");
            f.boss.invulnerableTime = 0;
            f.boss.hurt(f.level.damageSources().explosion(f.prey, f.prey), 10);
            f.until("landing stunned", 60, () -> f.boss.down() == Down.TOPPLE && !f.boss.isInWater(), f::done);
        });
    }

    /** A whole fight, with steady damage: it fights in the air and on foot, flees once, sleeps, wakes and dies. */
    @GameTest(template = FLOOR, batch = "gale11", timeoutTicks = 6000)
    public static void aWholeFight(GameTestHelper helper) {
        Field f = new Field(helper, 11);
        f.begin(f.at(0, 0, 0), 0, f.at(0, 0, 20));
        int[] hits = new int[1], flew = new int[1];
        float[] last = {1000};
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (f.boss.isFlying()) flew[0]++;
            if (f.prey.getHealth() < last[0]) hits[0]++;
            f.prey.setHealth(1000);
            last[0] = f.prey.getHealth();
            if (f.boss.isAsleep()) {
                if (hits[0] < 8) helper.fail("it only landed " + hits[0] + " hits");
                if (flew[0] < 400) helper.fail("it only flew for " + flew[0] + " ticks");
                f.boss.invulnerableTime = 0;
                f.boss.hurt(f.source(), 4);
                if (f.boss.isAsleep() || !f.boss.isAlive()) helper.fail("the first hit must wake it, not kill it");
                f.boss.kill();
                f.until("its body going", 120, f.boss::isRemoved, f::done);
                return;
            }
            if (f.boss.tickCount % 40 == 0) {
                f.boss.invulnerableTime = 0;
                f.boss.hurt(f.source(), 11);
            }
            helper.runAfterDelay(1, () -> tick[0].run());      // the runner keys them by instance: always a new one
        };
        tick[0].run();
    }

    @GameTest(template = FLOOR, batch = "gale14", timeoutTicks = 300)
    public static void itSpitsWindBlastsFromTheAir(GameTestHelper helper) {
        Field f = new Field(helper, 14);
        f.begin(f.at(0, 9, 0), 1, f.at(0, 0, 24));
        f.boss.start(Attack.BLAST, f.prey);
        f.until("the first blast hitting", 80, f::preyHurt, () -> {
            f.prey.setHealth(1000);
            f.until("the second blast hitting", 40, f::preyHurt, () -> {
                if (!f.boss.isFlying()) helper.fail("it should still hover");
                f.done();
            });
        });
    }

    /** A wall between them stops every blast. */
    @GameTest(template = FLOOR, batch = "gale15", timeoutTicks = 300)
    public static void aWallStopsWindBlasts(GameTestHelper helper) {
        Field f = new Field(helper, 15);
        f.begin(f.at(0, 9, 0), 1, f.at(0, 0, 24));
        f.boss.start(Attack.BLAST, f.prey);
        f.fill(-6, 0, 21, 6, 6, 21, Blocks.STONE.defaultBlockState());
        helper.runAfterDelay(100, () -> {
            if (f.preyHurt()) helper.fail("a blast went through the wall");
            f.done();
        });
    }

    @GameTest(template = FLOOR, batch = "gale12", timeoutTicks = 500)
    public static void aDrinkRefreshesIt(GameTestHelper helper) {
        Field f = new Field(helper, 12);
        f.pool();
        f.begin(f.at(0, POOL_DEPTH, POOL_HALF + 9), 0, f.at(0, 0, 60), tag -> {
            tag.putInt("Mood", Mood.TIRED.ordinal());
            tag.putInt("MoodTicks", 100000);
        });
        f.until("the end of its tiredness", 400, () -> !f.boss.isTired(), f::done);
    }

    @GameTest(template = FLOOR, batch = "gale13", timeoutTicks = 900)
    public static void inItsWaterPhaseItTakesToTheWater(GameTestHelper helper) {
        Field f = new Field(helper, 13);
        f.pool();
        f.begin(f.at(0, POOL_DEPTH + 9, POOL_HALF + 9), 1, f.at(0, POOL_DEPTH, POOL_HALF + 3), tag -> tag.putInt("Phase", 3));
        f.until("going into the water", 400, f.boss::isSwimmingDeep, () -> {
            f.prey.setHealth(1000);
            f.until("an attack from the water hitting", 400, f::preyHurt, f::done);
        });
    }
}
