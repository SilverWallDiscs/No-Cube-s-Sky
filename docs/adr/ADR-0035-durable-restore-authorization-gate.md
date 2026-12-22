# ADR-0035: Durable authorization gate before chunk restore application

- Status: Accepted
- Version: 0.36.0

## Context

Version 0.35.0 can verify that the source snapshot, DataFixer-prepared payload, PLANNED transaction and transaction-bound rollback backup are mutually consistent. A later apply implementation must not enter APPLYING through a state transition that bypasses this complete validation.

## Decision

Add READY_TO_APPLY as a durable intermediate transaction state.

- Preserve all existing numeric state codes and assign a new code to READY_TO_APPLY.
- Tighten the state graph to PLANNED → READY_TO_APPLY → APPLYING → COMMITTED or ROLLBACK_REQUIRED → ROLLED_BACK.
- Reject direct PLANNED → APPLYING transitions.
- PlanetChunkRestoreArmer.arm runs the complete restore preflight and only then transitions the same transaction UUID from PLANNED to READY_TO_APPLY.
- Expose /ncs storage restore-arm through the bounded storage worker, with mutual exclusion and cancellation during server shutdown.
- Keep this phase metadata-only: do not deserialize NBT, mutate chunks, change POI/entities or write vanilla region files.

## Consequences

- The future apply command can require READY_TO_APPLY and revalidate the transaction UUID and backup before entering APPLYING.
- Missing, corrupt or stale artifacts keep the transaction in PLANNED.
- READY_TO_APPLY does not imply a restore was attempted or completed. Crash recovery and the actual apply/rollback operations remain future work.
