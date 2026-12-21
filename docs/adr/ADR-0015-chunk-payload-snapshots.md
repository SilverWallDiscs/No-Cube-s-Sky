# ADR-0015: Checksummed archive snapshots for planet chunk NBT

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

Version 0.15.0 persisted logical chunk ownership metadata but did not store terrain payloads. The first payload increment must preserve Minecraft's native chunk serialization and avoid rewriting vanilla region files before POI, entity-region data, lifecycle integration and recovery are designed.

## Decision

- Capture only an already-loaded Overworld WorldChunk on the authoritative server thread.
- Use Minecraft 1.20.1's public ChunkSerializer.serialize(ServerWorld, Chunk) and NbtIo.writeCompressed APIs.
- Store compressed chunk NBT in a separate archive beneath the world save root, keyed by universe UUID, planet UUID and logical chunk X/Z.
- Add a binary envelope with magic, format version, source Minecraft chunk coordinates, capture timestamp, payload length and SHA-256.
- Write to a unique temporary file, force file contents and atomically replace the target where supported; never write into vanilla region directories.
- Expose /ncs storage snapshot and /ncs storage verify as explicit manual operations. Register the logical chunk manifest entry only after its payload file has been committed.
- Keep the snapshot archive read/verify-only in this increment. Do not inject archived NBT into the live chunk provider or alter vanilla save behavior.

## Consequences

- Operators can create independently keyed, checksummed copies of loaded chunk NBT for later storage-backend work.
- The archive format rejects identity mismatch, unsupported versions, invalid lengths, truncation, trailing bytes and checksum corruption.
- The source chunk remains active and unchanged; vanilla region data remains authoritative.
- POI and separately stored entity-region records are not included by ChunkSerializer's chunk NBT output.
- Automatic chunk save/unload integration, archive restore, POI/entity-region support, multi-file transaction journal and live remapping remain future work.

## Alternatives considered

- **Write directly into vanilla region files:** rejected because doing so safely requires coordinated remapping of every chunk-owned and separately stored data structure.
- **Persist only block states:** rejected because it would discard native chunk NBT metadata such as sections, block entities, heightmaps, structures and tick data.
- **Capture arbitrary chunks by forcing a load:** rejected because a diagnostic snapshot command should not unexpectedly load distant chunks or alter server load state.
- **Write directly to the final file:** rejected because an interrupted write could destroy the last valid snapshot.
