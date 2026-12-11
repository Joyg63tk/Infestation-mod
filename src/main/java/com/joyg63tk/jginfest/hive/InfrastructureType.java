package com.joyg63tk.jginfest.hive;

import net.minecraft.util.StringRepresentable;

/**
 * Hive infrastructure: structures in or near a hive that each serve one of its systems. Every structure has
 * a heart block. Breaking the heart takes the structure down: it drops its loot, counts as an attack, and
 * weakens what the structure serves until the hive rebuilds it.
 * <p>
 * Only the spire is built so far. The others are listed so saves and the heart block already know them.
 */
public enum InfrastructureType implements StringRepresentable {
    /** Surface spire: ventilation and aerial defenders. Down: repair at half speed, no aerial spawns, growth slowed. */
    SPIRE("spire", 1, 0.75),
    /** Crimson and warped beds that feed the hive. Down: growth slowed. */
    FUNGAL_GARDEN("fungal_garden", 1, 0.8),
    /** Egg sacs that respawn defenders. Down: defenders near it stop respawning. */
    CLUTCH_MOUND("clutch_mound", 1, 1.0),
    /** Breaks stone down into Nether minerals. Down: the mineral stockpile stops refilling. */
    MINERAL_DIGESTER("mineral_digester", 2, 1.0),
    /** Lava-warmed brood for fire-adapted arthropods. Down: fire defenders stop hatching. From tier 2, so blaze powder is reachable early. */
    HEAT_INCUBATOR("heat_incubator", 2, 1.0),
    /** Pheromone towers around the territory. Down: the hive notices attacks late and raids are delayed. */
    SCENT_PYLON("scent_pylon", 3, 1.0),
    /** Outpost toward the next spread site. Down: spreading pauses. */
    SATELLITE_BURROW("satellite_burrow", 3, 1.0);

    private final String name;
    public final int minTier;
    /** Growth speed multiplier while one of these is down. Several down multiply together. */
    public final double growthWhileDown;

    InfrastructureType(String name, int minTier, double growthWhileDown) {
        this.name = name;
        this.minTier = minTier;
        this.growthWhileDown = growthWhileDown;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    public static InfrastructureType byName(String name) {
        for (InfrastructureType t : values()) if (t.name.equals(name)) return t;
        return SPIRE;
    }
}
