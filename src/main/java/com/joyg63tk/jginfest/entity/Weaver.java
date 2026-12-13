package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.entity.ai.RouteWalker;
import com.joyg63tk.jginfest.hive.HiveRoutes;
import com.joyg63tk.jginfest.hive.HiveWorkers;
import com.joyg63tk.jginfest.hive.plan.PlannedTunnel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;

/**
 * The hive's builder. Its core hands it holes in the walls, floors and ceilings as repair jobs: the Weaver
 * walks there through the hive, carrying a glob of resin, and works the glob into the hole. Killing Weavers
 * stalls the hive's repairs until the queen has laid new ones.
 * <p>
 * When the hive rebuilds a structure while a player is nearby, a Weaver goes out to work at the site.
 */
public class Weaver extends HiveWorker {
    /** Cargo value while it carries a resin glob. */
    public static final int CARGO_RESIN = 1;
    /** It works on a hole from this close... */
    private static final double REACH = 3.0;
    /** ...or, once it is stuck, from this far, spitting the resin into place. */
    private static final double REACH_THROUGH = 6.0;
    /** How far above or below itself it can set a block. */
    private static final double MAX_HEIGHT = 10;
    private static final int JOB_TIMEOUT = 1600;

    @Nullable
    private BlockPos errand;

    public Weaver(EntityType<? extends Weaver> type, Level level) {
        super(type, level, "weaver");
    }

    @Override
    public HiveWorkers.Kind kind() {
        return HiveWorkers.Kind.WEAVER;
    }

    @Override
    protected void applyStats() {
        setStats(InfestationConfig.WEAVER_HEALTH.get(), InfestationConfig.WEAVER_ARMOR.get(), InfestationConfig.WEAVER_SPEED.get());
    }

    @Override
    protected void registerWorkGoals() {
        goalSelector.addGoal(3, new ErrandGoal());
        goalSelector.addGoal(4, new RepairGoal());
    }

    @Override
    public void sendOnErrand(BlockPos site) {
        if (hiveCore() != null) errand = site.immutable();
    }

    @Nullable
    private ServerLevel serverLevel() {
        return level() instanceof ServerLevel level ? level : null;
    }

    /** Walks to a hole in the hive and seals it. */
    private final class RepairGoal extends Goal {
        private final RouteWalker walker = new RouteWalker(Weaver.this);
        @Nullable
        private HiveCoreBlockEntity.RepairJob job;
        private int workLeft;
        private int ticks;
        private int stuckChecks;
        private Vec3 lastCheck = Vec3.ZERO;

        RepairGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (errand != null || (tickCount + getId()) % 20 != 0) return false;
            HiveCoreBlockEntity core = core();
            if (core == null) return false;
            job = core.claimRepairJob(Weaver.this);
            return job != null;
        }

