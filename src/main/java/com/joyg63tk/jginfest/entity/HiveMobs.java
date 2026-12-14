package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.entity.ai.HiveWalkNodeEvaluator;
import com.joyg63tk.jginfest.hive.HiveAwake;
import com.joyg63tk.jginfest.registry.ModItems;
import com.joyg63tk.jginfest.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.PathFinder;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimationState;

import java.util.Set;

/** Behaviour shared by the mobs that live in a hive (workers and soldiers). */
public final class HiveMobs {
    private HiveMobs() {}

    /** Ground navigation that walks through closed hive doors. */
    public static PathNavigation navigation(Mob mob, Level level) {
        return new GroundPathNavigation(mob, level) {
            @Override
            protected PathFinder createPathFinder(int maxVisitedNodes) {
                this.nodeEvaluator = new HiveWalkNodeEvaluator();
                this.nodeEvaluator.setCanPassDoors(true);
                return new PathFinder(this.nodeEvaluator, maxVisitedNodes);
            }
        };
    }

    /**
     * Hive members don't shove each other: in narrow tunnels and doorways a big mob would otherwise block
     * or push smaller ones into walls and doors. They still push, and are pushed by, everything else.
     */
    public static boolean shouldPush(Entity self, Entity other) {
        return !(self.getType().is(ModTags.HIVE_MEMBERS) && other.getType().is(ModTags.HIVE_MEMBERS));
    }

    /**
     * Whether a GeckoLib model should play its walk cycle. GeckoLib's own check needs a fairly fast synced
     * velocity, which slow crawlers such as the queen never reach; the limb swing, worked out from how far
     * the mob really moved, catches them too.
     */
    public static boolean isWalking(AnimationState<?> state) {
        return state.isMoving() || state.getLimbSwingAmount() > WALK_LIMB_SWING;
    }

    /** Limb swing above which a mob counts as walking: about 0.015 blocks per tick. */
    private static final float WALK_LIMB_SWING = 0.06f;

    /** The hive's own hazards don't hurt arthropods: magma floors, lava and fire blocks. */
    public static boolean isHiveHazard(DamageSource source) {
        return source.is(DamageTypes.HOT_FLOOR) || source.is(DamageTypes.LAVA) || source.is(DamageTypes.IN_FIRE)
                || source.is(DamageTypes.CAMPFIRE);
    }

    /** Lava and fire blocks don't set an arthropod alight; a player's fire (Fire Aspect, Flame) still does. */
    public static void clearHiveFire(Mob mob) {
        if (!mob.level().isClientSide && mob.getRemainingFireTicks() > 0 && (mob.isInLava()
                || mob.level().getBlockStatesIfLoaded(mob.getBoundingBox()).anyMatch(s -> s.is(BlockTags.FIRE)))) {
            mob.clearFire();
        }
    }

    /** True for a player the hive treats as an intruder: not creative or spectator, and no Royal Pheromone Gland. */
    public static boolean isIntruder(LivingEntity entity) {
        if (!(entity instanceof Player player) || player.isCreative() || player.isSpectator()) return false;
        return !player.getInventory().hasAnyOf(Set.of(ModItems.ROYAL_PHEROMONE_GLAND.get()));
    }

    /** Alarm scent: hostile hive members within {@code range} that have no target turn on the attacker. */
    public static void raiseAlarm(Mob self, LivingEntity attacker, double range) {
        for (Mob mob : self.level().getEntitiesOfClass(Mob.class, self.getBoundingBox().inflate(range),
                m -> m != self && m instanceof Enemy && m.getType().is(ModTags.HIVE_MEMBERS) && m.getTarget() == null)) {
            mob.setTarget(attacker);
        }
    }

    /** What a dweller should do after {@link #checkHive}. */
    public enum HiveStatus {
        /** All is well (or the mob has no hive). */
        STAY,
        /** The core took it into its count: remember that. */
        ADOPTED,
        /** Its hive is asleep or unloaded, or already replaced it: remove it (not kill it). */
        GO_INSIDE,
        /** Its hive was eradicated: it carries on with no hive. */
        ORPHANED
    }

    /**
     * Keeps a dweller in step with its hive: one whose hive is asleep or unloaded goes back inside, one whose
     * hive was destroyed is left on its own, and one that just loaded signs in with its core.
     */
    public static HiveStatus checkHive(ServerLevel level, Mob mob, @Nullable BlockPos hiveCore, boolean adopted, boolean claimed) {
        // A claimed wild arthropod is not in the hive's count: it never signs in with the core and never goes inside.
        if (hiveCore != null && claimed) {
            if (!level.isLoaded(hiveCore)) return HiveStatus.STAY;
            return level.getBlockEntity(hiveCore) instanceof HiveCoreBlockEntity ? HiveStatus.STAY : HiveStatus.ORPHANED;
        }
        return checkHive(level, mob, hiveCore, adopted);
    }

    public static HiveStatus checkHive(ServerLevel level, Mob mob, @Nullable BlockPos hiveCore, boolean adopted) {
        if (hiveCore == null) return HiveStatus.STAY;
        if (!level.isLoaded(hiveCore)) return HiveStatus.GO_INSIDE;
        if (!(level.getBlockEntity(hiveCore) instanceof HiveCoreBlockEntity core)) return HiveStatus.ORPHANED;
        if (!HiveAwake.isAwake(level, hiveCore)) return HiveStatus.GO_INSIDE;
        if (!adopted) return core.adopt(level, mob) ? HiveStatus.ADOPTED : HiveStatus.GO_INSIDE;
        return HiveStatus.STAY;
    }
}
