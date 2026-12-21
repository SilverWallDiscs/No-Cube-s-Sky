# ADR-0006: Link the persistent primary-planet seed to native world generation

- Status: Implemented; pure-Java migration rules covered by unit tests; in-game persistence validation pending
- Date: 2026-12-21
- Version introduced: 0.7.0

## Context

Version 0.6.0 persisted a deterministic Planet.seed, but the native PeriodicPlanetBiomeSource and SquarePlanetChunkGenerator still used the seed stored in the world preset codec. The two values could differ. That meant the catalogue's seed did not necessarily describe the terrain already being generated.

Changing the generator's seed after chunks existed would create visible discontinuities between saved chunks and newly generated chunks. Existing worlds therefore require a migration that identifies the seed already in use rather than inventing a replacement.

## Decision

Treat the active native generator's configured seed as the primary planet's current generation seed:

- SquarePlanetChunkGenerator.getPlanetSeed() exposes the exact seed used by its PeriodicPlanetBiomeSource.
- New Universe catalogues store that exact seed in primaryPlanet().seed().
- UniverseSavedData uses PersistentState data version 2 and universe schema version 2.
- Version-1 catalogues migrate their primary planet seed to the currently configured generator seed, preserving universe and planet UUIDs. The migration rule is isolated in the pure-Java `UniverseMigration` class so version compatibility can be unit-tested without putting Minecraft's NBT classes on the test compile classpath.
- Version-2 catalogues are not silently rewritten if the generator seed disagrees. The mod logs a warning and /ncs worldgen plus /ncs universe planet expose the mismatch.

When running a world without the native square-planet generator, the catalogue retains the deterministic fallback derived from the world seed.

## Consequences

- The primary planet's saved seed now describes the actual terrain/biome sampler configuration.
- The migration does not alter the generator seed or rewrite generated chunks, avoiding an automatic terrain seam on upgrade from 0.6.0.
- The current world preset still contains one configured prototype seed. Per-save/per-planet seed allocation and dynamic generator switching are not implemented yet.
- The catalogue can now serve as a stable data contract for future planet selection and storage.
- Unit tests cover data-version/schema decisions, seed migration, stable identity preservation and mismatch handling.
- Manual tests must still confirm the real NBT serialization path, migration, save/reload stability, fresh chunk generation and dedicated-server behavior.