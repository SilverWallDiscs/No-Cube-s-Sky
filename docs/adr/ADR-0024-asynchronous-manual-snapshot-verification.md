# ADR-0024: Asynchronous manual snapshot verification

- Status: Accepted
- Version: 0.25.0

## Context

Automatic startup recovery and snapshot commits use the dedicated storage I/O worker, but the manual `/ncs storage verify` command still opened the journal and payload and recalculated SHA-256 synchronously on the server thread. Large archives could therefore stall command handling and server ticks.

## Decision

Queue manual verification on the same single-thread storage worker used by snapshot commits. The worker reads the write-ahead journal, opens the compressed payload, verifies its internal checksum and compares identity, source coordinates, timestamp, byte length and digest with the journal. It returns only compact metadata. The server thread reads the completed Future without waiting, checks the live manifest and reports the result to the player or log.

Only one manual snapshot disk operation may be pending at a time. Verification is blocked while startup recovery is active and pending work is cancelled on shutdown. Verification is read-only and never repairs the manifest.

## Consequences

- Manual verification no longer performs archive filesystem reads or SHA-256 calculations on the server thread.
- A missing or mismatched journal/payload pair is rejected explicitly.
- The verification result does not retain the compressed NBT buffer.
- Snapshot capture serialization and manifest interaction remain server-thread operations.
