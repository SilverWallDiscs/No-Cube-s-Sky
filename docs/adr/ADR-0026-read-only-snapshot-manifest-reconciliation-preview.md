# ADR-0026: Read-only snapshot manifest reconciliation preview

- Status: Accepted
- Version: 0.27.0

## Context

The snapshot archive now has a write-ahead journal, recovery, single-snapshot verification and a full read-only archive audit. Operators still cannot compare the persistent logical chunk manifest with all verified snapshot pairs without running recovery, which changes the manifest.

## Decision

Add an asynchronous, read-only reconciliation preview that:
1. Captures the immutable manifest value and revision on the server thread.
2. Streams journal records on the dedicated storage I/O worker and verifies each payload's identity, metadata and SHA-256.
3. Counts verified pairs already represented by the manifest, verified pairs missing from the manifest, and manifest entries without a verified payload.
4. Excludes invalid or missing payloads from addition candidates and reports journal issues separately.
5. Returns aggregate counters and at most five sample addresses per discrepancy category.
6. Never changes the manifest, journal or payload archive.

The command is exposed as `/ncs storage reconcile-preview`. Snapshot disk operations and direct manifest changes are mutually exclusive while the preview is in flight; shutdown cancels the pending future.

## Consequences

- Operators can inspect a potential manifest reconciliation before deciding to run the existing per-chunk recovery command.
- The archive scan remains streaming; the worker does not retain all journal records or compressed payloads.
- A manifest entry without a verified snapshot is informational and is not automatically treated as safe to remove.
- Future write/repair work must remain a separate, explicitly gated operation.
