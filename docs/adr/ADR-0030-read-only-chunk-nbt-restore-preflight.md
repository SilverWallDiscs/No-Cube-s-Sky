# ADR-0030: Read-only chunk NBT restore preflight

- Status: Accepted
- Version: 0.31.0

## Context

The snapshot archive now captures registered chunks during unload and validates the write-ahead journal/payload pair. A future restore must not feed arbitrary, mismatched or structurally incomplete NBT into live chunk state.

## Decision

Introduce a read-only preflight service that runs on the existing storage worker.

- Verify the journal and payload envelope, source coordinates, capture timestamp, payload length and SHA-256.
- Decompress NBT with a 128 MiB allocation budget using NbtTagSizeTracker.
- Validate embedded chunk coordinates against the journal source coordinates.
- Require DataVersion, Status and Sections fields; report optional block_entities count when present.
- Return compact metadata only. Never return the NBT tree to the server thread or deserialize it into a Chunk.
- Expose the operation as /ncs storage restore-preview, mutually exclusive with the other snapshot operations.

## Consequences

- Operators can inspect whether a snapshot is structurally plausible before a future restore pipeline is implemented.
- Invalid gzip, malformed NBT, mismatched coordinates and journal/payload discrepancies are rejected without changing archive files or world state.
- This is not a restoration mechanism; it does not call ChunkSerializer.deserialize, DataFixer, POI storage or entity-region storage.
- The current 1.20.1 NBT read path has a fixed decompressed-size cap; a later restore pipeline must separately define compatibility/migration and transactional application semantics.
