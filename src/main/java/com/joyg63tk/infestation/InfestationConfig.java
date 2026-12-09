package com.joyg63tk.infestation;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Common (server + client) configuration. Gameplay options will be added here as features land.
 */
public final class InfestationConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue REPLACE_VANILLA_HOSTILES = BUILDER
            .comment("Placeholder: when arthropod spawning is implemented, replace vanilla hostile mob spawns.")
            .define("replaceVanillaHostiles", true);

    static final ModConfigSpec SPEC = BUILDER.build();

    private InfestationConfig() {}
}
