# ADR-0025: Read-only streaming snapshot archive audit

- Status: Accepted
- Version: 0.26.0

## Context

Snapshots have durable write-ahead journals and compressed payload files. Recovery can reconcile valid pairs, and manual verification checks one active chunk at a time, but administrators have no read-only way to inspect the integrity of the complete archive or detect payload files without corresponding journal records.

## Decision

Add a streaming archive auditor that:
1. Streams validated journal records and checks each matching compressed payload against identity, coordinates, timestamp, byte count and SHA-256.
2. Streams planet payload directories to identify orphan payload files, malformed paths, leftover temporary files and symbolic links without following them.
3. Returns aggregate counters only; it does not retain an archive-wide record list or mutate files.

Expose the auditor through /ncs storage audit. It runs on the existing dedicated storage I/O worker, is mutually exclusive with manual snapshot commits/verifications, is blocked during startup recovery and is cancelled at server shutdown.

## Consequences

- Operators can inspect archive health across all planets in the active universe.
- Large archives are traversed with directory streams and bounded per-file working memory.
- The operation is read-only and safe to run before any future repair/cleanup tooling.
- The command reports orphaned and inconsistent records but does not repair or delete them.
