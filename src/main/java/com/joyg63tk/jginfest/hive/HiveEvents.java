package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.registry.ModItems;
import com.joyg63tk.jginfest.registry.ModTags;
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

/** Game events: attacks on hives, and pheromone glands dropped by arthropods. */
@EventBusSubscriber(modid = Infestation.MODID)
public final class HiveEvents {
    private HiveEvents() {}

    /** A player breaking any hive block attacks the hive it belongs to. */
    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getPlayer() == null) return;
        if (!event.getState().is(ModTags.HIVE_BLOCKS)) return;
        for (HiveCoreBlockEntity core : HiveCoreBlockEntity.coresContaining(level, event.getPos())) core.onAttacked(level);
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
