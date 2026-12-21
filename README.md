# No Cube's Sky

A procedural flat-planet universe for Minecraft: Java Edition.

## Project target

- Minecraft: **1.20.1**
- Mod loader: **Fabric**
- Java: **17**
- Fabric API: **0.92.13+1.20.1**
- Version: **0.8.0** (MAJOR.MINOR.PATCH)

All planets are designed as flat, finite, square surfaces. Their terrain and climate fields repeat periodically across both horizontal axes. The long-term design keeps planet identity and local Minecraft coordinates separate and uses one active Minecraft world for interplanetary travel.

## Requirements

- Java 17 (JDK)
- Fabric Loader and Fabric API for Minecraft 1.20.1
- Internet access on first build to download Gradle and Minecraft/Fabric dependencies

## Build

Linux/macOS: `./gradlew build`

Windows: `gradlew.bat build`

The distributable mod JAR is created in `build/libs/no-cubes-sky-0.8.0.jar`.

The project uses Gradle 8.7, Fabric Loom 1.6.12 and Yarn `1.20.1+build.10`.

## Install

1. Install Fabric Loader for Minecraft 1.20.1 and Fabric API 0.92.13+1.20.1.
2. Put the mod JAR into the instance's `mods` folder.
3. Start Minecraft and create a **new disposable test world**.
4. In the world creation screen, select **No Cube's Sky: Square Planet** as the world preset.
5. Enter the world and run `/ncs info` and `/ncs worldgen`.

The world preset installs the native `no-cubes-sky:square_planet` `ChunkGenerator` and `no-cubes-sky:periodic_planet` `BiomeSource` for the Overworld. Nether and End remain vanilla. Existing worlds are not converted by installing the mod.

## Native square-planet world generation (0.5.0)

The native generator creates terrain directly while Minecraft generates chunks; it no longer relies only on the earlier block-placement materializer. The default preset uses a 256-block horizontal period, a configured prototype seed, and the existing periodic terrain/climate sampler. The configured seed is now recorded as the primary planet's persisted generation seed in the universe catalogue. The vertical range is the standard Overworld range (-64 through 319), with a flat bedrock floor and sea level 60.

The `BiomeSource` maps six deterministic terrain profiles to existing vanilla biome registry entries in this order:

1. Ocean → `minecraft:ocean`
2. Grassland → `minecraft:plains`
3. Desert → `minecraft:desert`
4. Tundra → `minecraft:snowy_plains`
5. Highlands → `minecraft:windswept_hills`
6. Wetland → `minecraft:swamp`

These are native biome selections, but this release does **not** register six new custom `Biome` definitions. The terrain profile and biome selection use the periodic sample fields; the biome list order is part of the preset codec contract.

### Test commands

- `/ncs info` — report the mod version.
- `/ncs worldgen` — report the active generator, period, configured planet seed and whether it matches the persistent catalogue.
- `/ncs planet test` — enable the separate temporary wrap-around test session.
- `/ncs planet biome` — inspect the temporary session's sampled terrain profile and climate.
- `/ncs planet generate` — run the older 256×256 floating-surface materializer in the Overworld.
- `/ncs planet edge east|west|north|south` — move to an edge of the temporary wrap-around test area.
- `/ncs planet status` — inspect the temporary test session.
- `/ncs planet exit` — disable the temporary wrap-around session.

**Important:** the native chunk generator samples the repeating planet pattern in world coordinates; the separate `/ncs planet test` command enables the existing player edge-wrapping prototype. Native worldgen does not yet automatically teleport players across the planet boundary.

## Current limitations

- The current world preset still supplies one fixed prototype seed; the catalogue now persists and verifies that exact seed, but independent seed selection for each planet is not implemented yet.
- The six profiles reuse vanilla biome entries; new biome definitions and custom biome effects are not registered.
- Caves are disabled in the custom generator. Surface decoration, ores, structures, weather and planet-specific resources are not yet implemented as planet-owned systems.
- Height is fixed to the standard Overworld range (-64..319).
- Planet identity, chunk storage by planet, planet streaming, orbital travel and interplanetary flight are not implemented.
- The old floating materializer writes ordinary blocks into an existing Overworld and does not restore them on `/ncs planet exit`. Avoid running it in a world you care about.

## Persistent universe catalogue and coordinates (0.8.0)

The first persistent universe model is created lazily when a player runs `/ncs universe`. It is stored through the Overworld's persistent-state manager, so the catalogue belongs to the save and is shared logically across dimensions.

The hierarchy is **Universe → Galaxy → StarSystem → Star → Planet → Moon**, with a **Sector → Region** surface address. Galaxy and star-system positions are persisted in a separate logical coordinate frame measured in light-years (ly); planet and moon orbits use astronomical units (AU), converted to light-years when computing their universe position. These values are never represented as giant Minecraft block coordinates. Stable UUIDs are derived from the Minecraft world's seed and each object's logical path. The universe identity/seed remains tied to the save; the primary planet's `seed` records the exact value configured in the active native `PeriodicPlanetBiomeSource` / `SquarePlanetChunkGenerator`.

`/ncs universe planet` reports `worldgen-seed-match=true` when the stored primary-planet seed agrees with the active generator. `/ncs worldgen` reports the same link alongside the configured seed. If a version-2 save and its current generator disagree, the mod warns and preserves the stored value instead of silently rewriting it.

The `PersistentState` format is now version 3. Version-1 and version-2 catalogues are migrated while preserving universe and planet UUIDs. Missing galaxy/system coordinates are assigned the origin; the configured generator seed is retained as the primary planet generation seed. The pure-Java `UniverseMigration` helper tests the migration decisions without requiring Minecraft NBT classes in the test classpath.

Commands:

- `/ncs universe` — create or inspect the saved universe catalogue.
- `/ncs universe planet` — inspect the primary planet, seed, surface size, generator profile, moons, sectors, regions and seed match.
- `/ncs universe coordinates` — convert your current Minecraft block position into canonical planet-local X/Z, resolve its sector/region address and show the planet's logical universe position in light-years.
- `/ncs universe catalog` — list the galaxies, systems, stars, planets and moons in the saved catalogue.

This connects the first planet's identity/seed record to native worldgen and establishes the coordinate contract. The current prototype still has one galaxy, one star system and one planet, and its world preset still supplies one configured prototype seed. Discovery state, dynamic orbit simulation, multi-planet generation switching and chunk storage keyed by planet/region remain future work.

## Semantic versioning

Strict **MAJOR.MINOR.PATCH** versioning is required. See [docs/VERSIONING.md](docs/VERSIONING.md).

## Roadmap

See [ROADMAP.md](ROADMAP.md).
