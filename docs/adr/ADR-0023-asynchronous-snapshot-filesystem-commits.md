# ADR-0023: Asynchronous snapshot filesystem commits

- Status: Accepted
- Version: 0.24.0

## Context

Snapshot capture currently serializes a live Minecraft chunk into a detached compressed NBT byte array. The previous implementation then wrote the journal and payload, reopened the payload, verified it, and saved the manifest in the same command call on the server thread. Filesystem latency could therefore stall command handling and server ticks.

## Decision

Keep live chunk serialization on the server thread, then submit the detached payload and immutable journal record to a dedicated single-thread I/O executor. The worker writes the write-ahead journal first, atomically stores the payload and reads it back for integrity/metadata verification. Only after successful completion does the server thread register the chunk in the persistent manifest and save it.

Allow only one pending commit at a time to avoid buffering multiple large chunk payloads. Reject another snapshot request until the current commit is collected. On server shutdown cancel pending work and stop the worker; do not delete the journal, because startup recovery must reconcile an interrupted transaction.

## Consequences

- Journal/payload filesystem latency is removed from the snapshot command's server-thread path.
- Minecraft chunk serialization and persistent manifest mutation remain thread-confined to the server thread.
- A failed or interrupted transaction may leave a retained intent; recovery verifies the payload before registering it.
- Automatic capture on chunk unload and live chunk restoration remain separate future work.
