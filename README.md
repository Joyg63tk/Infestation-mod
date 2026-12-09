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
```

Open the folder in IntelliJ IDEA (or Eclipse) as a Gradle project. ModDevGradle sets up the run configurations on import.

## Layout

- `src/main/java/com/joyg63tk/jginfest/Infestation.java` mod entry point
- `.../client/InfestationClient.java` client-only setup (GeckoLib renderers go here)
- `.../registry/ModRegistries.java` deferred registers for blocks, items, entities, block entities, sounds and creative tabs
- `src/main/templates/META-INF/neoforge.mods.toml` mod metadata (filled from `gradle.properties`)
- `src/main/resources/assets/jginfest/` textures, models, lang, GeckoLib `geo/` and `animations/`
