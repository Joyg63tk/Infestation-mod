package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.registry.ModItems;
import com.joyg63tk.jginfest.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Game events: attacks on hives (breaking or blowing up hive blocks), and pheromone glands dropped by arthropods. */
@EventBusSubscriber(modid = Infestation.MODID)
public final class HiveEvents {
    private HiveEvents() {}

    /** A player breaking any hive block attacks the hive it belongs to. */
    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getPlayer() == null) return;
        if (!event.getState().is(ModTags.HIVE_BLOCKS)) return;
        for (HiveCoreBlockEntity core : HiveCoreBlockEntity.coresContaining(level, event.getPos())) {
            core.markDamaged(event.getPos());
            core.onAttacked(level, event.getPlayer().getUUID());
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
            if (attacked) core.onAttacked(level, attacker);
        }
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
