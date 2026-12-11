package com.joyg63tk.jginfest.hive.plan;

/**
 * The fixed set of hive room types. Sizes are interior sizes (width x height x depth) before the 2-block shell.
 * <ul>
 *   <li>{@code minTier}: the first tier at which the room can appear.</li>
 *   <li>{@code requiredFromTier}: from this tier on every hive has at least one. Tier 4 requires every type.</li>
 *   <li>{@code optionalChance}: before it is required, the chance that a tier adds one anyway.</li>
 *   <li>{@code fillWeight}: weight when filling the rest of a tier's room count.</li>
 * </ul>
 */
public enum RoomType {
    QUEEN_CHAMBER("queen_chamber", 31, 17, 31, 1, 1, 0.0, 0),
    BROOD_CHAMBER("brood_chamber", 15, 9, 15, 1, 1, 0.0, 4),
    TUNNEL_JUNCTION("tunnel_junction", 11, 8, 11, 1, 2, 0.5, 3),
    MUSHROOM_FARM("mushroom_farm", 15, 9, 15, 1, 1, 0.0, 2),
    MINERAL_STOCKPILE("mineral_stockpile", 15, 9, 15, 1, 1, 0.0, 1),
    SCAVENGER_STASH("scavenger_stash", 15, 9, 15, 1, 2, 0.5, 1),
    GUARD_POST("guard_post", 11, 8, 11, 1, 1, 0.0, 2),
    LARDER("larder", 15, 9, 15, 1, 2, 0.5, 1),
    GRAZER_PEN("grazer_pen", 21, 11, 21, 2, 3, 0.5, 1),
    /** Flooded basin where the hive's amphibious arthropods live. */
    CISTERN("cistern", 17, 10, 17, 2, 3, 0.5, 1),
    /** The deepest room, holding the hive core in its carapace; only reachable through the queen chamber. */
    CORE_CHAMBER("core_chamber", 13, 9, 13, 1, 1, 0.0, 0);

    /** Box margin around the interior: 2 blocks of shell on every side. */
    public static final int SHELL = 2;
    private static final int[] QUEEN_WIDTH = {17, 23, 27, 31};
    private static final int[] QUEEN_HEIGHT = {11, 13, 15, 17};

    public final String id;
    public final int width, height, depth;
    public final int minTier, requiredFromTier;
    public final double optionalChance;
    public final int fillWeight;

    RoomType(String id, int width, int height, int depth, int minTier, int requiredFromTier,
             double optionalChance, int fillWeight) {
        this.id = id;
        this.width = width;
        this.height = height;
        this.depth = depth;
        this.minTier = minTier;
        this.requiredFromTier = requiredFromTier;
        this.optionalChance = optionalChance;
        this.fillWeight = fillWeight;
    }

    /** Interior width for a room of this type built at the given tier (the queen chamber grows with the hive). */
    public int widthAt(int tier) {
        if (this == QUEEN_CHAMBER) return QUEEN_WIDTH[clampTier(tier) - 1];
        if (this == SCAVENGER_STASH && tier >= 2) return 21;
        return width;
    }

    public int heightAt(int tier) {
        if (this == QUEEN_CHAMBER) return QUEEN_HEIGHT[clampTier(tier) - 1];
        if (this == SCAVENGER_STASH && tier >= 2) return 11;
        return height;
    }

    public static int clampTier(int tier) {
        return Math.max(1, Math.min(4, tier));
    }

    public static RoomType byId(String id) {
        for (RoomType t : values()) if (t.id.equals(id)) return t;
        return TUNNEL_JUNCTION;
    }
}
