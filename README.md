# No Cube's Sky

A procedural flat-planet universe for Minecraft: Java Edition.

## Project target

- Minecraft: **1.20.1**
- Mod loader: **Fabric**
- Java: **17**
- Fabric API: **0.92.13+1.20.1**
- Version: **0.17.0** (MAJOR.MINOR.PATCH)

All planets are designed as flat, finite, square surfaces. Their terrain and climate fields repeat periodically across both horizontal axes. The long-term design keeps planet identity and local Minecraft coordinates separate and uses one active Minecraft world for interplanetary travel.

## Requirements

- Java 17 (JDK)
- Fabric Loader and Fabric API for Minecraft 1.20.1
- Internet access on first build to download Gradle and Minecraft/Fabric dependencies

## Build

Linux/macOS: `./gradlew build`

Windows: `gradlew.bat build`

The distributable mod JAR is created in `build/libs/no-cubes-sky-0.17.0.jar`.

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
- `/ncs origin` — show floating-origin scale, recenter threshold and grid alignment.
- `/ncs origin preview` — calculate a proposed local-frame shift from your current position without moving the world.
- `/ncs origin capture` — capture currently registered entities in the Overworld on the server thread and validate a rebase preflight without applying it.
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
- The floating-origin system provides coordinate transforms, a persisted logical frame, preview telemetry, validated immutable rebase-batch planning and a read-only capture of entities currently registered in the Overworld. It still does not reposition live chunks, blocks, entities, passengers or clients.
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
- `/ncs universe discoveries` — show this player's first-contact and explored-region progress.

- `/ncs storage` — inspect the persisted logical planet-chunk manifest; reports registered primary-planet chunks and manifest revision.
- `/ncs storage register` — register the current Overworld chunk's logical identity for the primary planet.
- `/ncs storage unregister` — remove the current chunk's logical identity from the manifest.
- `/ncs storage snapshot` — serialize the currently loaded Overworld chunk with Minecraft's native `ChunkSerializer` and save a checksummed archive copy keyed by universe/planet/chunk identity.
- `/ncs storage verify` — load the current chunk's archive file and verify its identity, size and SHA-256 checksum.
- `/ncs storage recover` — replay the current chunk's retained write-ahead journal after an interrupted snapshot, verify the archived bytes against the journal, and re-save the logical chunk manifest.

The current prototype still contains one galaxy, one star system and one planet. In 0.9.0, the server automatically records first contact with the active square planet and the first visit to each registered 64×64 surface region. Records are scoped by player UUID and universe UUID, saved in a separate Overworld PersistentState, and keep their original discovery timestamps. Tracking only runs in the Overworld when the native square-planet generator is active; Nether/End travel and worlds using another generator do not add discoveries.


## Discovery journal and per-player exploration (0.9.0)

The server tracks exploration automatically for each player while they are in the Overworld with the native square-planet generator active. First contact records the primary planet; entering a registered 64×64 region records that region's stable UUID and its first-visit timestamp. Returning to the same region does not create duplicate entries or overwrite the original timestamp. Progress is isolated by player and universe and stored in a separate Overworld `PersistentState`, so one player's discoveries do not reveal another player's progress.

Use `/ncs universe discoveries` to view the current player's discovered celestial bodies and explored regions. The prototype planet is 256×256 and currently declares 16 regions (a 4×4 grid); additional planets and unregistered sectors are not generated by this feature yet. In-game save/reload, two-player isolation and movement-based discovery should be verified before closing Fase 3.


## Coordinate transforms and floating-origin planning (0.10.0)

The coordinate layer now has a continuous local-space position type (fractional block units), a bidirectional transform between universe light-years and local blocks, and a pure-Java `OriginManager`. The prototype scale is **1 light-year = 1,000,000,000,000 local blocks**, so 1 AU is about 15.8 million blocks. The manager requests a recenter when any local axis exceeds **16,384 blocks** and aligns the planned shift to a **1,024-block grid**.

The initial logical frame is now saved in the Overworld `PersistentState`, scoped to the universe UUID. Use `/ncs origin` to inspect the saved frame and accumulated telemetry; `/ncs origin preview` records the player, proposed shift, maximum local offset observed and round-trip precision error. Preview counts and measurements survive a normal world save/restart. **This is not a live world rebase:** Minecraft blocks, chunks, entities, players, velocity, passengers and clients are not moved in 0.13.0. The next implementation step must integrate the transformation atomically with the server world and networking before real recentring is enabled.

## Semantic versioning

Strict **MAJOR.MINOR.PATCH** versioning is required. See [docs/VERSIONING.md](docs/VERSIONING.md).

## Roadmap

See [ROADMAP.md](ROADMAP.md).


## Validated floating-origin rebase batches (0.13.0)

