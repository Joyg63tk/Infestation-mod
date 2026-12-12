package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.hive.plan.RoomType;

/**
 * The Nether biome a hive room is dressed in. Hives are meant to replace the Nether as the source of its
 * materials, so between them the themes use every block the Nether generates naturally. Tier 4 hives dress
 * their queen chamber and guard posts as a fortress, with bastion and nether fortress blocks.
 */
public enum RoomTheme {
    CRIMSON_FOREST,
    WARPED_FOREST,
    SOUL_SAND_VALLEY,
    BASALT_DELTAS,
    NETHER_WASTES,
    FORTRESS,
    /** Every room of a tier 5 hive's End city: End blocks in place of Nether ones, purpur for structure. */
    END;

    public static RoomTheme of(RoomType type, int tier) {
        return switch (type) {
            case BROOD_CHAMBER, LARDER -> CRIMSON_FOREST;
            case MUSHROOM_FARM, GRAZER_PEN, CISTERN -> WARPED_FOREST;
            case SCAVENGER_STASH -> SOUL_SAND_VALLEY;
            case GUARD_POST -> tier >= 4 ? FORTRESS : SOUL_SAND_VALLEY;
            case QUEEN_CHAMBER, CORE_CHAMBER -> tier >= 4 ? FORTRESS : BASALT_DELTAS;
            case TUNNEL_JUNCTION -> BASALT_DELTAS;
            case MINERAL_STOCKPILE -> NETHER_WASTES;
        };
    }
}
