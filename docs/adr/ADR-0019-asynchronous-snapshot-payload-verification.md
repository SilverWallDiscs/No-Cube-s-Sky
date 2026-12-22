# ADR-0019: Asynchronous snapshot payload verification

- **Status:** Accepted
- **Date:** 2026-12-21
- **Related release:** 0.20.0

## Context

Release 0.19.0 limited recovery to one archived chunk payload per server tick, but the payload file read and SHA-256 calculation still ran synchronously on the server thread. A single large payload could therefore still cause a tick spike.

## Decision

Each non-empty recovery session owns a single-thread daemon executor. The server tick schedules at most one journal-to-payload verification task and never waits for it. On a later tick, the server checks whether the task completed; only then does it consume the result and update the logical manifest on the server thread. A new task is submitted only after the previous task has been collected.

The verifier is isolated in a Minecraft-independent helper that reads the payload archive and checks its identity, source chunk coordinates, capture timestamp, payload length and SHA-256 against the journal record. The Overworld PersistentStateManager remains server-thread-only and is saved once after the final result is applied.

On SERVER_STOPPING, the active future is cancelled and the executor is shut down. Journals are not deleted or marked consumed, so an incomplete recovery is safely scanned again on the next server start.

## Consequences

- Large file reads and SHA-256 calculations no longer block the server tick thread.
- The recovery worker has a fixed concurrency of one, bounding concurrent disk and memory use.
- The server thread still performs initial journal enumeration and manifest mutation/save.
- A cancelled task may be interrupted while reading; the record remains available for retry because journal files are retained.
- Live chunk restore, POI/entity-region capture and vanilla region remapping remain out of scope.
- Dedicated-server shutdown, restart, and TPS tests remain required before closing the phase.
