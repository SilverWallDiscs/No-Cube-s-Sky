# ADR-0034: End-to-end chunk restore preflight

- Status: Accepted
- Version: 0.35.0

## Context

Version 0.34.0 captures an immutable rollback image associated with a durable PLANNED transaction. Before a future apply operation can change a live chunk, the source snapshot, DataFixer-prepared payload, transaction journal and rollback image must be validated as one coherent set.

## Decision

Add a read-only preflight that validates all chunk-NBT inputs together.

- Require a durable transaction in PLANNED state.
- Verify the source journal/payload identity, SHA-256 and source DataVersion against the plan.
- Verify the prepared .ncr identity, source provenance, prepared SHA-256, source/target DataVersions, coordinates and bounded NBT structure against the plan.
- Load the rollback .nbk using the exact transaction UUID, verify the envelope checksum and payload SHA-256, then validate its chunk coordinates and DataVersion.
- Return compact metadata only: no prepared or backup NBT bytes are retained in the command result.
- Expose /ncs storage restore-preflight using the existing bounded storage worker and mutual-exclusion rules.
- Preserve the PLANNED transaction and all source/prepared/backup files. Do not deserialize the NBT into a live chunk.

## Consequences

- The next implementation step has a reusable, end-to-end integrity gate before any world mutation.
- A successful result proves only that chunk-NBT input artifacts are mutually consistent. POI and entity-region data are still separate and are not covered.
- ChunkSerializer deserialization, live chunk replacement, rollback execution and crash recovery of interrupted applies remain future work.
