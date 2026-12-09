package com.joyg63tk.infestation.client;

import com.joyg63tk.infestation.Infestation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/**
 * Client-only entry point. GeckoLib entity renderers will be registered from here.
 */
@Mod(value = Infestation.MODID, dist = Dist.CLIENT)
public class InfestationClient {
    public InfestationClient(IEventBus modEventBus, ModContainer container) {
        // Lets players edit the mod's config from the Mods screen.
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modEventBus.addListener(InfestationClient::clientSetup);
    }

    private static void clientSetup(FMLClientSetupEvent event) {
        Infestation.LOGGER.info("Infestation client setup");
    }
}
