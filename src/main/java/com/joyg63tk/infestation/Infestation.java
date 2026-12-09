package com.joyg63tk.infestation;

import com.joyg63tk.infestation.registry.ModRegistries;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import org.slf4j.Logger;

/**
 * Entry point for the Infestation mod. The value here must match the mod id in neoforge.mods.toml.
 */
@Mod(Infestation.MODID)
public class Infestation {
    public static final String MODID = "infestation";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Infestation(IEventBus modEventBus, ModContainer modContainer) {
        ModRegistries.register(modEventBus);
        modEventBus.addListener(this::commonSetup);
        modContainer.registerConfig(ModConfig.Type.COMMON, InfestationConfig.SPEC);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("Infestation loaded. The hive is watching.");
    }

    /** Builds a ResourceLocation in the mod's namespace. */
    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
