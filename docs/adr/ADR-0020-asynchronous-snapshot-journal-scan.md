# ADR-0020: Asynchronous snapshot journal scanning

- **Status:** Accepted
- **Date:** 2026-12-21
- **Related release:** 0.21.0
- **Supersedes:** the synchronous journal-enumeration portion of ADR-0019

## Context

Release 0.20.0 moved archived payload reads and SHA-256 verification to a dedicated single-thread worker. The initial `.snapshot-journal` traversal still ran in `SERVER_STARTED`, where it enumerated planet directories, parsed filenames, opened every journal, and validated its checksum. Large journal sets could therefore still delay server startup.

## Decision

The recovery session now submits `PlanetChunkSnapshotJournal.scan()` as the first task on the same dedicated single-thread daemon executor. Journal traversal and validation run sequentially on that worker. The server tick polls the scan future and collects the immutable `ScanResult` only after completion; it never waits for the scan.

After the scan result is collected, the server thread logs and counts individual scan issues, creates the deterministic recovery cursor, and schedules payload verification on the same executor. Payload verification remains limited to one in-flight record. Only the server thread registers verified chunk addresses in the manifest and performs the final PersistentStateManager save.

Shutdown cancels both the scan future and any pending verification before shutting down the executor. Journal files are retained so any interrupted scan or verification is naturally retried next startup.

## Consequences

- Directory enumeration, journal file reads, metadata parsing and journal checksum calculations no longer run in the server-start callback or server tick.
- One worker serializes scanning and payload verification, so scan and payload work cannot overlap or accumulate an unbounded queue.
- Minecraft world access, warning aggregation, manifest mutation and persistence remain on the server thread.
- Scan result records are immutable copies; progress exposes whether journal scanning has completed or is still in flight.
- The scan still materializes its valid records in memory; streaming very large journals and applying a configurable memory budget remain future work.
- Live chunk restore, POI/entity-region capture, vanilla region remapping and in-game TPS measurements remain out of scope.
