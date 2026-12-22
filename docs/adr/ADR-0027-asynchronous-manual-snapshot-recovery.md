# ADR-0027: Asynchronous manual snapshot recovery verification

- Status: Accepted
- Version: 0.28.0

## Context

The manual `/ncs storage recover` command previously read the write-ahead journal, loaded the compressed payload and calculated/compared SHA-256 on the Minecraft server thread. Large payloads could therefore stall the tick loop even though commit, verification and archive audit already used the dedicated storage worker.

## Decision

Introduce a filesystem-only `PlanetChunkSnapshotRecoveryVerifier` that:
1. Reads the journal record for the requested logical chunk.
2. Returns an empty optional when no journal record exists.
3. Verifies the corresponding payload identity, metadata, compressed size and SHA-256 when a record is present.
4. Returns only compact verification metadata; it never exposes or retains compressed NBT in its result.

The command submits this operation to the existing single-thread storage worker. The server thread polls the Future at end-of-tick and updates/saves `PlanetChunkManifestSavedData` only after verification succeeds. Missing journals and verification failures do not update the manifest. The operation is mutually exclusive with other snapshot disk tasks, blocked during startup recovery and cancelled on shutdown.

## Consequences

- Manual recovery no longer performs journal/payload reads or hashing on the server thread.
- PersistentState mutation remains on the Minecraft server thread.
- Missing, invalid and verified snapshots have distinct outcomes.
- The operation still only repairs manifest identity; live chunk NBT restoration remains a separate future feature.
