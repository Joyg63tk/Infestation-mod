package com.joyg63tk.jginfest;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/**
 * Common (server + client) configuration.
 */
public final class InfestationConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue REPLACE_VANILLA_HOSTILES = BUILDER
            .comment("Placeholder: when arthropod spawning is implemented, replace vanilla hostile mob spawns.")
            .define("replaceVanillaHostiles", true);

    // ------------------------------------------------------------------ hive generation
    static {
        BUILDER.comment("Hive structure generation. How often hives generate is set by the datapack file",
                "data/jginfest/worldgen/structure_set/hive.json (spacing and separation, in chunks).").push("hive");
    }

    public static final ModConfigSpec.DoubleValue SIZE_MULTIPLIER = BUILDER
            .comment("Scales how many rooms a hive has and how far it reaches from its core. Room sizes do not change.",
                    "0.5 suits low spec servers and debugging. Every hive keeps at least 2 rooms.",
                    "Values above 2 are experimental: very large hives take longer to generate and, once mobs exist,",
                    "a tier 4 hive at 5x could field around 200 live mobs, far over the vanilla hostile cap of 70.")
            .defineInRange("sizeMultiplier", 1.0, 0.5, 5.0);

    public static final ModConfigSpec.IntValue SPAWN_PROTECTION_RADIUS = BUILDER
            .comment("No hive generates within this many blocks of world spawn.")
            .defineInRange("spawnProtectionRadius", 300, 0, 100000);

    public static final ModConfigSpec.IntValue NEAR_SPAWN_RADIUS = BUILDER
            .comment("Hives closer than this to world spawn never start above nearSpawnMaxTier.")
            .defineInRange("nearSpawnRadius", 1000, 0, 100000);

    public static final ModConfigSpec.IntValue NEAR_SPAWN_MAX_TIER = BUILDER
            .defineInRange("nearSpawnMaxTier", 2, 1, 4);

    public static final ModConfigSpec.IntValue TIER_DISTANCE_STEP = BUILDER
            .comment("Every this many blocks beyond the spawn protection radius makes a higher starting tier more likely.")
            .defineInRange("tierDistanceStep", 1500, 50, 1000000);

    public static final ModConfigSpec.IntValue TIER_DAY_STEP = BUILDER
            .comment("Every this many in-game days makes a higher starting tier more likely for newly generated hives.")
            .defineInRange("tierDayStep", 20, 1, 100000);

    public static final ModConfigSpec.DoubleValue HIGHER_TIER_CHANCE = BUILDER
            .comment("Base chance for a new hive to start one tier higher, before distance and days are added.")
            .defineInRange("higherTierChance", 0.12, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue TIER5_CHANCE = BUILDER
            .comment("Share of tier 4 hives that become tier 5 and raise an End city over their walls. It applies to",
                    "hives that generate at tier 4 and to hives that grow to it; which hives rise is fixed per hive.")
            .defineInRange("tier5Chance", 0.25, 0.0, 1.0);

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> ROOM_COUNT_MIN = BUILDER
            .comment("Minimum rooms per tier (Burrow, Nest, Hive, Fortress), queen chamber included, before the multiplier.")
            .defineList("roomCountMin", List.of(8, 15, 25, 35), () -> 8, o -> o instanceof Integer i && i >= 1);

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> ROOM_COUNT_MAX = BUILDER
            .comment("Maximum rooms per tier, queen chamber included, before the multiplier.")
            .defineList("roomCountMax", List.of(12, 22, 35, 45), () -> 12, o -> o instanceof Integer i && i >= 1);

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> REACH = BUILDER
            .comment("How far room centres may be from the core, per tier, in blocks, before the multiplier.")
            .defineList("reach", List.of(56, 80, 112, 144), () -> 56, o -> o instanceof Integer i && i >= 8);

    public static final ModConfigSpec.DoubleValue TUNNEL_COBWEB_CHANCE = BUILDER
            .comment("Chance for each walkway block of a tunnel to hold a cobweb. Arthropods will walk through them",
                    "unhindered; players are slowed. Ceiling corners get twice this chance.")
            .defineInRange("tunnelCobwebChance", 0.05, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue REPAIR_RATE = BUILDER
            .comment("How fast a hive's Weavers patch holes in its walls, floors and ceilings: 1 is normal, 0 turns repair off.",
                    "At 1 a Weaver sets one block every weaverBuildTicks once it reaches a hole; a hive with no Weavers",
                    "left does not repair. Repairs always use resin, never the ores or Nether blocks the hive was built with.")
            .defineInRange("repairRate", 1.0, 0.0, 10.0);

    public static final ModConfigSpec.BooleanValue CLOSE_DOORS = BUILDER
            .comment("When a player breaks a hive block, hives of tier 2 and up seal their tunnels with hive doors:",
                    "tier 2 the entrances, tier 3 also the tunnels into the queen chamber and scavenger stash,",
                    "tier 4 both ends of every tunnel.")
            .define("closeDoorsWhenAttacked", true);

    public static final ModConfigSpec.IntValue MAX_AWAKE_HIVES = BUILDER
            .comment("How many loaded hives do live work (building, repair, doors, later their mobs) at once.",
                    "A hive with a player inside is always awake, even over this cap. Next come hives under attack,",
                    "then the hives nearest a player. Hives whose chunks are not loaded are simulated and cost almost nothing.")
            .defineInRange("maxAwakeHives", 8, 1, 256);

    public static final ModConfigSpec.BooleanValue SIMULATE_UNLOADED_HIVES = BUILDER
            .comment("Discovered hives keep growing and spreading while their chunks are not loaded.")
            .define("simulateUnloadedHives", true);

    public static final ModConfigSpec.BooleanValue GROW_ONLY_WITH_PLAYERS_ONLINE = BUILDER
            .comment("Hive time (growth and spreading) only passes while at least one player is online.",
                    "If false it passes whenever the server is running, even with nobody online.")
            .define("growOnlyWithPlayersOnline", true);

    public static final ModConfigSpec.IntValue MAX_CATCH_UP_TIERS = BUILDER
            .comment("The most tiers an unloaded hive can gain since a player was last near it. 0 stops growth while unloaded.")
            .defineInRange("maxCatchUpTiers", 1, 0, 3);

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> DAYS_PER_TIER = BUILDER
            .comment("In-game days of hive time a discovered hive needs to grow from tier 1 to 2, 2 to 3, and 3 to 4.")
            .defineList("daysPerTier", List.of(3, 5, 7), () -> 3, o -> o instanceof Integer i && i >= 1);

    public static final ModConfigSpec.BooleanValue ANNOUNCE_HIVE_EVOLUTION = BUILDER
            .comment("Warn every player on the server when a discovered hive grows a tier.")
            .define("announceHiveEvolution", true);

    public static final ModConfigSpec.BooleanValue ANNOUNCE_HIVE_LOCATION = BUILDER
            .comment("Add the hive's rough location (to the nearest 100 blocks) to that warning.")
            .define("announceHiveLocation", false);

    public static final ModConfigSpec.IntValue SPREAD_INTERVAL_DAYS = BUILDER
            .comment("Discovered hives of tier 3 and up found a new hive once every this many in-game days of hive time.")
            .defineInRange("spreadIntervalDays", 7, 1, 1000);

    public static final ModConfigSpec.IntValue INFRASTRUCTURE_REBUILD_DAYS = BUILDER
            .comment("In-game days of hive time before the hive rebuilds a structure (spire and others) whose heart was destroyed.")
            .defineInRange("infrastructureRebuildDays", 2, 0, 100);

    public static final ModConfigSpec.IntValue SPREAD_MIN_DISTANCE = BUILDER
            .comment("How far from its parent a spread hive is placed, in blocks: at least this...",
                    "Note: a spread hive always keeps at least 200 blocks from every other hive, so values below 200",
                    "make most spreads fail. Only hives of tier 3 and up spread.")
            .defineInRange("spreadMinDistance", 250, 64, 10000);

    public static final ModConfigSpec.IntValue SPREAD_MAX_DISTANCE = BUILDER
            .comment("...and at most this.")
            .defineInRange("spreadMaxDistance", 450, 64, 10000);

    public static final ModConfigSpec.DoubleValue PHEROMONE_GLAND_CHANCE = BUILDER
            .comment("Chance that an arthropod killed by a player drops a pheromone gland.")
            .defineInRange("pheromoneGlandChance", 0.03, 0.0, 1.0);

    static {
        BUILDER.comment("Mineral stockpile rooms. One list per tier; a room uses the list for the hive's current tier.",
                "Entry format: id,weight,min,max  (weight, min and max are optional).",
                "The id can be a block, an item, a block tag (#c:ores/tin) or an item tag (#c:gems).",
                "Blocks are piled into heaps of min to max blocks. Items are packed into cocoons as stacks of min to max.",
                "Ids from other mods work; unknown ids are skipped with a warning in the log.").push("minerals");
    }

    public static final ModConfigSpec.ConfigValue<List<? extends String>> MINERALS_TIER_1 = stringList("tier1", List.of(
            "minecraft:coal_ore,4,5,9", "minecraft:copper_ore,4,4,8", "minecraft:iron_ore,2,3,6",
            "minecraft:coal,4,6,16", "minecraft:raw_copper,4,4,12", "minecraft:raw_iron,3,2,8", "minecraft:flint,2,2,6",
            "minecraft:nether_quartz_ore,3,4,8", "minecraft:quartz,3,4,12"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MINERALS_TIER_2 = stringList("tier2", List.of(
            "minecraft:iron_ore,4,4,8", "minecraft:copper_ore,2,6,10", "minecraft:gold_ore,2,3,5",
            "minecraft:redstone_ore,2,3,6", "minecraft:lapis_ore,2,3,6",
            "minecraft:raw_iron,4,4,12", "minecraft:raw_copper,2,8,16", "minecraft:raw_gold,3,2,6",
            "minecraft:redstone,3,6,16", "minecraft:lapis_lazuli,3,4,10",
            "minecraft:nether_gold_ore,3,4,8", "minecraft:nether_quartz_ore,2,4,8", "minecraft:quartz,2,6,16",
            "minecraft:glowstone_dust,2,6,16"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MINERALS_TIER_3 = stringList("tier3", List.of(
            "minecraft:iron_ore,3,6,10", "minecraft:gold_ore,3,4,8", "minecraft:redstone_ore,2,4,8",
            "minecraft:emerald_ore,1,2,4", "minecraft:diamond_ore,1,1,3", "minecraft:amethyst_block,2,4,8",
            "minecraft:raw_iron,3,8,16", "minecraft:raw_gold,4,4,10", "minecraft:emerald,2,2,5",
            "minecraft:diamond,1,1,3", "minecraft:amethyst_shard,2,4,10", "minecraft:quartz,2,6,16",
            "minecraft:nether_gold_ore,2,6,10", "minecraft:ancient_debris,1,1,1", "minecraft:glowstone_dust,2,8,16"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MINERALS_TIER_4 = stringList("tier4", List.of(
            "minecraft:deepslate_gold_ore,3,6,10", "minecraft:deepslate_diamond_ore,2,3,6",
            "minecraft:deepslate_emerald_ore,2,3,5", "minecraft:raw_gold_block,1,1,2", "minecraft:ancient_debris,1,1,2",
            "minecraft:raw_gold,3,8,16", "minecraft:diamond,3,2,6", "minecraft:emerald,3,4,10",
            "minecraft:amethyst_shard,2,8,16", "minecraft:netherite_scrap,1,1,2"));

    static {
        BUILDER.pop();
        BUILDER.comment("Scavenger stash rooms: the hive's treasure room. Each cocoon rolls one loot table from the list",
                "for the hive's current tier. Entry format: loot_table_id,weight  (weight is optional).",
                "Loot tables from other mods and datapacks work.").push("loot");
    }

    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_TIER_1 = stringList("tier1", List.of(
            "minecraft:chests/simple_dungeon,3", "minecraft:chests/abandoned_mineshaft,3",
            "minecraft:chests/shipwreck_supply,2", "minecraft:chests/village/village_toolsmith,1"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_TIER_2 = stringList("tier2", List.of(
            "minecraft:chests/simple_dungeon,2", "minecraft:chests/abandoned_mineshaft,2",
            "minecraft:chests/desert_pyramid,2", "minecraft:chests/jungle_temple,2",
            "minecraft:chests/pillager_outpost,2", "minecraft:chests/ruined_portal,2",
            "minecraft:chests/shipwreck_treasure,1"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_TIER_3 = stringList("tier3", List.of(
            "minecraft:chests/desert_pyramid,1", "minecraft:chests/jungle_temple,1",
            "minecraft:chests/buried_treasure,2", "minecraft:chests/stronghold_corridor,2",
            "minecraft:chests/nether_bridge,2", "minecraft:chests/woodland_mansion,2",
            "minecraft:chests/ancient_city,1", "minecraft:chests/bastion_other,1"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_TIER_4 = stringList("tier4", List.of(
            "minecraft:chests/ancient_city,3", "minecraft:chests/bastion_treasure,2",
            "minecraft:chests/end_city_treasure,2", "minecraft:chests/woodland_mansion,2",
            "minecraft:chests/stronghold_corridor,1", "minecraft:chests/buried_treasure,1"));

    static {
        BUILDER.pop(); // loot
        BUILDER.comment("Hive structures (spire, gardens and more): what their heart drops when it is destroyed.",
                "One list per structure. Entry format: id,weight,min,max  (weight, min and max are optional).",
                "The id can be an item, a block (dropped as its item), an item tag (#c:gems) or a block tag.",
                "Ids from other mods work; unknown ids are skipped with a warning in the log.").push("infrastructure");
    }

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> CORE_NETHER_STARS = BUILDER
            .comment("Nether stars the hive core drops when it is destroyed, by the hive's tier 1, 2, 3 and 4.",
                    "Destroying the core ends the hive for good.")
            .defineList("coreNetherStarsPerTier", List.of(0, 0, 0, 1), () -> 0, o -> o instanceof Integer i && i >= 0);
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> INFRASTRUCTURE_PER_TIER = BUILDER
            .comment("How many infrastructure structures (economy, military and support) a hive has at tier 1, 2, 3",
                    "and 4, before the hive size multiplier. Tier 4 always has at least one of every type, plus",
                    "duplicates up to this count. Not used yet: only the spire is built so far.")
            .defineList("structuresPerTier", List.of(2, 4, 7, 14), () -> 2, o -> o instanceof Integer i && i >= 1);
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> INFRASTRUCTURE_LOOT_ROLLS = BUILDER
            .comment("How many entries a heart drops when its hive is tier 1, 2, 3 and 4. Higher tiers pay more.")
            .defineList("lootRollsPerTier", List.of(2, 3, 4, 5), () -> 2, o -> o instanceof Integer i && i >= 0);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_SPIRE = stringList("spire", List.of(
            "jginfest:chitin_plating,3,2,4", "jginfest:hive_resin,3,4,8", "jginfest:pheromone_gland,1,1,1",
            "minecraft:phantom_membrane,2,1,2"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_FUNGAL_GARDEN = stringList("fungal_garden", List.of(
            "minecraft:nether_wart,4,2,5", "minecraft:crimson_fungus,3,1,3", "minecraft:warped_fungus,3,1,3",
            "minecraft:crimson_nylium,2,1,3", "minecraft:warped_nylium,2,1,3", "minecraft:weeping_vines,2,2,4",
            "minecraft:twisting_vines,2,2,4", "minecraft:shroomlight,1,1,2", "minecraft:brown_mushroom,2,1,3",
            "minecraft:red_mushroom,2,1,3", "minecraft:wheat,3,3,8", "minecraft:carrot,2,2,5", "minecraft:potato,2,2,5",
            "minecraft:beetroot,2,2,5", "minecraft:sweet_berries,2,2,6", "minecraft:melon_slice,1,3,6",
            "minecraft:pumpkin,1,1,2", "minecraft:sugar_cane,1,2,5"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_CLUTCH_MOUND = stringList("clutch_mound", List.of(
            "jginfest:hive_egg,3,1,3", "jginfest:pheromone_gland,2,1,1", "minecraft:string,3,2,6", "minecraft:slime_ball,1,1,2",
            "minecraft:bone,3,2,5", "minecraft:rotten_flesh,2,2,4", "minecraft:spider_eye,1,1,2"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_MINERAL_DIGESTER = stringList("mineral_digester", List.of(
            "minecraft:quartz,4,4,10", "minecraft:gold_nugget,4,6,14", "minecraft:blackstone,3,4,8",
            "minecraft:magma_block,2,2,4", "minecraft:glowstone_dust,2,3,8", "minecraft:netherite_scrap,1,1,1"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_HEAT_INCUBATOR = stringList("heat_incubator", List.of(
            "minecraft:magma_cream,4,1,3", "minecraft:blaze_powder,2,1,2", "minecraft:magma_block,2,1,3",
            "minecraft:fire_charge,2,1,2", "minecraft:ghast_tear,1,1,1"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_SCENT_PYLON = stringList("scent_pylon", List.of(
            "jginfest:pheromone_gland,3,1,2", "jginfest:hive_resin,3,4,8", "minecraft:string,2,2,5"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_SATELLITE_BURROW = stringList("satellite_burrow", List.of(
            "jginfest:hive_resin,3,4,8", "minecraft:bone,2,2,5", "minecraft:rotten_flesh,2,2,5", "minecraft:coal,2,2,6",
            "jginfest:pheromone_gland,1,1,1"));
    // Military structures. With vanilla monsters switched off, these are where their drops come from.
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_ACID_VAT = stringList("acid_vat", List.of(
            "minecraft:slime_ball,4,2,5", "minecraft:spider_eye,3,1,3", "minecraft:fermented_spider_eye,1,1,1",
            "minecraft:slime_block,1,1,1", "jginfest:hive_resin,2,3,6"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_SAPPER_WARREN = stringList("sapper_warren", List.of(
            "minecraft:gunpowder,4,2,6", "minecraft:flint,2,2,5", "minecraft:bone,2,2,4", "minecraft:tnt,1,1,1",
            "minecraft:iron_nugget,2,3,8"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_MOTH_ROOST = stringList("moth_roost", List.of(
            "minecraft:ender_pearl,3,1,2", "minecraft:phantom_membrane,3,1,3", "minecraft:string,2,2,5",
            "minecraft:glowstone_dust,2,2,5", "minecraft:breeze_rod,1,1,1"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LOOT_MANTIS_SANCTUM = stringList("mantis_sanctum", List.of(
            "minecraft:ender_pearl,3,2,4", "minecraft:bone,3,3,6", "minecraft:coal,2,2,5",
            "minecraft:wither_skeleton_skull,1,1,1", "minecraft:shulker_shell,1,1,2", "minecraft:totem_of_undying,1,1,1"));

    static {
        BUILDER.pop(); // infrastructure
        BUILDER.comment("The End city a tier 5 hive raises over its walls.").push("end_city");
    }

    public static final ModConfigSpec.ConfigValue<List<? extends String>> END_CITY_LOOT = BUILDER
            .comment("What fills the barrel in the city's main tower: 'id,weight,min,max' entries, as for structures.",
                    "The chests use vanilla End city treasure, and the main tower always shows an elytra.")
            .defineListAllowEmpty("barrelLoot", List.of(
                    "minecraft:shulker_shell,4,2,4", "minecraft:chorus_fruit,3,4,10", "minecraft:popped_chorus_fruit,2,3,8",
                    "minecraft:ender_pearl,3,2,5", "minecraft:end_rod,2,2,6", "minecraft:dragon_breath,1,1,3",
                    "minecraft:purpur_block,2,8,16"), () -> "", o -> o instanceof String);
    public static final ModConfigSpec.IntValue END_CITY_BARREL_ROLLS = BUILDER
            .comment("How many entries of barrelLoot fill the main tower's barrel.")
            .defineInRange("barrelRolls", 6, 0, 27);

    static {
        BUILDER.pop(); // end_city
        BUILDER.pop(); // hive
    }

    public static List<? extends String> infrastructureLoot(com.joyg63tk.jginfest.hive.InfrastructureType type) {
        return switch (type) {
            case SPIRE -> LOOT_SPIRE.get();
            case FUNGAL_GARDEN -> LOOT_FUNGAL_GARDEN.get();
            case CLUTCH_MOUND -> LOOT_CLUTCH_MOUND.get();
            case MINERAL_DIGESTER -> LOOT_MINERAL_DIGESTER.get();
            case HEAT_INCUBATOR -> LOOT_HEAT_INCUBATOR.get();
            case SCENT_PYLON -> LOOT_SCENT_PYLON.get();
            case SATELLITE_BURROW -> LOOT_SATELLITE_BURROW.get();
            case ACID_VAT -> LOOT_ACID_VAT.get();
            case SAPPER_WARREN -> LOOT_SAPPER_WARREN.get();
            case MOTH_ROOST -> LOOT_MOTH_ROOST.get();
            case MANTIS_SANCTUM -> LOOT_MANTIS_SANCTUM.get();
        };
    }

    // ------------------------------------------------------------------ hive queen
    static {
        BUILDER.comment("The hive queen. Changes apply to queens already in the world the next time they load.").push("queen");
    }

    public static final ModConfigSpec.DoubleValue QUEEN_BASE_HEALTH = BUILDER
            .comment("Her health in a tier 1 hive (a queen from a spawn egg counts as tier 1).")
            .defineInRange("baseHealth", 160.0, 1.0, 100000.0);

    public static final ModConfigSpec.DoubleValue QUEEN_HEALTH_PER_TIER = BUILDER
            .comment("Health she gains for each hive tier above 1.")
            .defineInRange("healthPerTier", 80.0, 0.0, 100000.0);

    public static final ModConfigSpec.DoubleValue QUEEN_ARMOR = BUILDER
            .comment("Armor points (a full diamond set is 20; values above 30 are capped by the game).")
            .defineInRange("armor", 12.0, 0.0, 30.0);

    public static final ModConfigSpec.DoubleValue QUEEN_ARMOR_TOUGHNESS = BUILDER
            .defineInRange("armorToughness", 4.0, 0.0, 20.0);

    public static final ModConfigSpec.DoubleValue QUEEN_BASE_DAMAGE = BUILDER
            .comment("Her attack damage in a tier 1 hive. The bite and claw swipe deal this times their multiplier.")
            .defineInRange("baseDamage", 8.0, 0.0, 10000.0);

    public static final ModConfigSpec.DoubleValue QUEEN_DAMAGE_PER_TIER = BUILDER
            .comment("Attack damage she gains for each hive tier above 1.")
            .defineInRange("damagePerTier", 2.0, 0.0, 10000.0);

    public static final ModConfigSpec.DoubleValue QUEEN_BITE_MULTIPLIER = BUILDER
            .comment("Bite damage as a multiple of her attack damage (single target in front of her).")
            .defineInRange("biteMultiplier", 1.0, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue QUEEN_SWIPE_MULTIPLIER = BUILDER
            .comment("Claw swipe damage as a multiple of her attack damage (hits everything in a wide arc in front).")
            .defineInRange("swipeMultiplier", 0.8, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue QUEEN_SPIT_DAMAGE = BUILDER
            .comment("Damage of an acid spit hit. It does not scale with tier.")
            .defineInRange("spitDamage", 6.0, 0.0, 10000.0);

    public static final ModConfigSpec.IntValue QUEEN_SPIT_POISON_SECONDS = BUILDER
            .comment("Seconds of poison an acid spit hit gives. 0 turns the poison off.")
            .defineInRange("spitPoisonSeconds", 5, 0, 600);

    public static final ModConfigSpec.IntValue QUEEN_SPIT_POISON_LEVEL = BUILDER
            .comment("Poison level of an acid spit hit (1 = Poison I).")
            .defineInRange("spitPoisonLevel", 2, 1, 10);

    public static final ModConfigSpec.DoubleValue QUEEN_SPEED = BUILDER
            .comment("Movement speed (a zombie is 0.23). She is meant to crawl.")
            .defineInRange("movementSpeed", 0.14, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue QUEEN_SPIT_HULL_MULTIPLIER = BUILDER
            .comment("Block damage of her acid spit on vehicles, as a multiple of its damage (see block_damage).")
            .defineInRange("spitHullMultiplier", 1.0, 0.0, 100.0);

    static {
        BUILDER.pop(); // queen
    }

    // ------------------------------------------------------------------ workers
    static {
        BUILDER.comment("Worker arthropods: Weavers repair the hive, Foragers bring food home to feed its growth.",
                "Workers never fight. They flee from players unless the player carries a Royal Pheromone Gland.",
                "Stat changes apply to workers already in the world the next time they load.").push("workers");
    }

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> WEAVERS_PER_TIER = BUILDER
            .comment("Weavers a hive keeps at tiers 1 to 4, before the hive size multiplier. Tier 5 uses the tier 4 value.")
            .defineList("weaversPerTier", List.of(3, 5, 8, 12), () -> 3, o -> o instanceof Integer i && i >= 0 && i <= 200);

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> FORAGERS_PER_TIER = BUILDER
            .comment("Foragers a hive keeps at tiers 1 to 4, before the hive size multiplier. Tier 5 uses the tier 4 value.")
            .defineList("foragersPerTier", List.of(4, 6, 9, 12), () -> 4, o -> o instanceof Integer i && i >= 0 && i <= 200);

    public static final ModConfigSpec.DoubleValue HATCH_MINUTES = BUILDER
            .comment("Minutes of hive time the queen needs to replace one lost worker. A hive whose queen is dead",
                    "never replaces its workers.")
            .defineInRange("hatchMinutes", 2.0, 0.05, 1000.0);

    public static final ModConfigSpec.DoubleValue FOOD_BASELINE = BUILDER
            .comment("Share of full growth speed a hive keeps with no Foragers at all (its mushroom farms feed it).",
                    "With every Forager alive it grows at full speed; each Forager lost slows it down.")
            .defineInRange("foodBaseline", 0.3, 0.0, 1.0);

    public static final ModConfigSpec.IntValue MAX_LIVE_MEMBERS = BUILDER
            .comment("The most members (workers, soldiers and livestock of every kind together) one hive has out in the",
                    "world at once. The rest of its count waits inside until some die or go back in. Lower it on busy",
                    "servers or with a large sizeMultiplier. 0 means no limit. Wild arthropods a hive claimed don't count.")
            .defineInRange("maxLiveMembers", 64, 0, 1000);

    public static final ModConfigSpec.DoubleValue PUPA_HATCH_MINUTES = BUILDER
            .comment("Minutes a pupa egg takes to hatch. A player lays one by using a Worker Pupa on a passive arthropod",
                    "(Weaver, Forager, Grazer, Replete); it hatches into that kind. Hive arthropods cannot be bred any other way.")
            .defineInRange("pupaHatchMinutes", 2.0, 0.05, 1000.0);

    public static final ModConfigSpec.IntValue FLEE_DISTANCE = BUILDER
            .comment("Workers run from players closer than this many blocks.")
            .defineInRange("fleeDistance", 6, 0, 32);

    public static final ModConfigSpec.DoubleValue WEAVER_HEALTH = BUILDER
            .defineInRange("weaverHealth", 12.0, 1.0, 10000.0);

    public static final ModConfigSpec.DoubleValue WEAVER_ARMOR = BUILDER
            .defineInRange("weaverArmor", 2.0, 0.0, 30.0);

    public static final ModConfigSpec.DoubleValue WEAVER_SPEED = BUILDER
            .comment("Movement speed (a zombie is 0.23).")
            .defineInRange("weaverSpeed", 0.24, 0.0, 1.0);

    public static final ModConfigSpec.IntValue WEAVER_BUILD_TICKS = BUILDER
            .comment("Ticks a Weaver takes to set one block once it reaches a hole (20 ticks = 1 second).")
            .defineInRange("weaverBuildTicks", 20, 1, 1200);

    public static final ModConfigSpec.DoubleValue FORAGER_HEALTH = BUILDER
            .defineInRange("foragerHealth", 8.0, 1.0, 10000.0);

    public static final ModConfigSpec.DoubleValue FORAGER_ARMOR = BUILDER
            .defineInRange("foragerArmor", 0.0, 0.0, 30.0);

    public static final ModConfigSpec.DoubleValue FORAGER_SPEED = BUILDER
            .defineInRange("foragerSpeed", 0.27, 0.0, 1.0);

    public static final ModConfigSpec.IntValue FORAGE_RADIUS = BUILDER
            .comment("How far from a hive entrance Foragers look for food, in blocks.")
            .defineInRange("forageRadius", 40, 8, 128);

    public static final ModConfigSpec.BooleanValue FORAGERS_HARVEST_CROPS = BUILDER
            .comment("Foragers take ripe crops and berries, player farms included. The plant stays and regrows.")
            .define("foragersHarvestCrops", true);

    public static final ModConfigSpec.BooleanValue FORAGERS_CUT_PLANTS = BUILDER
            .comment("Foragers cut down the grass, ferns and flowers they gather. If false they only snip them and leave them standing.")
            .define("foragersCutPlants", true);

    static {
        BUILDER.pop(); // workers
    }

    // ------------------------------------------------------------------ corpse beetle (soldier)
    static {
        BUILDER.comment("Corpse Beetles: the hive's soldiers. Stocky horned beetles that guard the hive and attack intruders",
                "with a horn toss and a pincer bite. Their front is armoured, but their soft abdomen takes extra damage from",
                "hits from behind or above. A player carrying a Royal Pheromone Gland is left alone unless they attack.",
                "Stat changes apply to beetles already in the world the next time they load.").push("corpse_beetle");
    }

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> CORPSE_BEETLES_PER_TIER = BUILDER
            .comment("Corpse Beetles a hive keeps at tiers 1 to 4, before the hive size multiplier. Tier 5 uses the tier 4 value.",
                    "The queen replaces lost ones like workers (see workers.hatchMinutes).")
            .defineList("perTier", List.of(2, 4, 6, 9), () -> 2, o -> o instanceof Integer i && i >= 0 && i <= 200);

    public static final ModConfigSpec.DoubleValue CORPSE_BEETLE_HEALTH = BUILDER
            .defineInRange("health", 40.0, 1.0, 10000.0);

    public static final ModConfigSpec.DoubleValue CORPSE_BEETLE_ARMOR = BUILDER
            .comment("Armor points (a full diamond set is 20; values above 30 are capped by the game).")
            .defineInRange("armor", 8.0, 0.0, 30.0);

    public static final ModConfigSpec.DoubleValue CORPSE_BEETLE_ARMOR_TOUGHNESS = BUILDER
            .defineInRange("armorToughness", 2.0, 0.0, 20.0);

    public static final ModConfigSpec.DoubleValue CORPSE_BEETLE_DAMAGE = BUILDER
            .comment("Attack damage. The horn toss and the bite deal this times their multiplier.")
            .defineInRange("attackDamage", 6.0, 0.0, 10000.0);

    public static final ModConfigSpec.DoubleValue CORPSE_BEETLE_HORN_MULTIPLIER = BUILDER
            .comment("Horn toss damage as a multiple of attack damage.")
            .defineInRange("hornMultiplier", 1.0, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue CORPSE_BEETLE_HORN_KNOCKBACK = BUILDER
            .comment("How hard the horn throws its target backwards (horizontal speed, blocks per tick).")
            .defineInRange("hornKnockback", 1.6, 0.0, 10.0);

    public static final ModConfigSpec.DoubleValue CORPSE_BEETLE_HORN_LAUNCH = BUILDER
            .comment("How hard the horn throws its target up into the air (vertical speed, blocks per tick). 0.9 is about",
                    "5 blocks high.")
            .defineInRange("hornLaunch", 0.9, 0.0, 10.0);

    public static final ModConfigSpec.DoubleValue CORPSE_BEETLE_BITE_MULTIPLIER = BUILDER
            .comment("Pincer bite damage as a multiple of attack damage.")
            .defineInRange("biteMultiplier", 1.3, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue CORPSE_BEETLE_REAR_MULTIPLIER = BUILDER
            .comment("Damage taken from behind or from above (its soft abdomen), as a multiple.")
            .defineInRange("rearDamageMultiplier", 1.75, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue CORPSE_BEETLE_FRONT_MULTIPLIER = BUILDER
            .comment("Damage taken from the front (its armoured head and horn), as a multiple.")
            .defineInRange("frontDamageMultiplier", 0.6, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue CORPSE_BEETLE_SPEED = BUILDER
            .comment("Movement speed (a zombie is 0.23).")
            .defineInRange("movementSpeed", 0.22, 0.0, 1.0);

    public static final ModConfigSpec.IntValue CORPSE_BEETLE_GUARD_RANGE = BUILDER
            .comment("How far past the edge of its hive a Corpse Beetle chases intruders, in blocks.")
            .defineInRange("guardRange", 16, 0, 128);

    public static final ModConfigSpec.DoubleValue CORPSE_BEETLE_HORN_HULL_MULTIPLIER = BUILDER
            .comment("Block damage of the horn on a vehicle or wall in its way, as a multiple of the horn's damage (see block_damage).")
            .defineInRange("hornHullMultiplier", 2.0, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue CORPSE_BEETLE_BITE_HULL_MULTIPLIER = BUILDER
            .comment("Block damage of the bite on a vehicle or wall in its way, as a multiple of the bite's damage (see block_damage).")
            .defineInRange("biteHullMultiplier", 1.0, 0.0, 100.0);

    static {
        BUILDER.pop(); // corpse_beetle
    }

    // ------------------------------------------------------------------ spitter (ranged sentry)
    static {
        BUILDER.comment("Spitters: the hive's ranged sentries (tier 2 and up). Spitting spiders that must plant themselves to fire.",
                "Planted, a Spitter cannot walk and turns slowly, so flanking it works. It fires every 3 seconds, and every",
                "fourth shot is a silk wad that lands as a web trap: a player who steps on the trap is wrapped in cobwebs.",
                "A player carrying a Royal Pheromone Gland is left alone unless they attack. Stat changes apply to Spitters",
                "already in the world the next time they load.").push("spitter");
    }

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> SPITTERS_PER_TIER = BUILDER
            .comment("Spitters a hive keeps at tiers 1 to 4, before the hive size multiplier. Tier 5 uses the tier 4 value.",
                    "The queen replaces lost ones like workers (see workers.hatchMinutes).")
            .defineList("perTier", List.of(0, 2, 4, 6), () -> 0, o -> o instanceof Integer i && i >= 0 && i <= 200);

    public static final ModConfigSpec.DoubleValue SPITTER_HEALTH = BUILDER
            .defineInRange("health", 24.0, 1.0, 10000.0);

    public static final ModConfigSpec.DoubleValue SPITTER_ARMOR = BUILDER
            .comment("Armor points (a full diamond set is 20; values above 30 are capped by the game).")
            .defineInRange("armor", 4.0, 0.0, 30.0);

    public static final ModConfigSpec.DoubleValue SPITTER_DAMAGE = BUILDER
            .comment("Attack damage. An acid shot deals this times acidMultiplier.")
            .defineInRange("attackDamage", 5.0, 0.0, 10000.0);

    public static final ModConfigSpec.DoubleValue SPITTER_ACID_MULTIPLIER = BUILDER
            .comment("Acid shot damage as a multiple of attack damage.")
            .defineInRange("acidMultiplier", 1.0, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue SPITTER_SPEED = BUILDER
            .comment("Movement speed (a skeleton is 0.25).")
            .defineInRange("movementSpeed", 0.25, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue SPITTER_RANGE = BUILDER
            .comment("How far a Spitter fires, in blocks. It plants itself once its target is within 85% of this.")
            .defineInRange("range", 16.0, 4.0, 64.0);

    public static final ModConfigSpec.IntValue SPITTER_GUARD_RANGE = BUILDER
            .comment("How far past the edge of its hive a Spitter follows intruders, in blocks.")
            .defineInRange("guardRange", 16, 0, 128);

    public static final ModConfigSpec.IntValue SPITTER_WEB_TRAP_SECONDS = BUILDER
            .comment("Seconds a web trap stays on the ground before it falls apart.")
            .defineInRange("webTrapSeconds", 180, 1, 3600);

    public static final ModConfigSpec.IntValue SPITTER_TRAP_WEB_SECONDS = BUILDER
            .comment("Seconds the cobwebs of a sprung web trap hold before they vanish.")
            .defineInRange("trapCobwebSeconds", 20, 1, 3600);

    public static final ModConfigSpec.DoubleValue SPITTER_ACID_HULL_MULTIPLIER = BUILDER
            .comment("Block damage of acid on a vehicle or wall, as a multiple of the acid's damage (see block_damage). The blocks",
                    "next to the one hit take a quarter of it.")
            .defineInRange("acidHullMultiplier", 1.0, 0.0, 100.0);

    static {
        BUILDER.pop(); // spitter
    }

    // ------------------------------------------------------------------ lurker (burrow ambusher)
    static {
        BUILDER.comment("Lurkers: trapdoor spiders that hide in burrows in walls (tunnels and caves). A hidden Lurker shows only as a",
                "faint trapdoor outline on the wall. When an intruder walks close, or someone hits the trapdoor, it bursts",
                "out, slams its front legs down (damage and Slowness), then chases and bites. Once badly hurt it runs back to",
                "its burrow, hides and heals. Stat changes apply to Lurkers already in the world the next time they load.").push("lurker");
    }

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> LURKERS_PER_TIER = BUILDER
            .comment("Lurkers a hive keeps at tiers 1 to 4, before the hive size multiplier. Tier 5 uses the tier 4 value.")
            .defineList("perTier", List.of(1, 2, 4, 6), () -> 0, o -> o instanceof Integer i && i >= 0 && i <= 200);

    public static final ModConfigSpec.DoubleValue LURKER_HEALTH = BUILDER
            .defineInRange("health", 22.0, 1.0, 10000.0);

    public static final ModConfigSpec.DoubleValue LURKER_ARMOR = BUILDER
            .comment("Armor points (a full diamond set is 20; values above 30 are capped by the game).")
            .defineInRange("armor", 2.0, 0.0, 30.0);

    public static final ModConfigSpec.DoubleValue LURKER_DAMAGE = BUILDER
            .comment("Attack damage. The ambush slam and the bite deal this times their multiplier.")
            .defineInRange("attackDamage", 4.0, 0.0, 10000.0);

    public static final ModConfigSpec.DoubleValue LURKER_AMBUSH_MULTIPLIER = BUILDER
            .comment("Ambush slam damage as a multiple of attack damage.")
            .defineInRange("ambushMultiplier", 1.0, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue LURKER_BITE_MULTIPLIER = BUILDER
            .comment("Bite damage as a multiple of attack damage.")
            .defineInRange("biteMultiplier", 1.25, 0.0, 100.0);

    public static final ModConfigSpec.IntValue LURKER_SLOW_SECONDS = BUILDER
            .comment("Seconds of Slowness the ambush slam gives.")
            .defineInRange("slowSeconds", 4, 0, 600);

    public static final ModConfigSpec.IntValue LURKER_SLOW_LEVEL = BUILDER
            .comment("Slowness level of the ambush slam (1 = Slowness I).")
            .defineInRange("slowLevel", 2, 1, 10);

    public static final ModConfigSpec.DoubleValue LURKER_SPEED = BUILDER
            .comment("Movement speed (a spider is 0.3).")
            .defineInRange("movementSpeed", 0.3, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue LURKER_TRIGGER_RANGE = BUILDER
            .comment("How close an intruder must come to a hidden Lurker's burrow to spring the ambush, in blocks.")
            .defineInRange("triggerRange", 4.0, 1.0, 32.0);

    public static final ModConfigSpec.IntValue LURKER_CHASE_RANGE = BUILDER
            .comment("How far from its burrow a Lurker chases its prey, in blocks, before it gives up and goes home.")
            .defineInRange("chaseRange", 32, 4, 128);

    public static final ModConfigSpec.DoubleValue LURKER_RETREAT_HEALTH = BUILDER
            .comment("Health share (0 to 1) at which a Lurker stops fighting and runs back to its burrow.")
            .defineInRange("retreatHealth", 0.3, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue LURKER_HIDDEN_HEAL = BUILDER
            .comment("Health a hidden Lurker gets back per second while it rests in its burrow.")
            .defineInRange("hiddenHealPerSecond", 0.5, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue LURKER_BITE_HULL_MULTIPLIER = BUILDER
            .comment("Block damage of the bite on a vehicle or wall in its way, as a multiple of the bite's damage (see block_damage).")
            .defineInRange("biteHullMultiplier", 1.5, 0.0, 100.0);

    static {
        BUILDER.pop(); // lurker
    }

    // ------------------------------------------------------------------ swarmling (swarm biter)
    static {
        BUILDER.comment("Swarmlings: small, spiny burr fleas that fight hit and run. While they have a target they move only in fast",
                "zigzag hops: they hop in, bite, hop away and circle back for another pass, which makes them hard to hit and shoot.",
                "One alone is weak; they are dangerous in numbers. Hives hatch them while a clutch mound stands. Stat changes",
                "apply to Swarmlings already in the world the next time they load.").push("swarmling");
    }

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> SWARMLINGS_PER_TIER = BUILDER
            .comment("Swarmlings a hive keeps at tiers 1 to 4, before the hive size multiplier. Tier 5 uses the tier 4 value.",
                    "The queen only replaces lost ones while the hive has a standing clutch mound.")
            .defineList("perTier", List.of(4, 8, 12, 16), () -> 0, o -> o instanceof Integer i && i >= 0 && i <= 200);

    public static final ModConfigSpec.DoubleValue SWARMLING_HEALTH = BUILDER
            .defineInRange("health", 6.0, 1.0, 10000.0);

    public static final ModConfigSpec.DoubleValue SWARMLING_DAMAGE = BUILDER
            .comment("Attack damage. A bite deals this times biteMultiplier.")
            .defineInRange("attackDamage", 2.0, 0.0, 10000.0);

    public static final ModConfigSpec.DoubleValue SWARMLING_BITE_MULTIPLIER = BUILDER
            .comment("Bite damage as a multiple of attack damage.")
            .defineInRange("biteMultiplier", 1.0, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue SWARMLING_SPEED = BUILDER
            .comment("Walking speed (a zombie is 0.23). Its hops are faster than this.")
            .defineInRange("movementSpeed", 0.3, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue SWARMLING_HOP_SPEED = BUILDER
            .comment("How far each zigzag hop carries it: horizontal launch speed in blocks per tick.")
            .defineInRange("hopSpeed", 0.42, 0.0, 3.0);

    public static final ModConfigSpec.IntValue SWARMLING_GUARD_RANGE = BUILDER
            .comment("How far past the edge of its hive a Swarmling chases intruders, in blocks.")
            .defineInRange("guardRange", 24, 0, 128);

    public static final ModConfigSpec.DoubleValue SWARMLING_BITE_HULL_MULTIPLIER = BUILDER
            .comment("Block damage of the bite on a vehicle or wall in its way, as a multiple of the bite's damage (see block_damage).")
            .defineInRange("biteHullMultiplier", 0.5, 0.0, 100.0);

    static {
        BUILDER.pop(); // swarmling
    }

    // ------------------------------------------------------------------ grazer (livestock)
    static {
        BUILDER.comment("Grazers: the hive's livestock, flat aphids that live in grazer pens (tier 2 and up) and bead honeydew from",
                "their tail tubes. A player can fill a glass bottle from a Grazer with a full bead. Foragers milk them too:",
                "losing a hive's Grazers slows its growth. Like workers they never fight and flee players without a Royal",
                "Pheromone Gland. Such a player can lure one with its food or put it on a lead; once it is led far enough from",
                "its pen it leaves the hive for good. Stat changes apply to Grazers already in the world the next time they load.")
                .push("grazer");
    }

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> GRAZERS_PER_TIER = BUILDER
            .comment("Grazers a hive keeps at tiers 1 to 4, before the hive size multiplier. Tier 5 uses the tier 4 value.",
                    "They only hatch once the hive has built a grazer pen.")
            .defineList("perTier", List.of(0, 2, 4, 6), () -> 0, o -> o instanceof Integer i && i >= 0 && i <= 200);

    public static final ModConfigSpec.DoubleValue GRAZER_HEALTH = BUILDER
            .defineInRange("health", 16.0, 1.0, 10000.0);

    public static final ModConfigSpec.DoubleValue GRAZER_ARMOR = BUILDER
            .defineInRange("armor", 2.0, 0.0, 30.0);

    public static final ModConfigSpec.DoubleValue GRAZER_SPEED = BUILDER
            .comment("Movement speed (a cow is 0.2).")
            .defineInRange("speed", 0.18, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue GRAZER_HONEYDEW_MINUTES = BUILDER
            .comment("Minutes a Grazer takes to bead honeydew again after it was bottled.")
            .defineInRange("honeydewMinutes", 5.0, 0.05, 1000.0);

    public static final ModConfigSpec.DoubleValue GRAZER_FOOD_SHARE = BUILDER
            .comment("Share of the food Foragers bring in that is honeydew from the hive's Grazers. With no Grazers left a",
                    "hive that should have them loses this share of its Forager food.")
            .defineInRange("foodShare", 0.25, 0.0, 1.0);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> GRAZER_TEMPT_ITEMS = BUILDER
            .comment("Items a Grazer follows (only from a player it does not flee). Item ids or item tags (#minecraft:flowers).")
            .defineListAllowEmpty("temptItems", List.of("minecraft:moss_block", "minecraft:warped_roots", "minecraft:crimson_roots",
                    "minecraft:sweet_berries"), () -> "", o -> o instanceof String);

    public static final ModConfigSpec.IntValue GRAZER_LEAVE_DISTANCE = BUILDER
            .comment("A Grazer lured or led this many blocks from its pen leaves its hive and stays where it is taken.")
            .defineInRange("leaveDistance", 24, 4, 256);

    static {
        BUILDER.pop(); // grazer
    }

    // ------------------------------------------------------------------ replete (trader)
    static {
        BUILDER.comment("Repletes: living storage. Fleshy barnacle-shaped honeypot arthropods that crawl about the hive's scavenger",
                "stashes (tier 2 and up). Hand one an accepted item and it brings up something from its crop in return.",
                "They never fight and are too slow to run. Stat changes apply to Repletes already in the world the next time they load.")
                .push("replete");
    }

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> REPLETES_PER_TIER = BUILDER
            .comment("Repletes a hive keeps at tiers 1 to 4, before the hive size multiplier. Tier 5 uses the tier 4 value.",
                    "They only hatch once the hive has built a scavenger stash.")
            .defineList("perTier", List.of(0, 1, 2, 3), () -> 0, o -> o instanceof Integer i && i >= 0 && i <= 200);

    public static final ModConfigSpec.DoubleValue REPLETE_HEALTH = BUILDER
            .defineInRange("health", 20.0, 1.0, 10000.0);

    public static final ModConfigSpec.DoubleValue REPLETE_ARMOR = BUILDER
            .defineInRange("armor", 0.0, 0.0, 30.0);

    public static final ModConfigSpec.DoubleValue REPLETE_SPEED = BUILDER
            .comment("Movement speed. Repletes drag themselves along slowly.")
            .defineInRange("speed", 0.07, 0.0, 1.0);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> REPLETE_TRADE_INPUTS = BUILDER
            .comment("What a Replete accepts as payment, as 'id,count' entries: an item id or an item tag (#c:ingots/gold),",
                    "and how many of it one trade takes (default 1). Ids from other mods work; unknown ids are skipped.")
            .defineListAllowEmpty("tradeInputs", List.of("minecraft:gold_ingot,1"), () -> "", o -> o instanceof String);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> REPLETE_TRADE_OUTPUTS = BUILDER
            .comment("What a Replete gives back, as 'id,weight,min,max' entries like the structure loot lists: an item or block",
                    "id or a tag, its weight, and the stack size range. One trade rolls tradeRolls entries.")
            .defineListAllowEmpty("tradeOutputs", List.of(
                    "minecraft:ender_pearl,10,2,4", "minecraft:string,20,3,9", "minecraft:quartz,20,5,12",
                    "minecraft:iron_nugget,10,10,36", "minecraft:obsidian,40,1,1", "minecraft:crying_obsidian,40,1,3",
                    "minecraft:fire_charge,40,1,1", "minecraft:leather,40,2,4", "minecraft:soul_sand,40,2,8",
                    "minecraft:nether_brick,40,2,8", "minecraft:spectral_arrow,40,6,12", "minecraft:gravel,40,8,16",
                    "minecraft:blackstone,40,8,16", "minecraft:magma_cream,20,1,3", "minecraft:glowstone_dust,20,2,6"),
                    () -> "", o -> o instanceof String);

    public static final ModConfigSpec.IntValue REPLETE_TRADE_ROLLS = BUILDER
            .comment("How many tradeOutputs entries one trade gives.")
            .defineInRange("tradeRolls", 1, 1, 16);

    public static final ModConfigSpec.IntValue REPLETE_DEATH_ROLLS = BUILDER
            .comment("How many tradeOutputs entries a Replete spills from its crop when it is killed, on top of its loot table.")
            .defineInRange("deathRolls", 1, 0, 16);

    static {
        BUILDER.pop(); // replete
    }

    // ------------------------------------------------------------------ behemoths (shared by the roaming bosses)
    static {
        BUILDER.comment("The rhythm of a Behemoth (roaming boss) fight. Body parts have their own health and can break; focused damage",
                "makes it flinch or topple; and as it takes damage it flies into a rage, then tires. Applies to every Behemoth",
                "built on the shared system. The Thornreaper is not yet.").push("behemoths");
    }

    public static final ModConfigSpec.DoubleValue BEHEMOTH_FLINCH_SECONDS = BUILDER
            .comment("Seconds a flinch interrupts it for.")
            .defineInRange("flinchSeconds", 1.0, 0.0, 60.0);

    public static final ModConfigSpec.DoubleValue BEHEMOTH_TOPPLE_SECONDS = BUILDER
            .comment("Seconds it lies toppled.")
            .defineInRange("toppleSeconds", 5.0, 0.0, 120.0);

    public static final ModConfigSpec.DoubleValue BEHEMOTH_TOPPLE_GROWTH = BUILDER
            .comment("Each topple multiplies the damage the next one takes by this.")
            .defineInRange("toppleGrowth", 1.3, 1.0, 10.0);

    public static final ModConfigSpec.DoubleValue BEHEMOTH_RAGE_AT = BUILDER
            .comment("Damage that makes it rage, as a share of its max health. Damage during rage and tiredness does not count.",
                    "At 0.25, a 6 to 10 minute hunt has two or three rages.")
            .defineInRange("rageAt", 0.25, 0.01, 1.0);

    public static final ModConfigSpec.IntValue BEHEMOTH_RAGE_SECONDS = BUILDER
            .comment("How long a rage lasts, in seconds.")
            .defineInRange("rageSeconds", 30, 1, 600);

    public static final ModConfigSpec.DoubleValue BEHEMOTH_RAGE_SPEED = BUILDER
            .comment("Movement speed while it rages, as a multiple of normal.")
            .defineInRange("rageSpeed", 1.2, 0.1, 10.0);

    public static final ModConfigSpec.DoubleValue BEHEMOTH_RAGE_DAMAGE = BUILDER
            .comment("Attack damage while it rages, as a multiple of normal.")
            .defineInRange("rageDamage", 1.25, 0.1, 100.0);

    public static final ModConfigSpec.IntValue BEHEMOTH_TIRED_SECONDS = BUILDER
            .comment("How long it is tired after a rage, in seconds.")
            .defineInRange("tiredSeconds", 15, 0, 600);

    public static final ModConfigSpec.DoubleValue BEHEMOTH_TIRED_SPEED = BUILDER
            .comment("Movement speed while it is tired, as a multiple of normal.")
            .defineInRange("tiredSpeed", 0.7, 0.1, 10.0);

    public static final ModConfigSpec.DoubleValue BEHEMOTH_TIRED_PAUSE = BUILDER
            .comment("How much longer it pauses after its attacks while it is tired.")
            .defineInRange("tiredPause", 1.5, 1.0, 10.0);

    static {
        BUILDER.pop(); // behemoths
    }

    // ------------------------------------------------------------------ gale darter (dragonfly Behemoth)
    static {
        BUILDER.comment("The Gale Darter, a dragonfly-dragon boss (Behemoth) that flies, walks and swims. Two broken wings ground it, a broken",
                "horn shortens its charge, a broken tail fin slows its swimming. Every 20% of its health it loses, it staggers and gets",
                "more to fight with. Every attack's damage is attackDamage times its multiplier.",
                "Stat changes apply to Gale Darters already in the world the next time they load.").push("gale_darter");
    }

    public static final ModConfigSpec.DoubleValue GALE_DARTER_HEALTH = BUILDER
            .defineInRange("health", 400.0, 1.0, 100000.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_ARMOR = BUILDER
            .comment("Armor points, on top of what its plates take off hits on the body.")
            .defineInRange("armor", 4.0, 0.0, 30.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_DAMAGE = BUILDER
            .comment("Attack damage. Each attack deals this times its multiplier.")
            .defineInRange("attackDamage", 14.0, 0.0, 10000.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_SPEED = BUILDER
            .comment("Movement speed on foot.")
            .defineInRange("movementSpeed", 0.28, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_FLYING_SPEED = BUILDER
            .comment("Flying speed, in blocks a tick (0.5 is 10 blocks a second).")
            .defineInRange("flyingSpeed", 0.5, 0.05, 2.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_NOTICE_RANGE = BUILDER
            .comment("How close a player must come, in sight, before it attacks, in blocks.")
            .defineInRange("noticeRange", 32.0, 1.0, 128.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_FOLLOW_RANGE = BUILDER
            .comment("How far away it gives up on a player, in blocks.")
            .defineInRange("followRange", 96.0, 8.0, 256.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_CHARGE_MULTIPLIER = BUILDER
            .comment("Horn charge damage as a multiple of attack damage.")
            .defineInRange("chargeMultiplier", 1.6, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_SNAP_MULTIPLIER = BUILDER
            .comment("Mandible snap damage as a multiple of attack damage.")
            .defineInRange("snapMultiplier", 1.0, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_SWEEP_MULTIPLIER = BUILDER
            .comment("Tail sweep damage as a multiple of attack damage.")
            .defineInRange("sweepMultiplier", 1.2, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_GUST_MULTIPLIER = BUILDER
            .comment("Damage of each of the 5 hits of the wing gust as a multiple of attack damage.")
            .defineInRange("gustMultiplier", 0.15, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_BLAST_MULTIPLIER = BUILDER
            .comment("Damage of each wind blast it hits someone with as a multiple of attack damage (half to those beside them).")
            .defineInRange("blastMultiplier", 0.5, 0.0, 100.0);

    public static final ModConfigSpec.IntValue GALE_DARTER_BLAST_COUNT = BUILDER
            .comment("Wind blasts it spits in a row (two more while it rages).")
            .defineInRange("blastCount", 5, 1, 50);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_SNATCH_MULTIPLIER = BUILDER
            .comment("Damage of the grab as a multiple of attack damage (the fall comes on top).")
            .defineInRange("snatchMultiplier", 0.5, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_SNATCH_HEIGHT = BUILDER
            .comment("How high it carries someone before it drops them, in blocks.")
            .defineInRange("snatchHeight", 14.0, 1.0, 64.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_BREACH_MULTIPLIER = BUILDER
            .comment("Damage of a breach landing as a multiple of attack damage.")
            .defineInRange("breachMultiplier", 1.8, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_WAVE_MULTIPLIER = BUILDER
            .comment("Fin wave damage as a multiple of attack damage.")
            .defineInRange("waveMultiplier", 0.9, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_TRAMPLE_MULTIPLIER = BUILDER
            .comment("Damage to anything it walks into (checked twice a second) as a multiple of attack damage.")
            .defineInRange("trampleMultiplier", 0.25, 0.0, 100.0);

    public static final ModConfigSpec.IntValue GALE_DARTER_STUCK_SECONDS = BUILDER
            .comment("Seconds its horn stays stuck when it charges into a wall.")
            .defineInRange("stuckSeconds", 5, 0, 60);

    public static final ModConfigSpec.IntValue GALE_DARTER_STAGGER_SECONDS = BUILDER
            .comment("Seconds it lies staggered every 20% of its health.")
            .defineInRange("staggerSeconds", 4, 1, 120);

    public static final ModConfigSpec.DoubleValue GALE_DARTER_SLEEP_HEAL = BUILDER
            .comment("Share of its max health it heals per second while it sleeps at its roost.")
            .defineInRange("sleepHealPerSecond", 0.005, 0.0, 1.0);

    static {
        BUILDER.pop(); // gale_darter
    }

    // ------------------------------------------------------------------ thornreaper (mantis Behemoth)
    static {
        BUILDER.comment("The Thornreaper, a giant mantis boss (Behemoth). It waits perfectly still, ambushes anyone who comes close and",
                "fights in phases: every 20% of its health it loses, it staggers and unlocks a new attack (invisible ambush,",
                "needle spray, leap slash, defensive burrow). Every attack's damage is attackDamage times its multiplier.",
                "Stat changes apply to Thornreapers already in the world the next time they load.").push("thornreaper");
    }

    public static final ModConfigSpec.DoubleValue THORNREAPER_HEALTH = BUILDER
            .defineInRange("health", 400.0, 1.0, 100000.0);

    public static final ModConfigSpec.DoubleValue THORNREAPER_ARMOR = BUILDER
            .comment("Armor points (values above 30 are capped by the game).")
            .defineInRange("armor", 12.0, 0.0, 30.0);

    public static final ModConfigSpec.DoubleValue THORNREAPER_DAMAGE = BUILDER
            .comment("Attack damage. Each attack deals this times its multiplier.")
            .defineInRange("attackDamage", 14.0, 0.0, 10000.0);

    public static final ModConfigSpec.DoubleValue THORNREAPER_SPEED = BUILDER
            .comment("Movement speed while it chases (it walks at half this behind its guard).")
            .defineInRange("movementSpeed", 0.64, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue THORNREAPER_AMBUSH_RANGE = BUILDER
            .comment("How close a player must come to a waiting (or buried) Thornreaper to set off its ambush, in blocks.")
            .defineInRange("ambushRange", 8.0, 1.0, 32.0);

    public static final ModConfigSpec.DoubleValue THORNREAPER_AMBUSH_MULTIPLIER = BUILDER
            .comment("Ambush strike damage (a 9x9 area on the spot the player stood) as a multiple of attack damage.")
            .defineInRange("ambushMultiplier", 1.5, 0.0, 100.0);

    public static final ModConfigSpec.IntValue THORNREAPER_AMBUSH_EFFECT_SECONDS = BUILDER
            .comment("Seconds of Slowness IV and Poison II the ambush strike gives.")
            .defineInRange("ambushEffectSeconds", 5, 0, 600);

    public static final ModConfigSpec.DoubleValue THORNREAPER_SLASH_MULTIPLIER = BUILDER
            .comment("Damage of each scythe cut of the slash as a multiple of attack damage.")
            .defineInRange("slashMultiplier", 1.0, 0.0, 100.0);

    public static final ModConfigSpec.IntValue THORNREAPER_SLASH_COMBO = BUILDER
            .comment("Slashes in a row before the slash goes on cooldown.")
            .defineInRange("slashCombo", 3, 1, 20);

    public static final ModConfigSpec.IntValue THORNREAPER_SLASH_COOLDOWN = BUILDER
            .comment("Seconds the slash rests after a combo.")
            .defineInRange("slashCooldownSeconds", 5, 0, 600);

    public static final ModConfigSpec.DoubleValue THORNREAPER_SMASH_MULTIPLIER = BUILDER
            .comment("Smash damage to anything in front of it as a multiple of attack damage.")
            .defineInRange("smashMultiplier", 1.5, 0.0, 100.0);

    public static final ModConfigSpec.IntValue THORNREAPER_STUCK_SECONDS = BUILDER
            .comment("Seconds it must be stuck while chasing before it smashes through (from the first phase transition on).")
            .defineInRange("stuckSeconds", 3, 1, 60);

    public static final ModConfigSpec.DoubleValue THORNREAPER_NEEDLE_MULTIPLIER = BUILDER
            .comment("Damage of each poison needle of the needle spray as a multiple of attack damage.")
            .defineInRange("needleMultiplier", 0.12, 0.0, 100.0);

    public static final ModConfigSpec.IntValue THORNREAPER_NEEDLES_PER_SECOND = BUILDER
            .comment("Needles the spray fires per second, for 4 seconds.")
            .defineInRange("needlesPerSecond", 20, 1, 100);

    public static final ModConfigSpec.DoubleValue THORNREAPER_NEEDLE_RANGE = BUILDER
            .comment("How far the needles fly, in blocks.")
            .defineInRange("needleRange", 48.0, 4.0, 128.0);

    public static final ModConfigSpec.DoubleValue THORNREAPER_NEEDLE_SPREAD = BUILDER
            .comment("Half-width of the needle cone, in degrees.")
            .defineInRange("needleSpread", 4.0, 0.0, 45.0);

    public static final ModConfigSpec.IntValue THORNREAPER_SPRAY_COOLDOWN = BUILDER
            .comment("Seconds between needle sprays.")
            .defineInRange("sprayCooldownSeconds", 12, 0, 600);

    public static final ModConfigSpec.DoubleValue THORNREAPER_SPIN_MULTIPLIER = BUILDER
            .comment("Damage of each of the 15 hits of the leap slash spin as a multiple of attack damage.")
            .defineInRange("spinMultiplier", 0.25, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue THORNREAPER_TRAMPLE_MULTIPLIER = BUILDER
            .comment("Damage dealt to anything it walks into or over (checked twice a second) as a multiple of attack damage.")
            .defineInRange("trampleMultiplier", 0.3, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue THORNREAPER_TRAMPLE_KNOCKBACK = BUILDER
            .comment("Knockback strength when it walks into or over something.")
            .defineInRange("trampleKnockback", 1.2, 0.0, 10.0);

    public static final ModConfigSpec.IntValue THORNREAPER_LEAP_COOLDOWN = BUILDER
            .comment("Seconds between leap slashes.")
            .defineInRange("leapCooldownSeconds", 10, 0, 600);

    public static final ModConfigSpec.IntValue THORNREAPER_STAGGER_SECONDS = BUILDER
            .comment("How long a stagger (and the daze after being pulled out of its burrow) lasts, in seconds.")
            .defineInRange("staggerSeconds", 8, 1, 120);

    public static final ModConfigSpec.IntValue THORNREAPER_INVISIBLE_SECONDS = BUILDER
            .comment("How long the invisibility lasts at most, in seconds.")
            .defineInRange("invisibleSeconds", 30, 1, 600);

    public static final ModConfigSpec.IntValue THORNREAPER_BURROW_COOLDOWN = BUILDER
            .comment("Seconds between defensive burrows.")
            .defineInRange("burrowCooldownSeconds", 45, 0, 3600);

    public static final ModConfigSpec.DoubleValue THORNREAPER_BURROW_HEAL = BUILDER
            .comment("Share of its max health it heals per second while buried.")
            .defineInRange("burrowHealPerSecond", 0.01, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue THORNREAPER_DAZED_DAMAGE = BUILDER
            .comment("Damage it takes while dazed after being pulled out of its burrow, as a multiple of normal.")
            .defineInRange("dazedDamageMultiplier", 1.5, 1.0, 100.0);

    public static final ModConfigSpec.IntValue THORNREAPER_GIVE_UP_DISTANCE = BUILDER
            .comment("Before its first phase transition it stops chasing a player who gets this far away, in blocks.",
                    "After it, it chases until the player leaves its vision range (followRange) or its chunk unloads.")
            .defineInRange("giveUpDistance", 32, 4, 256);

    public static final ModConfigSpec.IntValue THORNREAPER_FOLLOW_RANGE = BUILDER
            .comment("Vision range, in blocks.")
            .defineInRange("followRange", 64, 8, 256);

    static {
        BUILDER.pop(); // thornreaper
    }

    // ------------------------------------------------------------------ block damage (vehicles and player bases)
    static {
        BUILDER.comment("Hive mobs breaking into vehicles and player bases. Blocks have no health in vanilla, so the mod tracks damage on",
                "each block a hive mob hits: cracks show as it builds up and the block breaks when it reaches the block's hull HP",
                "(its hardness times hullHpPerHardness). A hit deals the attack's damage times that attack's hull multiplier (set in",
                "each mob's section) times damageScale. Vehicles are moving structures from Sable (Create Aeronautics airships, planes,",
                "tanks and walkers); with Sable not installed there are none. Hive blocks and blocks of maxHardness or more are never",
                "damaged, natural terrain (the jginfest:breach_immune tag) only by terrainDiggers, glass and the like (the",
                "jginfest:acid_resistant tag) not by acid, and nothing is when the mobGriefing game rule is off.").push("block_damage");
    }

    public static final ModConfigSpec.BooleanValue DAMAGE_VEHICLES = BUILDER
            .comment("Hive mobs damage the blocks of Sable vehicles they attack or that shield their target.")
            .define("vehicles", true);

    public static final ModConfigSpec.BooleanValue DAMAGE_PLAYER_BASES = BUILDER
            .comment("Hive mobs break through walls and other placed blocks that keep them from their target.")
            .define("playerBases", true);

    public static final ModConfigSpec.DoubleValue HULL_HP_PER_HARDNESS = BUILDER
            .comment("Hull HP per point of block hardness. Planks (hardness 2) have 20 HP at 10, iron blocks (5) 50, ancient debris (30) 300.")
            .defineInRange("hullHpPerHardness", 10.0, 0.1, 10000.0);

    public static final ModConfigSpec.DoubleValue HULL_DAMAGE_SCALE = BUILDER
            .comment("Scales all block damage from hive mobs.")
            .defineInRange("damageScale", 1.0, 0.0, 100.0);

    public static final ModConfigSpec.IntValue HULL_DAMAGE_FADE_SECONDS = BUILDER
            .comment("Damage on a block that is not hit again for this many seconds fades away.")
            .defineInRange("fadeSeconds", 60, 1, 3600);

    public static final ModConfigSpec.IntValue HULL_MAX_TRACKED_BLOCKS = BUILDER
            .comment("Most damaged blocks tracked at once per dimension. Past this, hits only break blocks they can break outright.")
            .defineInRange("maxTrackedBlocks", 4096, 16, 1000000);

    public static final ModConfigSpec.DoubleValue MAX_BREAKABLE_HARDNESS = BUILDER
            .comment("Blocks this hard or harder can't be broken by hive mobs, on vehicles or in bases. Obsidian, crying obsidian",
                    "and netherite blocks are 50; raise it past 50 to let them through.")
            .defineInRange("maxHardness", 50.0, 0.0, 1000000.0);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> TERRAIN_DIGGERS = BUILDER
            .comment("Mobs that may also dig through natural terrain (blocks in the jginfest:breach_immune tag) to reach a target.",
                    "Entity ids, such as jginfest:corpse_beetle.")
            .defineListAllowEmpty("terrainDiggers", List.of("jginfest:corpse_beetle"), () -> "", o -> o instanceof String);

    public static final ModConfigSpec.IntValue BREACH_STUCK_SECONDS = BUILDER
            .comment("How long a melee hive mob must be stuck, unable to reach its target, before it starts breaking through what",
                    "is in its way. Vehicles shielding the target are attacked at once.")
            .defineInRange("stuckSeconds", 2, 0, 60);

    static {
        BUILDER.pop(); // block_damage
    }

    // ------------------------------------------------------------------ wild spawns
    static {
        BUILDER.comment("Wild arthropods: hive mobs that spawn out in the world on their own, so players meet arthropods",
                "far from any hive. Each list entry is 'id,weight,minGroup,maxGroup,minDay,minDistance':",
                "  id           an entity id (mobs from other mods work; unknown ids are skipped with a warning)",
                "  weight       how often it is picked compared to the other entries that are unlocked",
                "  minGroup/maxGroup  how many spawn together",
                "  minDay       in-game days the world must have run before it can spawn (0 = from the start)",
                "  minDistance  blocks from world spawn before it can spawn, so dangerous kinds stay away from spawn",
                "Everything after the id is optional (defaults: weight 1, group 1-1, day 0, distance 0).",
                "A wild arthropod that spawns inside a loaded hive's territory is claimed by that hive (checked once,",
                "when it spawns): it belongs to the hive, so killing it discovers the hive, but it does not count",
                "towards the hive's population and the queen never replaces it.").push("wild_spawns");
    }

    public static final ModConfigSpec.BooleanValue WILD_SPAWNS = BUILDER
            .comment("Turns wild arthropod spawning on or off. It also follows the doMobSpawning game rule, and hostile",
                    "entries don't spawn on Peaceful.")
            .define("enabled", true);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> WILD_DIMENSIONS = BUILDER
            .comment("Dimensions wild arthropods spawn in.")
            .defineListAllowEmpty("dimensions", List.of("minecraft:overworld"), () -> "", o -> o instanceof String);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> WILD_DAY_ENTRIES = BUILDER
            .comment("Daytime spawns: passive arthropods and low-danger hostiles (a lone Swarmling). They spawn by day on",
                    "ground open to the sky, in any light.")
            .defineListAllowEmpty("dayEntries", List.of("jginfest:grazer,1,1,3,0,0", "jginfest:swarmling,2,1,1,0,0"), () -> "", o -> o instanceof String);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> WILD_DARK_ENTRIES = BUILDER
            .comment("Dark spawns: they follow vanilla's monster rules, so they spawn wherever it is dark enough for a",
                    "zombie: on the surface at night, and in caves at any time. Hostile mobs here count towards",
                    "vanilla's monster cap like any monster.")
            .defineListAllowEmpty("darkEntries", List.of(
                    "jginfest:corpse_beetle,3,1,2,0,0",
                    "jginfest:spitter,2,1,1,3,600",
                    "jginfest:lurker,2,1,1,1,0"), () -> "", o -> o instanceof String);

    public static final ModConfigSpec.IntValue WILD_DAY_CAP = BUILDER
            .comment("Most day-list arthropods within capRadius of a player before no more day spawns happen near them.")
            .defineInRange("dayCap", 4, 0, 200);

    public static final ModConfigSpec.IntValue WILD_NIGHT_CAP = BUILDER
            .comment("Most dark-list arthropods within capRadius of a player at night.")
            .defineInRange("nightCap", 10, 0, 200);

    public static final ModConfigSpec.IntValue WILD_CAVE_CAP = BUILDER
            .comment("Most dark-list arthropods within capRadius of a player by day (they can only be in caves then).")
            .defineInRange("caveCap", 5, 0, 200);

    public static final ModConfigSpec.IntValue WILD_CAP_RADIUS = BUILDER
            .comment("Radius around each player, in blocks, that the caps count arthropods in.")
            .defineInRange("capRadius", 64, 16, 256);

    public static final ModConfigSpec.IntValue WILD_INTERVAL = BUILDER
            .comment("Ticks between spawn attempts around each player (20 ticks = 1 second). Lower means caps fill faster.")
            .defineInRange("intervalTicks", 40, 1, 12000);

    public static final ModConfigSpec.DoubleValue WILD_DAY_CHANCE = BUILDER
            .comment("Chance that a spawn attempt for the day list goes ahead. Passive arthropods don't despawn, like",
                    "cows, so keep this low.")
            .defineInRange("dayChance", 0.1, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue WILD_DARK_CHANCE = BUILDER
            .comment("Chance that a spawn attempt for the dark list goes ahead.")
            .defineInRange("darkChance", 0.5, 0.0, 1.0);

    public static final ModConfigSpec.IntValue WILD_MIN_DISTANCE = BUILDER
            .comment("Wild arthropods spawn at least this far from every player, in blocks...")
            .defineInRange("minPlayerDistance", 24, 0, 128);

    public static final ModConfigSpec.IntValue WILD_MAX_DISTANCE = BUILDER
            .comment("...and at most this far from the player they spawn around. Keep it below capRadius.")
            .defineInRange("maxPlayerDistance", 56, 8, 128);

    public static final ModConfigSpec.BooleanValue WILD_CLAIM = BUILDER
            .comment("Loaded hives claim wild arthropods that spawn in their territory.")
            .define("hivesClaim", true);

    public static final ModConfigSpec.IntValue WILD_CLAIM_MARGIN = BUILDER
            .comment("A hive's territory reaches this many blocks past its farthest room, at every height.")
            .defineInRange("claimMargin", 32, 0, 256);

    static {
        BUILDER.pop(); // wild_spawns
    }

    static final ModConfigSpec SPEC = BUILDER.build();

    private static ModConfigSpec.ConfigValue<List<? extends String>> stringList(String name, List<String> defaults) {
        return BUILDER.defineListAllowEmpty(name, defaults, () -> "", o -> o instanceof String);
    }

    public static List<? extends String> minerals(int tier) {
        return switch (Math.max(1, Math.min(4, tier))) {
            case 1 -> MINERALS_TIER_1.get();
            case 2 -> MINERALS_TIER_2.get();
            case 3 -> MINERALS_TIER_3.get();
            default -> MINERALS_TIER_4.get();
        };
    }

    public static List<? extends String> loot(int tier) {
        return switch (Math.max(1, Math.min(4, tier))) {
            case 1 -> LOOT_TIER_1.get();
            case 2 -> LOOT_TIER_2.get();
            case 3 -> LOOT_TIER_3.get();
            default -> LOOT_TIER_4.get();
        };
    }

    /** Reads a per-tier integer list, falling back to the defaults if the list is too short. */
    public static int[] perTier(ModConfigSpec.ConfigValue<List<? extends Integer>> value, int[] fallback) {
        List<? extends Integer> list = value.get();
        if (list.size() < 4) return fallback;
        int[] out = new int[4];
        for (int i = 0; i < 4; i++) out[i] = list.get(i);
        return out;
    }

    /** A per-tier list read for tier 1 to 5 (tier 5 and beyond use the last entry). */
    public static int forTier(ModConfigSpec.ConfigValue<List<? extends Integer>> value, int tier) {
        List<? extends Integer> list = value.get();
        if (list.isEmpty()) return 0;
        return list.get(Math.max(0, Math.min(tier - 1, list.size() - 1)));
    }

    private InfestationConfig() {}
}
