# No Cube's Sky

A procedural flat-planet universe for Minecraft: Java Edition.

## Project target

- Minecraft: **1.20.1**
- Mod loader: **Fabric**
- Java: **17**
- Fabric API: **0.92.13+1.20.1**
- Version: **0.6.0** (MAJOR.MINOR.PATCH)

All planets are designed as flat, finite, square surfaces. Their terrain and climate fields repeat periodically across both horizontal axes. The long-term design keeps planet identity and local Minecraft coordinates separate and uses one active Minecraft world for interplanetary travel.

## Requirements

- Java 17 (JDK)
- Fabric Loader and Fabric API for Minecraft 1.20.1
- Internet access on first build to download Gradle and Minecraft/Fabric dependencies

## Build

Linux/macOS: `./gradlew build`

Windows: `gradlew.bat build`

The distributable mod JAR is created in `build/libs/no-cubes-sky-0.6.0.jar`.

The project uses Gradle 8.7, Fabric Loom 1.6.12 and Yarn `1.20.1+build.10`.

## Install

1. Install Fabric Loader for Minecraft 1.20.1 and Fabric API 0.92.13+1.20.1.
2. Put the mod JAR into the instance's `mods` folder.
3. Start Minecraft and create a **new disposable test world**.
4. In the world creation screen, select **No Cube's Sky: Square Planet** as the world preset.
5. Enter the world and run `/ncs info` and `/ncs worldgen`.

The world preset installs the native `no-cubes-sky:square_planet` `ChunkGenerator` and `no-cubes-sky:periodic_planet` `BiomeSource` for the Overworld. Nether and End remain vanilla. Existing worlds are not converted by installing the mod.

## Native square-planet world generation (0.5.0)

The native generator creates terrain directly while Minecraft generates chunks; it no longer relies only on the earlier block-placement materializer. The default preset uses a 256-block horizontal period, a fixed prototype seed, and the existing periodic terrain/climate sampler. The vertical range is the standard Overworld range (-64 through 319), with a flat bedrock floor and sea level 60.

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
- `/ncs worldgen` — report whether the active world uses the native square-planet generator and its period.
- `/ncs planet test` — enable the separate temporary wrap-around test session.
- `/ncs planet biome` — inspect the temporary session's sampled terrain profile and climate.
- `/ncs planet generate` — run the older 256×256 floating-surface materializer in the Overworld.
- `/ncs planet edge east|west|north|south` — move to an edge of the temporary wrap-around test area.
- `/ncs planet status` — inspect the temporary test session.
- `/ncs planet exit` — disable the temporary wrap-around session.

**Important:** the native chunk generator samples the repeating planet pattern in world coordinates; the separate `/ncs planet test` command enables the existing player edge-wrapping prototype. Native worldgen does not yet automatically teleport players across the planet boundary.

## Current limitations

- The world preset uses a fixed prototype seed and a 256-block period; per-world/per-planet seed management is not implemented yet.
- The six profiles reuse vanilla biome entries; new biome definitions and custom biome effects are not registered.
- Caves are disabled in the custom generator. Surface decoration, ores, structures, weather and planet-specific resources are not yet implemented as planet-owned systems.
- Height is fixed to the standard Overworld range (-64..319).
- Planet identity, chunk storage by planet, planet streaming, orbital travel and interplanetary flight are not implemented.
- The old floating materializer writes ordinary blocks into an existing Overworld and does not restore them on `/ncs planet exit`. Avoid running it in a world you care about.

## Persistent universe catalogue (0.6.0)

The first persistent universe model is created lazily when a player runs `/ncs universe`. It is stored through the Overworld's persistent-state manager, so the catalogue belongs to the save and is shared logically across dimensions.

The prototype hierarchy is **Universe → Galaxy → StarSystem → Star → Planet → Moon**, with normalized orbital parameters and an initial **Sector → Region** address. Stable UUIDs are derived from the Minecraft world's seed and each object's logical path. Planet and moon seeds are derived independently and deterministically. The data has an explicit schema version.

Commands:

- `/ncs universe` — create or inspect the saved universe catalogue.
- `/ncs universe planet` — inspect the primary planet, seed, surface size, generator profile, moons, sectors and regions.

This release introduces the persistent data model only. It does **not** yet change the fixed seed inside the 0.5.0 world preset, use the catalogue to generate chunks, implement real orbital motion, or provide editing/discovery interfaces. Orbital values are normalized project units, not Minecraft blocks or physical-distance units.

## Semantic versioning

Strict **MAJOR.MINOR.PATCH** versioning is required. See [docs/VERSIONING.md](docs/VERSIONING.md).

## Roadmap

See [ROADMAP.md](ROADMAP.md).