        @Override
        public boolean canContinueToUse() {
            return job != null && core() != null;
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void start() {
            HiveCoreBlockEntity core = core();
            if (core == null || job == null) return;
            walker.set(core.routeTo(blockPosition(), job.pos));
            workLeft = -1;
            ticks = 0;
            stuckChecks = 0;
            lastCheck = position();
            setCargo(CARGO_RESIN);
        }

        @Override
        public void stop() {
            setWorking(false);
            setCargo(0);
            getNavigation().stop();
            HiveCoreBlockEntity core = core();
            if (job != null && core != null) core.releaseRepairJob(job);
            job = null;
            walker.clear();
        }

        @Override
        public void tick() {
            HiveCoreBlockEntity core = core();
            ServerLevel level = serverLevel();
            if (core == null || level == null || job == null) return;
            if (!core.jobOpen(level, job)) {
                job = null;
                return;
            }
            Vec3 hole = Vec3.atCenterOf(job.pos);
            if (workLeft >= 0) {
                getLookControl().setLookAt(hole);
                if (--workLeft <= 0) {
                    core.finishRepairJob(level, job, true);
                    job = null;
                }
                return;
            }
            // Height matters little: Weavers spit resin up into ceilings and down into floors.
            double dx = hole.x - getX(), dz = hole.z - getZ(), dy = Math.abs(hole.y - getY());
            double d2 = dx * dx + dz * dz;
            if (d2 <= REACH * REACH && dy <= MAX_HEIGHT) {
                beginWork(core, level);
                return;
            }
            if (!walker.arrived()) walker.tick(1.0);
            else if (getNavigation().isDone() || ticks % 40 == 0) getNavigation().moveTo(hole.x, job.pos.getY(), hole.z, 1.0);
            if (++ticks % 100 == 0) {
                if (position().distanceToSqr(lastCheck) < 0.5) stuckChecks++;
                else stuckChecks = 0;
                lastCheck = position();
            }
            if (stuckChecks >= 3 || ticks > JOB_TIMEOUT) {
                if (d2 <= REACH_THROUGH * REACH_THROUGH && dy <= MAX_HEIGHT + 2) beginWork(core, level);
                else {
                    core.finishRepairJob(level, job, false);
                    job = null;
                }
            }
        }

        private void beginWork(HiveCoreBlockEntity core, ServerLevel level) {
            getNavigation().stop();
            setWorking(true);
            workLeft = core.buildTicks(level);
        }
    }

    /** Goes out to a structure the hive is rebuilding, works there for a while, and comes back in. */
    private final class ErrandGoal extends Goal {
        private static final int OUT = 0, TO_SITE = 1, WORK = 2, BACK = 3;
        private static final int WORK_TICKS = 200, SITE_TIMEOUT = 1200;
        private final RouteWalker walker = new RouteWalker(Weaver.this);
        private int phase;
        private int ticks;

        ErrandGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return errand != null && core() != null;
        }

        @Override
        public boolean canContinueToUse() {
            return errand != null && core() != null;
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void start() {
            HiveCoreBlockEntity core = core();
            List<PlannedTunnel> entrances = core == null ? List.of() : core.entrances();
            if (core == null || errand == null || entrances.isEmpty()) {
                errand = null;
                return;
            }
            phase = OUT;
            ticks = 0;
            if (core.inside(blockPosition())) walker.set(core.routeOut(blockPosition(), HiveRoutes.nearestEntrance(entrances, errand)));
            else walker.clear();
        }

        @Override
        public void stop() {
            setWorking(false);
            getNavigation().stop();
            walker.clear();
        }

        @Override
        public void tick() {
            HiveCoreBlockEntity core = core();
            if (core == null || errand == null) return;
            ticks++;
            switch (phase) {
                case OUT -> {
                    if (walker.tick(1.1)) {
                        phase = TO_SITE;
                        ticks = 0;
                    }
                }
                case TO_SITE -> {
                    if (distanceToSqr(Vec3.atCenterOf(errand)) < 36 || ticks > SITE_TIMEOUT) {
                        getNavigation().stop();
                        phase = WORK;
                        ticks = 0;
                    } else if (getNavigation().isDone() || ticks % 40 == 0) {
                        getNavigation().moveTo(errand.getX() + 0.5, errand.getY(), errand.getZ() + 0.5, 1.1);
                    }
                }
                case WORK -> {
                    setWorking(true);
                    getLookControl().setLookAt(Vec3.atCenterOf(errand));
                    if (ticks > WORK_TICKS) {
                        setWorking(false);
                        walker.set(core.routeIn(blockPosition(), getRandom()));
                        phase = BACK;
                    }
                }
                default -> {
                    if (walker.tick(1.0)) errand = null;
                }
            }
        }
    }

    @Override
    public void addAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (errand != null) tag.putLong("Errand", errand.asLong());
    }

    @Override
    public void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        errand = tag.contains("Errand") ? BlockPos.of(tag.getLong("Errand")) : null;
    }
}
