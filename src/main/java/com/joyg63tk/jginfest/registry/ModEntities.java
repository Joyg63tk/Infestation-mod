package com.joyg63tk.jginfest.registry;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.entity.AcidSpit;
import com.joyg63tk.jginfest.entity.CorpseBeetle;
import com.joyg63tk.jginfest.entity.Lurker;
import com.joyg63tk.jginfest.entity.Spitter;
import com.joyg63tk.jginfest.entity.Swarmling;
import com.joyg63tk.jginfest.entity.ThornNeedle;
import com.joyg63tk.jginfest.entity.GaleDarter;
import com.joyg63tk.jginfest.entity.Thornreaper;
import com.joyg63tk.jginfest.entity.WindBlast;
import com.joyg63tk.jginfest.entity.WebShot;
import com.joyg63tk.jginfest.entity.Forager;
import com.joyg63tk.jginfest.entity.Grazer;
import com.joyg63tk.jginfest.entity.HiveQueen;
import com.joyg63tk.jginfest.entity.HiveWorker;
import com.joyg63tk.jginfest.entity.Replete;
import com.joyg63tk.jginfest.entity.Weaver;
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

    /** Worker that repairs the hive. MISC like the iron golem: workers don't count against any spawn cap. */
    public static final DeferredHolder<EntityType<?>, EntityType<Weaver>> WEAVER = ModRegistries.ENTITY_TYPES.register("weaver",
            () -> EntityType.Builder.of(Weaver::new, MobCategory.MISC)
                    .sized(0.9f, 0.6f)
                    .eyeHeight(0.45f)
                    .clientTrackingRange(8)
                    .build(Infestation.id("weaver").toString()));

    /** Worker that gathers food for the hive. */
    public static final DeferredHolder<EntityType<?>, EntityType<Forager>> FORAGER = ModRegistries.ENTITY_TYPES.register("forager",
            () -> EntityType.Builder.of(Forager::new, MobCategory.MISC)
                    .sized(1.1f, 0.8f)
                    .eyeHeight(0.5f)
                    .clientTrackingRange(8)
                    .build(Infestation.id("forager").toString()));

    /**
     * The Corpse Beetle, the hive's soldier. Its hitbox covers the shell (the horn and jaws reach past it) and
     * fits the hive's 3-block tunnels.
     */
    public static final DeferredHolder<EntityType<?>, EntityType<CorpseBeetle>> CORPSE_BEETLE = ModRegistries.ENTITY_TYPES.register("corpse_beetle",
            () -> EntityType.Builder.of(CorpseBeetle::new, MobCategory.MONSTER)
                    .sized(2.0f, 1.4f)
                    .eyeHeight(0.8f)
                    .clientTrackingRange(8)
                    .build(Infestation.id("corpse_beetle").toString()));

    /** Livestock of the grazer pens: a wide, flat aphid. MISC like the workers. */
    public static final DeferredHolder<EntityType<?>, EntityType<Grazer>> GRAZER = ModRegistries.ENTITY_TYPES.register("grazer",
            () -> EntityType.Builder.of(Grazer::new, MobCategory.MISC)
                    .sized(1.5f, 1.1f)
                    .eyeHeight(0.7f)
                    .clientTrackingRange(8)
                    .build(Infestation.id("grazer").toString()));

    /** Living storage of the scavenger stashes, which trades with players. Its hitbox covers the cone, not the mandibles. */
    public static final DeferredHolder<EntityType<?>, EntityType<Replete>> REPLETE = ModRegistries.ENTITY_TYPES.register("replete",
            () -> EntityType.Builder.of(Replete::new, MobCategory.MISC)
                    .sized(1.4f, 1.4f)
                    .eyeHeight(1.3f)
                    .clientTrackingRange(8)
                    .build(Infestation.id("replete").toString()));

    /**
     * The Spitter, the hive's ranged sentry. Its hitbox covers the body; the long legs splay out past it, and it fits
     * the hive's tunnels.
     */
    public static final DeferredHolder<EntityType<?>, EntityType<Spitter>> SPITTER = ModRegistries.ENTITY_TYPES.register("spitter",
            () -> EntityType.Builder.of(Spitter::new, MobCategory.MONSTER)
                    .sized(1.6f, 1.4f)
                    .eyeHeight(1.0f)
                    .clientTrackingRange(8)
                    .build(Infestation.id("spitter").toString()));

    /**
     * The Lurker, a trapdoor spider that ambushes from burrows in walls. The hitbox covers its body; the legs reach out
     * past it. While hidden in its burrow it has no collision and can't be hit.
     */
    public static final DeferredHolder<EntityType<?>, EntityType<Lurker>> LURKER = ModRegistries.ENTITY_TYPES.register("lurker",
            () -> EntityType.Builder.of(Lurker::new, MobCategory.MONSTER)
                    .sized(1.3f, 1.0f)
                    .eyeHeight(0.85f)
                    .clientTrackingRange(8)
                    .build(Infestation.id("lurker").toString()));

    /** The Swarmling, a small, spiny, fast-jumping burr flea that fights hit and run, in numbers. */
    public static final DeferredHolder<EntityType<?>, EntityType<Swarmling>> SWARMLING = ModRegistries.ENTITY_TYPES.register("swarmling",
            () -> EntityType.Builder.of(Swarmling::new, MobCategory.MONSTER)
                    .sized(0.6f, 0.45f)
                    .eyeHeight(0.3f)
                    .clientTrackingRange(8)
                    .build(Infestation.id("swarmling").toString()));

    /**
     * The Thornreaper, a 9-block giant mantis boss (Behemoth). The hitbox covers its body and raised neck; the long
     * abdomen, legs and scythes reach past it. It fits nowhere small: it lives on the surface.
     */
    public static final DeferredHolder<EntityType<?>, EntityType<Thornreaper>> THORNREAPER = ModRegistries.ENTITY_TYPES.register("thornreaper",
            () -> EntityType.Builder.of(Thornreaper::new, MobCategory.MONSTER)
                    .sized(3.5f, 5.5f)
                    .eyeHeight(5.0f)
                    .clientTrackingRange(16)
                    .build(Infestation.id("thornreaper").toString()));

    /**
     * The Gale Darter, a flying and swimming dragonfly-dragon boss (Behemoth), 25 blocks long. The hitbox covers its body;
     * its head, tail, legs, belly and wings have their own.
     */
    public static final DeferredHolder<EntityType<?>, EntityType<GaleDarter>> GALE_DARTER = ModRegistries.ENTITY_TYPES.register("gale_darter",
            () -> EntityType.Builder.of(GaleDarter::new, MobCategory.MONSTER)
                    .sized(3.5f, 5.5f)
                    .eyeHeight(4.0f)
                    .clientTrackingRange(16)
                    .updateInterval(2)
                    .build(Infestation.id("gale_darter").toString()));

    /** A ball of wind the Gale Darter spits. */
    public static final DeferredHolder<EntityType<?>, EntityType<WindBlast>> WIND_BLAST = ModRegistries.ENTITY_TYPES.register("wind_blast",
            () -> EntityType.Builder.<WindBlast>of(WindBlast::new, MobCategory.MISC)
                    .sized(1.2f, 1.2f)
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build(Infestation.id("wind_blast").toString()));

    /** A poison needle of the Thornreaper's needle spray. */
    public static final DeferredHolder<EntityType<?>, EntityType<ThornNeedle>> THORN_NEEDLE = ModRegistries.ENTITY_TYPES.register("thorn_needle",
            () -> EntityType.Builder.<ThornNeedle>of(ThornNeedle::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .clientTrackingRange(6)
                    .updateInterval(2)
                    .build(Infestation.id("thorn_needle").toString()));

    /** The Spitter's silk wad, which lands as a web trap. */
    public static final DeferredHolder<EntityType<?>, EntityType<WebShot>> WEB_SHOT = ModRegistries.ENTITY_TYPES.register("web_shot",
            () -> EntityType.Builder.<WebShot>of(WebShot::new, MobCategory.MISC)
                    .sized(0.4f, 0.4f)
                    .clientTrackingRange(4)
                    .updateInterval(10)
                    .build(Infestation.id("web_shot").toString()));

    /** The queen's and the Spitter's acid spit projectile. */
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
        event.put(WEAVER.get(), HiveWorker.createWorkerAttributes().build());
        event.put(FORAGER.get(), HiveWorker.createWorkerAttributes().build());
        event.put(CORPSE_BEETLE.get(), CorpseBeetle.createAttributes().build());
        event.put(SPITTER.get(), Spitter.createAttributes().build());
        event.put(LURKER.get(), Lurker.createAttributes().build());
        event.put(SWARMLING.get(), Swarmling.createAttributes().build());
        event.put(GALE_DARTER.get(), GaleDarter.createAttributes().build());
        event.put(THORNREAPER.get(), Thornreaper.createAttributes().build());
        event.put(GRAZER.get(), HiveWorker.createWorkerAttributes().build());
        event.put(REPLETE.get(), HiveWorker.createWorkerAttributes().build());
    }
}
