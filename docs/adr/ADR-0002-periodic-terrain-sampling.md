# ADR-0002: Periodic terrain sampling prototype

- Status: Accepted for the Phase 2 prototype
- Date: 2026-12-21

## Context

The first edge-wrapping prototype moved player coordinates but retained vanilla terrain. Crossing a boundary could therefore connect unrelated columns, such as grass on one side and an ocean on the other.

## Decision

Use a deterministic periodic value-noise sampler with a square lattice that wraps on both axes. Generate a bounded 256x256 demonstration surface in the Overworld so the sampler can be inspected in-game before the project is committed to a fully registered ChunkGenerator.

The materializer writes one chunk per server tick. Its current terrain profile uses stone, dirt, grass, sand and a single sea level. The seed is derived from the Overworld seed and a fixed mod salt.

## Consequences

- Samples at opposite mathematical edges are identical.
- The first and last block columns are tested for small height differences.
- The same terrain can be regenerated deterministically from the same seed and bounds.
- The prototype uses ordinary saved blocks and does not yet persist a planet identity.
- It is not a registered Minecraft ChunkGenerator or BiomeSource.
- Generated blocks are not automatically removed when the temporary test session ends.
- The design must later be integrated with planet identity, region storage, proper chunk generation and biome selection.
