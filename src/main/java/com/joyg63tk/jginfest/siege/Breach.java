package com.joyg63tk.jginfest.siege;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Finding the block between a hive mob and its target: a vehicle hull shielding the target, or a wall it can't get
 * past. Every hive mob that attacks uses this, so new mobs get the same baseline: they hit what is in the way with
 * their normal attacks and {@link HullDamage} decides what breaks.
 */
public final class Breach {
    private Breach() {}

    /**
     * A block in the way. {@code pos} is where the block really is (inside a vehicle's plot for a vehicle block);
     * {@code point} is the spot that was hit, in the world, where the mob should face and aim.
     */
    public record Obstacle(BlockPos pos, Vec3 point, boolean vehicle) {}

    /**
     * The first damageable block on the line from the mob to its target, no farther than {@code maxDistance} from the
     * mob, or null. It looks along two lines, from the mob's eyes and from its knees, so it finds low walls and hulls
     * as well as ones at head height. On a vehicle it goes for a block in the priority_hull_targets tag if one is
     * close by.
     */
    @Nullable
    public static Obstacle between(Mob mob, Entity target, double maxDistance) {
        return between(mob, target, maxDistance, state -> true);
    }

    /** As {@link #between(Mob, Entity, double)}, skipping blocks the mob's attack can't hurt (such as glass for acid). */
    @Nullable
    public static Obstacle between(Mob mob, Entity target, double maxDistance, Predicate<BlockState> hurtable) {
        Level level = mob.level();
        Vec3 to = new Vec3(target.getX(), target.getY(0.5), target.getZ());
        Obstacle best = null;
        double bestDist = Double.MAX_VALUE;
        double[] heights = {mob.getEyeY(), mob.getY() + Math.min(0.5, mob.getBbHeight() * 0.4)};
        for (double y : heights) {
            Vec3 from = new Vec3(mob.getX(), y, mob.getZ());
            BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
            if (hit.getType() != HitResult.Type.BLOCK) continue;
            Vec3 point = SableCompat.toWorld(level, hit.getLocation());
            double dist = point.distanceTo(from);
            if (dist > maxDistance || dist >= bestDist) continue;
            BlockPos pos = hit.getBlockPos();
            if (!HullDamage.canDamage(level, pos, mob) || !hurtable.test(level.getBlockState(pos))) continue;
            best = new Obstacle(pos.immutable(), point, SableCompat.isVehicleBlock(level, pos));
            bestDist = dist;
        }
        if (best != null && best.vehicle()) best = preferPriority(mob, best, maxDistance, hurtable);
        return best;
    }

    /** Swaps a vehicle obstacle for a priority hull target (an engine, a propeller) within 2 blocks of it, if any. */
    private static Obstacle preferPriority(Mob mob, Obstacle found, double maxDistance, Predicate<BlockState> hurtable) {
        Level level = mob.level();
        if (level.getBlockState(found.pos()).is(ModTags.PRIORITY_HULL_TARGETS)) return found;
        Obstacle best = null;
        double bestDist = Double.MAX_VALUE;
        Vec3 eye = mob.getEyePosition();
        for (BlockPos p : BlockPos.betweenClosed(found.pos().offset(-2, -2, -2), found.pos().offset(2, 2, 2))) {
            BlockState state = level.getBlockState(p);
            if (!state.is(ModTags.PRIORITY_HULL_TARGETS) || !hurtable.test(state) || !SableCompat.isVehicleBlock(level, p)) continue;
            Vec3 point = SableCompat.toWorld(level, Vec3.atCenterOf(p));
            double dist = point.distanceTo(eye);
            if (dist > maxDistance + 0.5 || dist >= bestDist || !HullDamage.canDamage(level, p, mob)) continue;
            best = new Obstacle(p.immutable(), point, true);
            bestDist = dist;
        }
        return best != null ? best : found;
    }

    /** Distance from the mob's eyes to an obstacle's hit point. */
    public static double distance(Mob mob, Obstacle obstacle) {
        return mob.getEyePosition().distanceTo(obstacle.point());
    }

    /**
     * Per-mob memory for melee breaching: decides, a few times a second, whether the mob should stop going for its
     * target and attack the block in its way instead. It does when the block belongs to a vehicle (a hull shielding
     * the target, or a vehicle the target rides), or when the mob has been unable to reach its target for
     * {@code block_damage.stuckSeconds}.
     */
    public static final class Tracker {
        private static final int CHECK_EVERY = 10;

        private final Mob mob;
        /** How far past its eyes the mob's attacks reach a block. */
        private final double reach;
        @Nullable
        private Obstacle obstacle;
        private int timer;
        private int stuckTicks;
        @Nullable
        private Vec3 lastPos;

        public Tracker(Mob mob, double reach) {
            this.mob = mob;
            this.reach = reach;
        }

        /** Forget the current obstacle, for example when the mob loses its target. */
        public void reset() {
            obstacle = null;
            stuckTicks = 0;
            lastPos = null;
        }

        /** Call every tick while the mob is going for {@code target}. Returns the block to attack, or null to carry on. */
        @Nullable
        public Obstacle update(LivingEntity target) {
            if (obstacle != null && mob.level().getBlockState(obstacle.pos()).isAir()) obstacle = null;
            if (--timer > 0) return obstacle;
            timer = CHECK_EVERY;
            Vec3 pos = mob.position();
            boolean moved = lastPos == null || pos.distanceToSqr(lastPos) > 0.3 * 0.3;
            lastPos = pos;
            boolean cantReach = !moved || noPath();
            stuckTicks = cantReach ? stuckTicks + CHECK_EVERY : 0;
            Obstacle found = between(mob, target, reach + 6);
            if (found == null) {
                obstacle = null;
                return null;
            }
            boolean shielded = found.vehicle() || SableCompat.isOnVehicle(target);
            boolean stuck = stuckTicks >= InfestationConfig.BREACH_STUCK_SECONDS.get() * 20;
            obstacle = shielded || stuck ? found : null;
            return obstacle;
        }

        /** True if the obstacle is close enough to hit. */
        public boolean inReach(Obstacle o) {
            return distance(mob, o) <= reach;
        }

        private boolean noPath() {
            Path path = mob.getNavigation().getPath();
            return path != null && path.isDone() || path != null && !path.canReach();
        }
    }
}
