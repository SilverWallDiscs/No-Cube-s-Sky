# ADR-0016: Write-ahead journal for planet chunk snapshots

- Status: Accepted
- Date: 2026-12-21
- Release: 0.17.0

## Context

The snapshot archive and the Overworld PersistentState manifest are two separate files. A crash between writing the chunk payload and persisting its logical identity can leave a valid archive that is not represented in the manifest. A failure during the archive write must also never cause the manifest to claim that a payload exists.

## Decision

Add one fixed-length journal record for each logical universe/planet/chunk address. The record contains the source Minecraft coordinates, capture timestamp, compressed payload length and expected SHA-256. The record itself has a checksum and is written through a temporary file, forced to disk and atomically replaced where supported.

The snapshot transaction is ordered as follows:

1. Capture the already-loaded chunk on the server thread.
2. Write and force the journal intent.
3. Atomically save the compressed NBT payload.
4. Read the payload back and compare its identity, timestamp, size and SHA-256 with the journal.
5. Register the logical chunk in the Overworld manifest.
6. Call the Overworld `PersistentStateManager.save()` method.

The latest journal record is retained per logical chunk after success. `/ncs storage recover` reads the record for the player's current chunk, verifies the saved archive against it, then idempotently registers the chunk and saves the manifest again. Corrupt, missing or mismatched payloads stop recovery before the manifest is changed.

## Consequences

- An interrupted write leaves a verifiable intent that can be replayed manually for that logical chunk.
- Re-running recovery is safe because manifest registration is idempotent.
- New snapshots replace the record for that same logical chunk; records for other chunks remain independent.
- The journal and NBT archive remain separate from vanilla region files.
- This is not full multi-file crash recovery: POI, entity-region data, live chunk restoration, startup-wide journal replay and remapping are still out of scope.
