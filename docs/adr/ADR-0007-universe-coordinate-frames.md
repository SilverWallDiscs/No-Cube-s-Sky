# ADR-0007: Separate universe and planet-local coordinate frames

- Status: Implemented in code; in-game persistence and coordinate validation pending
- Date: 2026-12-21
- Version introduced: 0.8.0

## Context

The universe catalogue has stable body identities and deterministic planet seeds, but it still needs explicit coordinate frames before distant systems can be represented without using enormous Minecraft block positions.

## Decision

- `UniversePosition` stores logical galaxy/system positions in light-years (ly), supports vector composition and distance calculations, and is not convertible to `BlockPos` implicitly.
- `Universe.Orbit.semiMajorAxis` is measured in astronomical units (AU). The orbit's phase and inclination resolve an AU offset, converted to light-years when computing a planet or moon's logical universe position.
- `Galaxy.position` is relative to the universe frame; `StarSystem.position` is relative to its parent galaxy; the primary star is the local origin of its system.
- `PlanetLocalPosition` stores canonical surface X/Z in `[0, planetSize)` and keeps Y as the ordinary vertical block coordinate.
- `PlanetCoordinateMapper` converts Minecraft world X/Z using floor-mod periodic wrapping. It can map a canonical local point to the nearest periodic Minecraft-space copy around a reference position.
- The surface address grid uses 256-block sectors and 64-block regions. Addresses are computed from canonical local coordinates; this does not yet create or persist chunk storage per region.
- PersistentState and universe schema versions advance to 3. Version-1/2 catalogues preserve their identities and seeds; absent galaxy/system positions default to the origin.

## Consequences

- Astronomical distances never need to be represented as huge Minecraft block coordinates.
- The current one-galaxy/one-system prototype can be inspected with `/ncs universe catalog` and `/ncs universe coordinates`.
- This release defines the coordinate contract but does not implement multiple generated planets, travel, discovery, or per-planet chunk storage.
- Manual save/reload and dedicated-server tests must validate the NBT fields and command output.