# Joyg's Arthropod Infestation

An alien insect overhaul for Minecraft: the world is infested with giant arthropods that live in growing hives, guard resources, and strike back at the player who disrupts their ecosystem.

## Versions

| | |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1.248 |
| GeckoLib | 4.9.6 (`geckolib-neoforge-1.21.1`) |
| Java | 21 |
| Mod id | `jginfest` |

Versions live in `gradle.properties`.

## Building

```sh
./gradlew build          # jar in build/libs/
./gradlew runClient      # dev client
./gradlew runServer      # dev dedicated server
./gradlew runData        # data generators -> src/generated/resources
./gradlew runGameTestServer  # tests in a running server (the gametest package)
```

Open the folder in IntelliJ IDEA (or Eclipse) as a Gradle project. ModDevGradle sets up the run configurations on import.

## Layout

- `src/main/java/com/joyg63tk/jginfest/Infestation.java` mod entry point
- `.../client/InfestationClient.java` client-only setup (GeckoLib renderers go here)
- `.../registry/ModRegistries.java` deferred registers for blocks, items, entities, block entities, sounds and creative tabs
- `src/main/templates/META-INF/neoforge.mods.toml` mod metadata (filled from `gradle.properties`)
- `src/main/resources/assets/jginfest/` textures, models, lang, GeckoLib `geo/` and `animations/`
- `.../hive/plan/` the custom room planner and room/tunnel shapes (plain Java, no Minecraft classes)
- `.../hive/HiveBuilder.java` turns planned rooms and tunnels into blocks and decorates each room type
- `.../world/HiveStructure.java`, `HivePiece.java` world generation; `.../block/entity/HiveCoreBlockEntity.java` the hive's stored plan, tier and build queue

## Behemoths

`.../entity/behemoth/` is what the roaming bosses share. A species extends `Behemoth` and gives it body parts (`PartSpec`) and extra hitboxes (`Hitbox`). It then gets:

- **Parts** with their own damage multiplier and health. Breaking one makes it flinch, drops the loot table `entities/<species>/<part>` if there is one, and can be drawn on the model through `isBroken`.
- **Flinches and topples** from focused damage to one part. Each topple makes the next one harder.
- **Rage and tiredness**: after losing a quarter of its health it rages for 30 seconds, then tires for 15.

Settings are in `config/jginfest-common.toml` under `[behemoths]`. The Thornreaper does not use this yet.

The **Gale Darter** (`.../entity/GaleDarter.java`, `[gale_darter]`) is the first built on it: it flies, walks and swims, its four wings, horn and tail fin break, and its belly is a weak spot that only shows at times. Spawn egg only for now.

## Hives

Hives generate underground in most overworld land biomes, never within `spawnProtectionRadius` (300) blocks of spawn. Each one is planned in full up to tier 4 when it generates, but only the rooms of its starting tier are built. The starting tier rises with distance from spawn and with in-game days.

| Tier | Rooms (at 1x) | New room types |
|---|---|---|
| 1 Burrow | 8 to 12 | queen chamber, brood chamber, mushroom farm, mineral stockpile, guard post; maybe tunnel junction, scavenger stash, larder |
| 2 Nest | 15 to 22 | grazer pen may appear; tunnel junction, scavenger stash and larder become required |
| 3 Hive | 25 to 35 | grazer pen becomes required; most tunnels widen to 7 blocks, chitin outer walls |
| 4 Fortress | 35 to 45 | at least one of every room type |

The queen chamber is always on the lowest floor, and the hive core inside it is sealed in core carapace, which is as hard as obsidian and needs a diamond pickaxe. Entrances open from rooms as many rooms away from the queen as the hive allows (at least 3 where possible). Rooms spread over several floors above her. Some are joined by sloping tunnels (5 blocks wide, 5 high) and some by switchbacks: two diagonal ramps with a landing between them, which let a room sit directly under another. Every ramp rises at most one block per step, so players and mobs can walk it.

Settings are in `config/jginfest-common.toml` under `[hive]`: size multiplier, spawn radius, tier odds, room counts, reach, tunnel cobweb chance, and the per-tier mineral (`[hive.minerals]`) and loot table (`[hive.loot]`) lists. How often hives appear is set in `data/jginfest/worldgen/structure_set/hive.json`.

Operator test commands:

- `/jginfest hive spawn <tier>` builds a hive under you
- `/jginfest hive grow` raises the nearest hive one tier (growth will later be driven by mobs and food)
- `/jginfest hive info` shows the nearest hive's tier and build queue
- `/locate structure jginfest:hive` finds generated hives

### Previewing layouts without the game

The planner has no Minecraft dependencies, so its layouts can be drawn as a top-down map, one panel per tier:

```sh
javac -d build/preview src/main/java/com/joyg63tk/jginfest/hive/plan/*.java tools/plan-preview/HivePlanPreview.java
java -cp build/preview HivePlanPreview <seed> <multiplier> hive.png
```
