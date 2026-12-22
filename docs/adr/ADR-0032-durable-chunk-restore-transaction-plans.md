# ADR-0032: Durable chunk restore transaction plans

- Status: Accepted
- Version: 0.33.0

## Context

Version 0.32.0 can produce a DataFixer-normalized prepared snapshot, but applying it to a live chunk needs a durable record of which source and prepared payload were approved. A restore must not proceed against a stale prepared file or an ambiguous transaction.

## Decision

Introduce a per-logical-chunk transaction journal and strict state machine.

- Each record binds the universe/planet/chunk address, transaction UUID, source and target DataVersions, prepared payload SHA-256, source snapshot SHA-256, timestamps and checksum.
- Journal records are written through a forced temporary file and atomic replacement where supported.
- The allowed state graph is PLANNED → APPLYING → COMMITTED or ROLLBACK_REQUIRED → ROLLED_BACK.
- Transitions require the expected current state and transaction UUID. A second plan is refused while a non-terminal record exists.
- Before creating PLANNED, the planner revalidates the current source `.txn`/`.ncp` and prepared `.ncr`: source digest, source DataVersion, prepared DataVersion, chunk coordinates and bounded NBT structure must match.
- `/ncs storage restore-plan` and `restore-plan-status` run filesystem work on the existing storage worker and are mutually exclusive with other snapshot operations.
- Version 0.33.0 only creates and reads PLANNED. It does not change live chunks, vanilla region files or advance the transaction state automatically.

## Consequences

- The next restore increment can require a durable plan tied to exact verified bytes before any world mutation.
- The state graph is testable independently, including crash-visible non-terminal states and invalid transitions.
- Actual backup capture, applying prepared NBT, rollback execution, POI/entity data and startup recovery of APPLYING transactions remain future work.