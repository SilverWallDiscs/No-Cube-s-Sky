# ADR-0009: Coordinate transforms and floating-origin planning

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

The universe model stores logical positions in light-years, while Minecraft needs bounded local coordinates for chunks, collision, camera and entities. Converting astronomical distances directly into integer block positions would exceed practical world bounds and precision constraints.

## Decision

- Keep `UniversePosition` as the logical light-year coordinate type.
- Use `LocalSpacePosition` as a continuous three-dimensional local frame measured in block units and supporting fractional values.
- Convert with an axis-aligned affine `CoordinateTransform` storing the universe coordinate at the local origin, the local coordinate of that origin, and a positive scale.
- Use a prototype scale of 1,000,000,000,000 local blocks per light-year (approximately 15.8 million blocks per AU).
- Ask `OriginManager` to plan a frame shift when any local axis exceeds 16,384 blocks.
- Align shifts to a 1,024-block grid to keep the post-shift reference coordinate bounded and reduce arbitrary coordinate drift.
- Preserve logical position by changing the local-origin offset with the exact same translation that a future server integration applies to world-space objects.
- Keep the manager pure Java and side-effect free with respect to Minecraft. The command exposes previews only until a transactional world/network integration exists.

## Consequences

- Large universal distances remain double-precision logical values and do not become giant `BlockPos` coordinates.
- Mathematical transforms and rebasing can be tested without loading Minecraft.
- The current preview does not make the live world move. A future implementation must translate every relevant entity/object, preserve velocity and player state, account for chunk/block storage, and synchronize a single authoritative frame change to all clients.
- Recentring is a 3D mathematical translation in this prototype; the live-world adapter must validate vertical build-height and chunk-coordinate constraints before applying it.

## Alternatives considered

- **Use one light-year as one block:** rejected because an astronomical unit would be too small and solar systems would collapse into a few blocks.
- **Store astronomical positions in `BlockPos`:** rejected because the integer world coordinates are bounded and are not the universe data model.
- **Move players only:** rejected because it would separate the player from nearby entities, projectiles, passengers, ships and world state.
- **Shift world coordinates immediately from a debug command:** rejected because partial movement could corrupt the world or desynchronize clients.
