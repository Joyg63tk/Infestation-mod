package com.joyg63tk.jginfest.hive;

import net.minecraft.util.StringRepresentable;

/**
 * Hive infrastructure: structures in or near a hive that each serve one of its systems. Every structure has
 * a heart block. Breaking the heart takes the structure down: it drops its loot, counts as an attack, and
 * weakens what the structure serves until the hive rebuilds it.
 * <p>
 * Each type has a role: economy structures are raided for resources, military ones unlock defender types
 * (destroying one stops those units until it regrows), support ones change how the hive behaves.
 * <p>
 * Only the spire is built so far. The others are listed so saves, the heart block and the loot configs
 * already know them.
 */
public enum InfrastructureType implements StringRepresentable {
    /** Surface spire: ventilation and aerial defenders (Dartwings). Down: repair at half speed, no aerial spawns, growth slowed. */
    SPIRE("spire", Role.SUPPORT, 1, 0.75),
    /** Crimson and warped beds that feed the hive. Down: growth slowed. */
    FUNGAL_GARDEN("fungal_garden", Role.ECONOMY, 1, 0.8),
    /** Egg sacs that hatch Swarmlings and respawn defenders. Down: no new Swarmlings, defenders respawn slower. */
    CLUTCH_MOUND("clutch_mound", Role.MILITARY, 1, 1.0),
    /** Breaks stone down into Nether minerals. Down: the mineral stockpile stops refilling. */
    MINERAL_DIGESTER("mineral_digester", Role.ECONOMY, 2, 1.0),
    /** Lava-warmed brood: Emberbacks (tier 3+) and Slag Grubs. Down: fire defenders stop hatching. From tier 2, so blaze powder is reachable early. */
    HEAT_INCUBATOR("heat_incubator", Role.MILITARY, 2, 1.0),
    /** Pheromone towers around the territory; unlocks Harbingers and Pheromancers. Down: the hive notices attacks late and raids are delayed. */
    SCENT_PYLON("scent_pylon", Role.SUPPORT, 3, 1.0),
    /** Outpost toward the next spread site. Down: spreading pauses. */
    SATELLITE_BURROW("satellite_burrow", Role.SUPPORT, 3, 1.0),
    /** Brewing vats of acid that arm Spitters. Down: no new Spitters. */
    ACID_VAT("acid_vat", Role.MILITARY, 2, 1.0),
    /** Burrowing warren that raises Sappers and Ruptors for raids. Down: raids lose their tunnelers and wall breakers. */
    SAPPER_WARREN("sapper_warren", Role.MILITARY, 3, 1.0),
    /** Dusty roost where Gloommoths pupate. Down: no new Gloommoths. */
    MOTH_ROOST("moth_roost", Role.MILITARY, 3, 1.0),
    /** Shrine next to the queen where Dreadmantises molt. Down: no new royal guard. */
    MANTIS_SANCTUM("mantis_sanctum", Role.MILITARY, 4, 1.0);

    public enum Role { ECONOMY, MILITARY, SUPPORT }

    private final String name;
    public final Role role;
    public final int minTier;
    /** Growth speed multiplier while one of these is down. Several down multiply together. */
    public final double growthWhileDown;

    InfrastructureType(String name, Role role, int minTier, double growthWhileDown) {
        this.name = name;
        this.role = role;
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
