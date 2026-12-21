# No Cube's Sky

A procedural flat-planet universe for Minecraft: Java Edition.

## Project target

- Minecraft: **1.20.1**
- Mod loader: **Fabric**
- Java: **17**
- Fabric API: **0.92.13+1.20.1**
- Version: **0.4.0**

All planets are designed as flat, finite, square surfaces. The planned surface topology connects north to south and east to west, while universe identity, planet storage and local Minecraft coordinates remain separate systems.

## Requirements

- Java 17 (JDK)
- Internet access on first build, to download Gradle and Minecraft/Fabric dependencies

## Build

Linux/macOS: `./gradlew build`

Windows: `gradlew.bat build`

The distributable mod JAR is created in `build/libs/no-cubes-sky-0.4.0.jar`.

The lightweight launchers use Gradle 8.7. If Gradle is available on `PATH`, they use that installation; otherwise, they download Gradle 8.7 and verify its published SHA-256 checksum.

## Install and smoke test

1. Install Fabric Loader for Minecraft 1.20.1 and Fabric API 0.92.13+1.20.1.
2. Put the mod JAR into the instance's `mods` folder.
3. Start a new single-player Overworld or a dedicated server.
4. Run `/ncs info`.
5. Confirm that chat reports No Cube's Sky version `0.4.0`.

## Square-planet terrain prototype (0.4.0)

**Use a disposable test world.** The generator creates a 256x256 floating test surface in the Overworld at the middle of the world's vertical range. It writes normal Minecraft blocks into that area and does not restore blocks if the test is abandoned. It does not intentionally modify terrain at the world's normal surface height.

1. Run `/ncs planet test` to create a temporary square session around your position.
2. Run `/ncs planet biome` to preview the terrain profile and climate at your current position.
3. Run `/ncs planet generate` to generate the terrain. One chunk is processed per server tick and progress messages are sent.
4. Explore the surface. The six material profiles are Ocean, Grassland, Desert, Tundra, Highlands and Wetland. They are derived from deterministic periodic temperature/moisture fields plus the periodic height field.
5. Use `/ncs planet edge east`, then walk across the border. Repeat with `west`, `north`, `south` and a diagonal. Use `/ncs planet biome` on either side to compare the profile and climate values.
6. Run `/ncs planet exit` to disable wrapping. The generated blocks remain in the save.

The test sampler uses the Overworld seed plus a fixed mod salt. The temporary session is cleared when you disconnect or stop the server. The generated blocks are ordinary saved world blocks, but the planet's logical identity and generation state are not yet persisted.

### Current limitations

- Terrain profiles are not yet registered Minecraft biomes, and the project does not yet provide a native `BiomeSource`.
- The materializer is not yet a registered vanilla/Fabric `ChunkGenerator`.
- The test surface uses one climate model and one sea level.
- Caves, ores, structures, weather, flora/fauna and planet-specific resources are not implemented.
- Test the prototype in a new world; generated terrain is not automatically removed by `/ncs planet exit`.

## Semantic versioning

The project uses strict **MAJOR.MINOR.PATCH** versions. See [docs/VERSIONING.md](docs/VERSIONING.md).

## Roadmap

See [ROADMAP.md](ROADMAP.md).