The coordinate package now has immutable participant snapshots and a RebaseCoordinator. A prepared batch translates every captured participant by the same local shift while preserving its rotation, velocity, ground/fall state, fall-flying and player-flight flags, sprinting state, and vehicle/passenger relationships. Preparation rejects incomplete or cyclic mount graphs. A pre-commit validation pass rejects the batch if the origin frame, participant identities, captured state or mount graph changes before application.

This is a transaction-planning and safety-validation layer only. It does not capture live Minecraft entities, mutate chunks or move the world. The future server integration must still implement a server-thread capture/apply/rollback sequence, chunk/block coordinate remapping and client synchronization before any live rebase can be enabled.


## Server entity capture and rebase preflight (0.13.0)

Use `/ncs origin capture` in the Overworld. The command requires the server thread, captures the currently registered entities in that `ServerWorld`, snapshots their positions, rotations, velocities, ground/fall and flight flags, sprinting state and vehicle/passenger links, then validates the complete mounted-entity graph. If the player's current local position exceeds the recenter threshold, it also prepares a validated `RebaseBatchPlan` using that live capture.

The command is read-only: it does not move entities, chunks, blocks or clients and does not commit the saved origin frame. The capture includes entities currently registered in the Overworld only; unloaded chunk entities, block entities, chunk/block storage and other dimensions are not part of this preflight yet.


## Stable planet chunk mapping (0.14.0)

Version 0.14.0 introduces a storage identity layer for future planet-owned chunks. A logical chunk is identified by universe UUID, planet UUID and logical chunk X/Z; its temporary Minecraft chunk slot is represented separately. The in-memory mapping index enforces a one-to-one relationship, rejects slot collisions, prevents stale unload callbacks from releasing reassigned slots, and supports validated atomic replacement with a monotonic revision.

This is **not yet a persistent chunk backend**. It does not serialize chunk NBT, block entities, POI data, lighting, heightmaps or unloaded entities, and it does not modify vanilla region files. Real chunk remapping remains disabled until those data and crash-recovery paths are implemented.


## Persistent logical chunk manifest (0.15.0)

The Overworld PersistentState now stores a universe-scoped inventory of logical planet chunks. Each entry records the planet UUID and logical chunk X/Z; the manifest has a monotonic revision and rejects foreign-universe addresses and duplicate serialized entries. Use the three `/ncs storage` commands to inspect, register or unregister the current Overworld chunk for the primary planet. The registration is metadata only: it does not copy, serialize, move or replace the vanilla chunk.

Temporary Minecraft chunk slots are deliberately not saved in this manifest. They must be reassigned at runtime. The in-memory slot mapping introduced in 0.14.0 and this persistent logical manifest are separate layers.

**Still not implemented:** per-planet chunk payload serialization, block entities, POI, lighting, heightmaps, entities in unloaded chunks, journaled writes, crash recovery or actual chunk remapping.


## Compressed planet-chunk payload snapshots (0.16.0)

Version 0.16.0 adds a separate archive for compressed native chunk NBT. Run `/ncs storage snapshot` while standing in a loaded Overworld chunk to capture that chunk on the server thread. Minecraft's `ChunkSerializer` produces the NBT payload; the mod writes it outside the vanilla region directory under:

```
<world-save>/no-cubes-sky/planet-chunks/<planet-uuid>/<chunk-x>_<chunk-z>.ncp
```

Each archive has a versioned binary envelope containing universe/planet/logical-chunk identity, original Minecraft chunk coordinates, capture time, payload length and SHA-256. Writes use a unique temporary file, force the file contents, and atomically replace the destination where the filesystem supports atomic moves. `/ncs storage verify` checks the full file and checksum.

This is an **archive snapshot**, not a replacement chunk provider. It does not intercept normal chunk saves, load the archived payload back into Minecraft, remap live chunks or merge archive data into vanilla region files. POI data and entity-region storage are separate from the serialized chunk NBT and are not captured. Take snapshots manually, one loaded chunk at a time.


## Write-ahead journal and snapshot recovery (0.17.0)

Snapshot writes now use a per-logical-chunk write-ahead record under:

```
<world-save>/no-cubes-sky/planet-chunks/.snapshot-journal/<planet-uuid>/<chunk-x>_<chunk-z>.txn
```

The record includes the universe/planet/chunk identity, source chunk coordinates, capture timestamp, payload length and expected SHA-256, plus its own checksum. The journal record is atomically replaced and forced to disk **before** the NBT archive is written. The mod then saves and re-reads the archive, updates the persistent chunk manifest, and calls the Overworld PersistentStateManager save method.

Use `/ncs storage recover` while standing in the affected chunk to replay that transaction safely. Recovery refuses to change the manifest unless the archive exists and every recorded metadata field and checksum matches. Registration is idempotent, so repeating recovery is safe. The latest record is retained after success as a replay marker and is replaced by the next snapshot for that same logical chunk.

This protects the snapshot-file/manifest handoff against interrupted writes, but it is not a general world rollback system. It does not capture POI or entity-region files, restore archived NBT into live chunks, or automatically scan and replay every journal when a server starts.
