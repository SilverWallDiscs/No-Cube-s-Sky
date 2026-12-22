# ADR-0028: Connect the runtime chunk mapping index to Fabric chunk lifecycle events

- Status: Accepted
- Version: 0.29.0

## Context

The project already has a thread-safe bijective index between stable logical chunk identities and temporary Minecraft slots, but it was only exercised by unit tests. No production lifecycle event populated or released those mappings.

## Decision

Add a Minecraft-independent `PlanetChunkLifecycleIndex` adapter and connect it to Fabric `ServerChunkEvents.CHUNK_LOAD` and `CHUNK_UNLOAD` in the Overworld when the native square-planet generator is active.

- Loading a chunk binds its current logical identity to its current Minecraft slot.
- Unloading removes the binding only if the callback still names the expected slot.
- The runtime map is scoped to the live Overworld and cleared when the server stops.
- `/ncs storage mapping` exposes active count and revision for diagnostics.

Logical and physical coordinates remain identical in this prototype. No chunk is moved, serialized, restored or written by these event handlers.

## Consequences

- The existing mapping primitive now reflects real chunk residency and can be observed in-game.
- Stale unload callbacks and duplicate load/unload callbacks are safely handled.
- A later increment can introduce actual slot remapping only after separate persistence/rollback work and multiplayer validation.
- Automatic snapshot capture and restoration remain explicitly out of scope.
