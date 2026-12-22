# ADR-0038: Minecraft-native detached chunk NBT validation

- Status: Accepted
- Version: 0.39.0

## Context

The 0.38.0 recovery preview validates NBT structure with a bounded JDK parser, then confirms that source, prepared and rollback artifacts match a durable transaction. That parser is deliberately independent of Minecraft's own NBT object model.

## Decision

Add a second parser pass using Minecraft 1.20.1's native `NbtIo.readCompressed(InputStream)`.

- Run the existing bounded parser first, preserving the 128 MiB decompressed limit and maximum nesting/collection constraints.
- Decode the detached compressed bytes through NbtIo on the existing bounded storage worker.
- Verify native root-field types, coordinates, DataVersion, Status, sections and block_entities against the requested address, expected version and bounded-parser counts.
- Perform the native decode for source, prepared and transaction-bound backup payloads in recovery preview.
- Keep restore preflight and arming behavior unchanged.
- Do not create a ProtoChunk, invoke ChunkSerializer.deserialize, access PointOfInterestStorage, update a journal, mutate a chunk or write vanilla region data.

## Consequences

- Recovery preview now proves that Minecraft's NBT parser accepts each detached payload, in addition to the existing archive/provenance checks.
- This is not full chunk deserialization or an application test; registry resolution, POI, entities, ticks, lighting and live-world effects remain future work.


## Test runtime

The Gradle JUnit test runtime includes Loom's mapped Minecraft compile classpath. This allows automated tests to execute the same native NBT reader used by the recovery worker instead of failing with a missing Minecraft class.
