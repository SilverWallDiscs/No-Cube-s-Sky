# ADR-0013: Stable planet chunk identity and atomic live-slot mapping

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

The floating-origin work can prepare entity movement, but Minecraft chunk coordinates are local implementation coordinates. Reusing those coordinates for another planet without a stable identity would alias terrain from different planets. A chunk mapping must also reject two logical chunks claiming the same live Minecraft slot and must not let a stale unload callback release a slot that has since been reassigned.

## Decision

- Identify a logical chunk by the tuple `(universe UUID, planet UUID, logical chunk X, logical chunk Z)`.
- Represent a temporary active Minecraft location separately as a `PlanetChunkSlot`.
- Maintain a bijection between logical addresses and active local slots in a synchronized `PlanetChunkMappingIndex`.
- Make bind operations idempotent but reject conflicting address/slot assignments.
- Require unload operations to provide the expected slot, preventing stale unload callbacks from releasing a reassigned slot.
- Validate complete replacement maps before changing either direction of the index; successful replacement increments a monotonic revision exactly once.
- Keep the index as a pure-Java coordination layer. It is not yet a disk-backed chunk store and does not rewrite vanilla region files.

## Consequences

- Two planets may refer to the same logical chunk coordinates without sharing identity.
- Active local chunk slots cannot be double-booked through this index.
- A complete mapping can be prepared and validated before a future world transition.
- The implementation does not yet persist chunk NBT, block entities, POI data, lighting, heightmaps, entities in unloaded chunks or vanilla region files.
- Physical chunk remapping remains disabled until a storage backend and recovery protocol are implemented and tested.

## Alternatives considered

- **Use Minecraft chunk coordinates as the planet identity:** rejected because different planets would alias.
- **Use a single forward map only:** rejected because it cannot efficiently or safely detect local-slot collisions.
- **Mutate the mapping while validating a replacement:** rejected because a late collision could leave a partially changed index.
- **Rewrite vanilla region files now:** rejected because chunk serialization includes more than block states and needs crash-safe journaling and migration tests.
