# ADR-0036: Read-only restore recovery classification

- Status: Accepted
- Version: 0.37.0

## Context

The durable restore transaction journal can survive a restart in PLANNED, READY_TO_APPLY, APPLYING or ROLLBACK_REQUIRED, as well as terminal states. A future apply implementation must not guess whether it is safe to resume an interrupted operation.

## Decision

Add a read-only classifier for the current logical planet chunk.

- Read and validate the transaction journal and map its durable state to a recovery classification.
- Treat PLANNED as not started, READY_TO_APPLY as authorized but not applied, APPLYING as ambiguous and requiring manual inspection, and ROLLBACK_REQUIRED as a pending rollback decision.
- Report COMMITTED and ROLLED_BACK as terminal states, and report a missing journal distinctly.
- Run the disk read on the existing bounded storage worker and cancel pending work during server shutdown.
- Expose `/ncs storage restore-recovery-preview`.

## Consequences

- Operators can identify the durable restore state after a restart without changing it.
- The preview is journal-only. It does not validate source/prepared/backup artifacts, inspect the live chunk, resume APPLYING, execute rollback, or write world data.
- Actual crash recovery remains a later phase and must add artifact validation plus explicit, tested recovery operations before changing world data.
