# ADR-0008: Per-player discovery and exploration

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

The persistent universe catalogue has stable UUIDs for planets, moons, sectors and regions, but there was no player-owned record of what had been found or visited. Discovery must not mutate the shared catalogue or leak one player's progress to another player.

## Decision

- Store exploration journals separately from the immutable universe catalogue.
- Scope each journal by both player UUID and universe UUID.
- Persist first-contact body IDs and first-visit region IDs with their original epoch-millisecond timestamps.
- Keep the Overworld `PersistentState` as the storage owner so dimensions share one journal.
- Let the logical server automatically record first contact with the active prototype planet and first visits to registered regions while a player is in the Overworld with `SquarePlanetChunkGenerator` active.
- Resolve regions through canonical planet-local coordinates and stable region UUIDs.
- Expose player progress through `/ncs universe discoveries`; do not expose administrative mutation commands.

## Consequences

- Repeated server ticks and revisits do not rewrite original discovery timestamps or dirty the data again.
- Multiplayer progress is isolated per player and per universe.
- The current prototype records one planet and its 16 registered regions; discovery of other bodies and dynamically created sectors will be connected when multi-planet generation exists.
- Manual save/reload, multiplayer and dedicated-server checks remain release validation tasks.

## Alternatives considered

- **Store discovery flags in the universe catalogue:** rejected because progress is player-specific and would make every player share the same discoveries.
- **Use a client-side journal:** rejected because the server must be authoritative and clients must not be able to forge discoveries.
- **Create one PersistentState per player:** rejected because Minecraft's persistent-state manager is world-scoped; a single saved state with explicit player/universe keys is simpler to manage and inspect.
