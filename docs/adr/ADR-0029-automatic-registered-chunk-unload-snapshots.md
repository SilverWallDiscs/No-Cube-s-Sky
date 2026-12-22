# ADR-0029: Automatically snapshot registered chunks during unload

- Status: Accepted
- Version: 0.30.0

## Context

The project can already serialize a live chunk to compressed vanilla NBT and commit it through a write-ahead journal and a verified payload store. Until this increment, capture was manual only. The runtime lifecycle index now observes real unload callbacks, providing a safe point at which Fabric documents the WorldChunk as still present in the server world.

## Decision

On ServerChunkEvents.CHUNK_UNLOAD, capture only chunks whose logical address is already present in the persistent planet-chunk manifest.

- Serialize the callback's WorldChunk directly on the server thread; do not request or reload it by coordinates.
- Submit only detached compressed bytes and their immutable journal record to the existing snapshot I/O worker.
- Bound the worker to one active task and one queued task, with a two-address reservation set that also suppresses duplicate in-flight captures.
- Skip automatic capture while startup recovery or another manual disk operation is active.
- If the queue is full or capture fails, log the condition and leave vanilla chunk saving untouched.
- Expose `/ncs storage auto-capture` for scope and queue diagnostics.

## Consequences

- A manually registered chunk is automatically refreshed in the No Cube's Sky snapshot archive when it unloads.
- New/unregistered chunks are not automatically enrolled; `/ncs storage register` or `/ncs storage snapshot` is required first.
- NBT serialization/compression still consumes server-thread time during unload; only journal/payload filesystem I/O is asynchronous.
- This does not deserialize snapshots into live chunks, remap physical slots, or independently preserve POI/entity-region data.
- Queue saturation may skip an archive refresh, but never disables or replaces Minecraft's vanilla chunk save path.
