# ADR-0021: Bounded streaming snapshot recovery pipeline

- **Status:** Accepted
- **Date:** 2026-12-21
- **Related release:** 0.22.0
- **Supersedes:** materialized startup recovery record lists from ADR-0020

## Context

Release 0.21.0 moved journal scanning and payload verification off the server thread, but the scan still returned a complete list of valid records and issues. For large archives, that kept memory use proportional to the total number of journals and required a second cursor copy.

## Decision

The journal exposes scanStreaming(ScanListener), which emits each validated snapshot record or scan issue directly to its caller without accumulating a complete collection. The previous scan() API remains as a sorted collecting adapter for compatibility and unit tests.

Startup recovery uses the streaming API inside the existing single-thread daemon I/O worker. For each valid journal record, the worker verifies the corresponding payload before publishing a compact success/failure event to a fixed-capacity ArrayBlockingQueue. Scan issues are published to the same queue. The queue capacity is 32; when the server is busy and the queue fills, the worker blocks, creating back-pressure rather than allocating an unbounded result list.

The server tick drains at most eight events per tick. It is the only thread that mutates the logical manifest and saves the PersistentStateManager. Shutdown clears buffered outcomes, interrupts the worker and leaves durable journals untouched for replay on the next startup.

## Consequences

- Pending recovery outcomes are bounded to 32 queue entries, independent of the total journal count.
- Disk scanning and payload reads/checksums remain sequential on one worker.
- The server thread has a deterministic upper bound of eight manifest outcomes per tick.
- The legacy scan API preserves sorted results for other callers.
- Directory providers may internally buffer directory entries; this ADR bounds application-level recovery records/events, not provider internals.
- Live chunk restoration, POI/entity-region snapshots, vanilla region remapping and manual TPS/memory testing remain out of scope.
