# ADR-0031: DataFixer-backed prepared chunk snapshots

- Status: Accepted
- Version: 0.32.0

## Context

The 0.31.0 restore preflight verifies archived vanilla chunk NBT but does not normalize it for the running Minecraft data version. Applying an old or malformed chunk directly to a live world would be unsafe.

## Decision

Add a preparation step that reads and revalidates the journal/payload pair, parses bounded NBT, and invokes Minecraft's CHUNK DataFixer from the source DataVersion to the current server save DataVersion.

- Future-version snapshots are rejected; downgrade is not attempted.
- The source NBT is detached and copied before DataFixer is invoked.
- The migrated copy must retain source chunk coordinates, required vanilla fields and the requested target DataVersion.
- The prepared copy is written to a separate `.prepared-snapshots` tree, with a versioned binary envelope, source snapshot digest, target/source DataVersions, payload digest and atomic replacement.
- The original `.ncp` payload and `.txn` journal are not modified.
- DataFixer and filesystem work run on the existing dedicated snapshot worker. No live world, chunk, manifest or region-file object is accessed.
- `/ncs storage prepare-restore` is mutually exclusive with all other snapshot disk operations and is cancelled on server shutdown.

## Consequences

- Snapshots can be normalized to the current Minecraft DataVersion without risking the original archive.
- The prepared file is a staging artifact, not a live chunk restoration. POI, entity-region data, block entities, ticks, lighting and heightmaps still require a separate transactional restore design.
- In-game performance, source immutability and repeat-preparation behavior must be tested before closing the phase.