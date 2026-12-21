# ADR-0014: Persistent logical planet-chunk manifest

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

Version 0.14.0 introduced stable logical chunk addresses and an in-memory mapping between those addresses and temporary Minecraft chunk slots. That active mapping must not be persisted as though it were stable across a restart: the runtime slot is an allocation decision that must be reconstructed. The save does, however, need a durable inventory of which logical planet chunks have been registered.

## Decision

- Store a universe-scoped manifest of logical chunk addresses in the Overworld PersistentState manager.
- Persist universe UUID, planet UUID, logical chunk X/Z and a monotonic manifest revision.
- Keep temporary Minecraft chunk slots out of the persistent manifest; rebuild active mappings at runtime.
- Reject manifests with unsupported data versions, missing identities, negative revisions, or duplicate logical addresses.
- Expose /ncs storage, /ncs storage register and /ncs storage unregister for inspection and manual registration/removal of the current Overworld chunk for the primary planet.
- Keep the manifest metadata-only. Do not serialize or rewrite vanilla chunk payloads in this increment.

## Consequences

- Registered logical chunk ownership metadata survives normal world save/reload.
- Identical logical chunk coordinates remain distinct across planets.
- Runtime chunk-slot allocations are not carried across restarts.
- Chunk NBT, block entities, POI, lighting, heightmaps, entities in unloaded chunks, crash-safe payload writes and actual world remapping remain unimplemented.
- The manifest is an explicit inventory prerequisite, not a claim that planet-specific terrain is already stored independently.

## Alternatives considered

- Persist the active Minecraft slot map: rejected because slots are temporary and may be reassigned after restart.
- Write raw block states only: rejected because a Minecraft chunk contains other state that must be preserved together.
- Rewrite region files immediately: rejected until a complete payload format, write-ahead journal, checksums and recovery sequence exist.
