package com.joyg63tk.jginfest.registry;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.entity.AcidSpit;
import com.joyg63tk.jginfest.entity.HiveQueen;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

@EventBusSubscriber(modid = Infestation.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class ModEntities {
    /** The hive queen. Her hitbox is narrower than her 5.5-block body so she fits her chamber's doorways and turns. */
    public static final DeferredHolder<EntityType<?>, EntityType<HiveQueen>> HIVE_QUEEN = ModRegistries.ENTITY_TYPES.register("hive_queen",
            () -> EntityType.Builder.of(HiveQueen::new, MobCategory.MONSTER)
                    .sized(3.0f, 1.9f)
                    .eyeHeight(1.2f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .build(Infestation.id("hive_queen").toString()));

    /** The queen's acid spit projectile. */
    public static final DeferredHolder<EntityType<?>, EntityType<AcidSpit>> ACID_SPIT = ModRegistries.ENTITY_TYPES.register("acid_spit",
            () -> EntityType.Builder.<AcidSpit>of(AcidSpit::new, MobCategory.MISC)
                    .sized(0.4f, 0.4f)
                    .clientTrackingRange(4)
                    .updateInterval(10)
                    .build(Infestation.id("acid_spit").toString()));

    private ModEntities() {}

    static void init() {}

    @SubscribeEvent
    public static void onAttributes(EntityAttributeCreationEvent event) {
        event.put(HIVE_QUEEN.get(), HiveQueen.createAttributes().build());
    }
}
