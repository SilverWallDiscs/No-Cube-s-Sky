# ADR-0003: Periodic climate profiles

- Status: Accepted for the Phase 2 prototype
- Date: 2026-12-21

## Context

The terrain prototype generated one grassland-like land palette and oceans. Square edge wrapping requires both elevation and the broad surface classification to match across opposite edges.

## Decision

Add deterministic periodic temperature and moisture fields, sampled from wrapped value-noise lattices at independent scales. Combine those fields with periodic elevation to select one of six material profiles: ocean, grassland, desert, tundra, highlands and wetland.

Use profile-specific surface and subsurface blocks in the existing bounded Overworld materializer. Add a player command to inspect the current profile and climate values.

## Consequences

- Climate values and selected profiles repeat exactly at mathematical opposite edges.
- The terrain materializer visibly distinguishes multiple surface types.
- Profiles are not registered Minecraft Biome instances and this change does not implement a native BiomeSource.
- The materializer remains a bounded test tool rather than a registered ChunkGenerator.
- Profile thresholds and palettes are prototype values and can be tuned after visual testing.
