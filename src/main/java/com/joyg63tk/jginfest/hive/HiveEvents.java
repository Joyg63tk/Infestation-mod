package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.block.HiveDoorBlock;
import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.entity.HiveBound;
import com.joyg63tk.jginfest.entity.GaleDarter;
import com.joyg63tk.jginfest.entity.Thornreaper;
import com.joyg63tk.jginfest.entity.behemoth.Behemoth;
import com.joyg63tk.jginfest.registry.ModBlocks;
import com.joyg63tk.jginfest.registry.ModItems;
import com.joyg63tk.jginfest.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Game events: members opening hive doors, attacks on hives (breaking or blowing up hive blocks), and pheromone glands dropped by arthropods. */
@EventBusSubscriber(modid = Infestation.MODID)
public final class HiveEvents {
    /** Grudge per hive block broken. */
    private static final int GRUDGE_BLOCK = 1;
    /** Grudge per structure heart destroyed: farming structures still angers the hive. */
    private static final int GRUDGE_HEART = 5;
    /** Grudge per hit on a hive member. */
    private static final int GRUDGE_MEMBER_HIT = 1;
    /** Extra grudge for killing a hive member. */
    private static final int GRUDGE_MEMBER_KILL = 3;

    private HiveEvents() {}

    /** Hive members open the hive doors in front of them as they walk, checked five times a second. */
    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) return;
        if ((mob.tickCount + mob.getId()) % 4 != 0) return;
        if (HiveDoorBlock.isHiveMember(mob)) HiveDoorBlock.openFor(level, mob);
    }

    /** Nothing but players (and their pets) picks a fight with a Behemoth: undead and other mobs ignore it. */
    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null) return;
        if (!(target instanceof Thornreaper) && !(target instanceof Behemoth)) return;
        LivingEntity mob = event.getEntity();
        if (mob instanceof Player || mob instanceof OwnableEntity pet && pet.getOwnerUUID() != null) return;
        event.setCanceled(true);
    }

    /** The Gale Darter's claws don't open for a sneaking player: hitting its belly, or the drop, frees them. */
    @SubscribeEvent
    public static void onDismount(EntityMountEvent event) {
        if (event.isDismounting() && !event.getLevel().isClientSide && event.getEntityBeingMounted() instanceof GaleDarter darter
                && event.getEntityMounting().isAlive() && !event.getEntityMounting().isRemoved() && darter.isHolding()) event.setCanceled(true);
    }

    /** A player breaking any hive block attacks the hive it belongs to. */
    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getPlayer() == null) return;
        if (!event.getState().is(ModTags.HIVE_BLOCKS)) return;
        for (HiveCoreBlockEntity core : HiveCoreBlockEntity.coresContaining(level, event.getPos())) {
            core.markDamaged(event.getPos());
            core.onAttacked(level, event.getPlayer().getUUID(), grudgeFor(event.getState()));
        }
    }

    /** An explosion that hits hive blocks attacks the hive; whoever lit it is remembered as the attacker. */
    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        List<BlockPos> hit = new ArrayList<>();
        for (BlockPos pos : event.getAffectedBlocks()) if (level.getBlockState(pos).is(ModTags.HIVE_BLOCKS)) hit.add(pos);
        if (hit.isEmpty()) return;
        LivingEntity source = event.getExplosion().getIndirectSourceEntity();
        UUID attacker = source instanceof Player player ? player.getUUID() : null;
        int grudge = 0;
        for (BlockPos pos : hit) grudge += grudgeFor(level.getBlockState(pos));
        BlockPos center = hit.get(0);
        for (HiveCoreBlockEntity core : HiveCoreBlockEntity.loadedCores(level)) {
            if (core.getBlockPos().distManhattan(center) > 1024) continue;
            boolean attacked = false;
            for (BlockPos pos : hit) {
                if (core.contains(pos)) {
                    core.markDamaged(pos);
                    attacked = true;
                }
            }
            if (attacked) core.onAttacked(level, attacker, grudge);
        }
    }

    /** Grudge for breaking a hive block: a structure's heart counts five times a wall block. */
    private static int grudgeFor(BlockState state) {
        return state.is(ModBlocks.INFRASTRUCTURE_HEART.get()) ? GRUDGE_HEART : GRUDGE_BLOCK;
    }

    /**
     * A player hurting a hive member inside its hive wakes the hive: its defenders fought back, so the war is on.
     */
    @SubscribeEvent
    public static void onMemberHurt(LivingIncomingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level) || !target.getType().is(ModTags.HIVE_MEMBERS)) return;
        if (!(event.getSource().getEntity() instanceof Player player)) return;
        for (HiveCoreBlockEntity core : memberCores(level, target)) core.onAttacked(level, player.getUUID(), GRUDGE_MEMBER_HIT);
    }

    /** The loaded hives a member belongs to: the one it is bound to (even out foraging), and any it stands in. */
    private static List<HiveCoreBlockEntity> memberCores(ServerLevel level, LivingEntity member) {
        List<HiveCoreBlockEntity> cores = new ArrayList<>(HiveCoreBlockEntity.coresContaining(level, member.blockPosition()));
        if (member instanceof HiveBound bound && bound.hiveCore() != null && level.isLoaded(bound.hiveCore())
                && level.getBlockEntity(bound.hiveCore()) instanceof HiveCoreBlockEntity own && !cores.contains(own)) cores.add(own);
        return cores;
    }

    /**
     * A player killing a hive member discovers its hive: the hive wakes from dormancy and starts to grow. It
     * also deepens the hive's grudge against that player.
     */
    @SubscribeEvent
    public static void onMemberKilled(LivingDeathEvent event) {
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level) || !target.getType().is(ModTags.HIVE_MEMBERS)) return;
        if (!(event.getSource().getEntity() instanceof Player player)) return;
        HiveRegistry registry = HiveRegistry.get(level);
        if (target instanceof HiveBound bound && bound.hiveCore() != null) {
            HiveRegistry.Record record = registry.find(bound.hiveCore());
            if (record != null) {
                record.discovered = true;
                record.grudge.merge(player.getUUID(), GRUDGE_MEMBER_KILL, Integer::sum);
                record.attackers.add(player.getUUID());
                registry.setDirty();
            }
        }
        for (HiveCoreBlockEntity core : memberCores(level, target)) core.onAttacked(level, player.getUUID(), GRUDGE_MEMBER_KILL);
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel)) return;
        if (!(event.getSource().getEntity() instanceof Player)) return;
        if (!entity.getType().is(EntityTypeTags.ARTHROPOD) && !entity.getType().is(ModTags.HIVE_MEMBERS)) return;
        if (entity.getRandom().nextDouble() >= InfestationConfig.PHEROMONE_GLAND_CHANCE.get()) return;
        event.getDrops().add(new ItemEntity(entity.level(), entity.getX(), entity.getY(), entity.getZ(),
                new ItemStack(ModItems.PHEROMONE_GLAND.get())));
    }
}
