# ADR-0037: Revalidate restore artifacts during recovery preview

- Status: Accepted
- Version: 0.38.0

## Context

Version 0.37.0 classifies a durable restore transaction from its journal only. That identifies the recorded state but does not establish whether the source snapshot, prepared NBT and transaction-bound rollback backup still exist and remain consistent.

## Decision

Extend recovery preview to revalidate the three persisted chunk-NBT artifacts for non-terminal transactions.

- Reuse the existing end-to-end artifact preflight for PLANNED, READY_TO_APPLY, APPLYING and ROLLBACK_REQUIRED.
- Preserve the PLANNED-only rule for the normal restore preflight and authorization command.
- Verify source and prepared provenance, transaction identity, hashes, NBT coordinates, DataVersions and backup envelope/checksum.
- Re-read the transaction journal after the artifact checks and reject the result if its durable record changed during inspection.
- Report verified/rejected/not-checked separately from the durable-state classification.
- Do not mutate the journal, source, prepared payload, backup, live chunk or vanilla region files.

## Consequences

- The recovery preview can distinguish a transaction whose recorded state is known but whose persisted artifacts are missing/corrupt.
- A successful artifact check is not permission to resume APPLYING or execute rollback; those states still require explicit recovery design and manual checks.
- POI, entity-region storage and actual chunk deserialization/application remain future work.
