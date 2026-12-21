# ADR-0005: Persistent logical universe catalogue

- Status: Prototype implemented; in-game persistence validation pending
- Date: 2026-12-21
- Version introduced: 0.6.0

## Context

The 0.5.0 world generator introduced a native periodic biome source and chunk generator, but the project still lacked stable identities for universes, galaxies, systems and planets. Chunk coordinates alone cannot identify a planet once multiple bodies reuse one local Minecraft space.

## Decision

Introduce an immutable logical model with the following hierarchy:

- Universe contains galaxies.
- Galaxy contains star systems.
- StarSystem contains a primary star and planets.
- Planet contains moons, normalized orbital parameters, sectors and regions.
- Sector and Region provide logical surface-addressing identities independent of Minecraft BlockPos.

UUIDs are deterministically derived from the Minecraft save seed and each object's logical path. Universe, planet and moon prototype seeds are derived independently. Orbital parameters are stored in normalized project units and are not interpreted as Minecraft blocks or SI units.

Persist the catalogue as a Minecraft `PersistentState` owned by the Overworld's `PersistentStateManager`. This gives one catalogue per save instead of a separate catalogue for every dimension. The state has an explicit data version and schema version. The catalogue is created lazily on the first `/ncs universe` or `/ncs universe planet` command.

## Consequences

- The save now has a stable root identity and a prototype hierarchy to build later systems on.
- The model is immutable and validates its core fields and orbital bounds.
- The initial prototype contains one galaxy, one system, one star, one planet, one moon, one sector and one region.
- The persistent catalogue is not yet connected to the fixed-seed 0.5.0 BiomeSource/ChunkGenerator preset.
- Region storage, discovery state, multiple generated systems, catalogue editing, data migrations and universal/local coordinate transforms remain future work.
- Manual save/reload and dedicated-server testing are required before the persistence portion can be considered complete.
