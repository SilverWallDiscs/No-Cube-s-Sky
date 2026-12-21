# No Cube's Sky

A procedural flat-planet universe for Minecraft: Java Edition.

## Project target

- Minecraft: **1.20.1**
- Mod loader: **Fabric**
- Java: **17**
- Fabric API: **0.92.13+1.20.1**
- Version: **0.1.0**

All planets are designed as flat, finite, square surfaces. The planned surface topology connects north to south and east to west, while universe identity, planet storage and local Minecraft coordinates remain separate systems.

## Requirements

- Java 17 (JDK)
- Internet access on first build, to download Gradle and Minecraft/Fabric dependencies

## Build

Linux/macOS: \`./gradlew build\`

Windows: \`gradlew.bat build\`

The distributable mod JAR is created in \`build/libs/no-cubes-sky-0.1.0.jar\`.

The lightweight launchers use Gradle 8.7. If Gradle is available on \`PATH\`, they use that installation; otherwise, they download Gradle 8.7 and verify its published SHA-256 checksum.

## First in-game smoke test

1. Install Fabric Loader for Minecraft 1.20.1 and Fabric API 0.92.13+1.20.1.
2. Put the mod JAR into the instance's \`mods\` folder.
3. Start a single-player world or a dedicated server.
4. Run \`/ncs info\`.
5. Confirm that chat reports No Cube's Sky version \`0.1.0\`.

This phase establishes the mod skeleton. It does not yet replace vanilla world generation or add planets.

## Semantic versioning

The project uses strict **MAJOR.MINOR.PATCH** versions. See [docs/VERSIONING.md](docs/VERSIONING.md).

## Roadmap

See [ROADMAP.md](ROADMAP.md).
