# ADR-0004: Native periodic square-planet world generation

- Status: Prototype implemented; in-game validation pending
- Date: 2026-12-21
- Version introduced: 0.5.0

## Context

The 0.2.0–0.4.1 prototypes handled edge wrapping, periodic elevation and climate sampling, then wrote a temporary floating surface into the Overworld. They did not participate in Minecraft's native chunk-generation or biome-selection pipelines.

## Decision

Register two native codecs:

- `no-cubes-sky:periodic_planet` — a `BiomeSource` driven by the periodic climate sampler.
- `no-cubes-sky:square_planet` — a `ChunkGenerator` that writes terrain directly into generated chunks.

Expose the generator through a selectable `No Cube's Sky: Square Planet` world preset. Keep Nether and End vanilla. Keep the standard Overworld vertical range (-64..319), use sea level 60 and default to a 256-block horizontal period.

The BiomeSource uses an ordered list of six existing vanilla biome registry entries to represent the profiles: ocean, plains, desert, snowy plains, windswept hills and swamp. The order must match `PlanetBiomeProfile.values()`. The prototype seed is stored in the preset data and is independent of the Minecraft world seed.

## Consequences

- New chunks in worlds created with the preset use our native chunk generator instead of vanilla noise-based terrain.
- Biome lookup and terrain palette are both determined by the periodic profile sampler.
- The prototype creates a flat square terrain pattern that repeats every configured period in X and Z.
- This does not yet define six new custom `Biome` instances or custom biome effects.
- Caves are disabled and planet-owned structures/resources are not yet generated.
- The world preset does not automatically teleport players at the period boundary; the older edge-wrapping test session remains separate.
- Per-planet identities, seed derivation from world data, persistence isolation, streaming and interplanetary travel remain future work.
- The Phase 2 prototype remains open until single-player and dedicated-server in-game tests pass.
