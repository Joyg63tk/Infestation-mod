package com.joyg63tk.jginfest.client;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.registry.ModEntities;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/**
 * Client-only entry point: config screen and entity renderers.
 */
@Mod(value = Infestation.MODID, dist = Dist.CLIENT)
public class InfestationClient {
    public InfestationClient(IEventBus modEventBus, ModContainer container) {
        // Lets players edit the mod's config from the Mods screen.
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modEventBus.addListener(InfestationClient::clientSetup);
        modEventBus.addListener(InfestationClient::registerRenderers);
        modEventBus.addListener(ThornParticle::register);
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.HIVE_QUEEN.get(), HiveQueenRenderer::new);
        event.registerEntityRenderer(ModEntities.WEAVER.get(), ctx -> new HiveWorkerRenderer<>(ctx, "weaver", 0.4f));
        event.registerEntityRenderer(ModEntities.FORAGER.get(), ctx -> new HiveWorkerRenderer<>(ctx, "forager", 0.4f));
        event.registerEntityRenderer(ModEntities.CORPSE_BEETLE.get(), CorpseBeetleRenderer::new);
        event.registerEntityRenderer(ModEntities.SPITTER.get(), SpitterRenderer::new);
        event.registerEntityRenderer(ModEntities.LURKER.get(), LurkerRenderer::new);
        event.registerEntityRenderer(ModEntities.SWARMLING.get(), SwarmlingRenderer::new);
        event.registerEntityRenderer(ModEntities.GALE_DARTER.get(), GaleDarterRenderer::new);
        event.registerEntityRenderer(ModEntities.THORNREAPER.get(), ThornreaperRenderer::new);
        event.registerEntityRenderer(ModEntities.GRAZER.get(), ctx -> new HiveWorkerRenderer<>(ctx, "grazer", 0.8f));
        // The Replete has no head to turn: its mouth sits on top of its cone.
        event.registerEntityRenderer(ModEntities.REPLETE.get(), ctx -> new HiveWorkerRenderer<>(ctx, "replete", 0.8f, false));
        // The acid spit, the web shot and the thorn needle are drawn with particles only.
        event.registerEntityRenderer(ModEntities.ACID_SPIT.get(), NoopRenderer::new);
        event.registerEntityRenderer(ModEntities.WEB_SHOT.get(), NoopRenderer::new);
        event.registerEntityRenderer(ModEntities.WIND_BLAST.get(), NoopRenderer::new);
        event.registerEntityRenderer(ModEntities.THORN_NEEDLE.get(), NoopRenderer::new);
    }

    private static void clientSetup(FMLClientSetupEvent event) {
        Infestation.LOGGER.info("Infestation client setup");
    }
}
