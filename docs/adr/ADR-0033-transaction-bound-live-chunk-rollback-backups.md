# ADR-0033: Transaction-bound live chunk rollback backups

- Status: Accepted
- Version: 0.34.0

## Context

Version 0.33.0 creates a durable PLANNED restore transaction tied to exact source and prepared payload digests. Applying prepared NBT to a live chunk must not begin until the current live state can be recovered independently if the process stops or the apply fails.

## Decision

Introduce an immutable rollback backup for each restore transaction.

- Serialize only the already-loaded destination chunk on the Minecraft server thread using the existing native chunk serializer. Do not request a chunk load.
- Perform source/prepared provenance checks, backup envelope writes and backup reads on the bounded snapshot storage worker.
- Require the transaction to exist in PLANNED state and bind the backup to its exact transaction UUID.
- Require live chunk NBT coordinates to match the logical chunk and its DataVersion to match the transaction target DataVersion.
- Revalidate the current source .txn/.ncp and prepared .ncr against the transaction before creating the backup.
- Store the backup as an immutable .nbk beneath .restore-backups, including universe/planet/chunk identity, transaction UUID, DataVersion, timestamp, payload digest and an envelope checksum.
- Reject duplicate backup creation for the same transaction; never replace a prior rollback image.
- Expose /ncs storage restore-backup and /ncs storage restore-backup-status.
- Keep the transaction PLANNED. This increment does not apply prepared NBT or mutate the live world.

## Consequences

- A later apply phase can require a verified transaction-specific rollback image before entering APPLYING.
- Backups can be independently reloaded and integrity-checked after a restart.
- The chunk application algorithm, rollback application, POI/entity persistence and startup recovery of interrupted restores remain future work.
