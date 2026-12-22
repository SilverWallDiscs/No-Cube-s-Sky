# Changelog

## [0.39.0] - 2026-12-22

### Added
- Added a detached Minecraft-native NBT validation pass using `NbtIo.readCompressed(InputStream)` for the source, prepared and rollback chunk payloads during recovery preview.
- Runs the existing bounded parser first (128 MiB decompressed payload limit and bounded nesting) before invoking the native decoder.
- Verifies native-decoded chunk coordinates, DataVersion, Status, sections and block_entities against transaction metadata and the bounded parser result.
- Reports `minecraft-native-nbt=verified` and the count of three decoded artifacts in recovery preview.
- Added tests for valid native decoding, coordinate/DataVersion mismatch, invalid Gzip and end-to-end decoding of all three transaction artifacts.
- Added Loom's mapped Minecraft compile classpath to the JUnit runtime so automated tests can execute the native NBT decoder.

### Safety
- Native NBT decoding runs on detached byte arrays in the storage worker. It does not create a ProtoChunk, call ChunkSerializer.deserialize, access POI storage, alter the journal or mutate live chunks.
- Successful NBT decoding is not authorization to resume APPLYING or execute rollback.

## [0.38.0] - 2026-12-22

### Added
- Extended `/ncs storage restore-recovery-preview` to revalidate the original snapshot, DataFixer-prepared payload, durable transaction and transaction-bound rollback backup for every non-terminal restore state.
- Reports `artifact-status=verified/rejected/not-checked`; verified results include source, prepared and backup SHA-256 digests.
- Re-reads the durable transaction after artifact inspection and rejects results if the UUID, state or metadata changed during validation.

### Changed
- Recovery preflight now accepts PLANNED, READY_TO_APPLY, APPLYING and ROLLBACK_REQUIRED, while the original restore preflight and arming operation remain restricted to PLANNED.
- Terminal transactions do not revalidate artifacts that are no longer needed for recovery.

### Safety
- The recovery preview remains read-only. Missing or corrupt artifacts are reported as rejected without changing journal, payloads, backups or live chunks.
- APPLYING remains an ambiguous state requiring manual inspection; verified artifacts do not automatically authorize resume or rollback.

## [0.37.0] - 2026-12-22

### Added
- Added a read-only restore recovery classifier and `/ncs storage restore-recovery-preview` for the current logical planet chunk.
- Classifies PLANNED, READY_TO_APPLY, APPLYING, ROLLBACK_REQUIRED and terminal states with explicit next-step guidance.
- Keeps recovery preview on the bounded storage worker, with mutual exclusion and cancellation during server shutdown.
- Added tests for every classification, missing/corrupt journals and preservation of journal bytes during inspection.

### Safety
- The preview reads only the durable transaction journal. It does not claim source/prepared/backup artifacts were revalidated, resume an interrupted apply, execute rollback or mutate the world.

## [0.36.0] - 2026-12-22

### Added
- Added a durable READY_TO_APPLY transaction state as an explicit authorization gate after full restore preflight.
- Added PlanetChunkRestoreArmer and /ncs storage restore-arm to revalidate source, prepared payload, transaction journal and rollback backup before the state transition.
- Added a strict transition path PLANNED → READY_TO_APPLY → APPLYING, retaining the existing commit and rollback branches.
- The command reports the transaction UUID and source/prepared/backup hashes after successful authorization.

### Changed
- Direct PLANNED → APPLYING transitions are now rejected so a future application cannot bypass the complete integrity gate.
- Existing state numeric codes are preserved; READY_TO_APPLY uses a new code.

### Safety
- Authorization is durable metadata only. It does not deserialize prepared NBT, mutate live chunks or write vanilla region data.
- POI and entity-region data remain outside the current restoration pipeline.


## [0.35.0] - 2026-12-22

### Added
- Added an end-to-end read-only restore preflight that validates the source snapshot, prepared NBT, durable PLANNED transaction and transaction-bound rollback backup together.
- Added /ncs storage restore-preflight; filesystem reads, envelope checks, provenance checks and NBT inspection run on the dedicated storage worker.
- Reports compact source/prepared/backup sizes, SHA-256 hashes, DataVersions, section counts and block-entity counts without returning or applying NBT.

### Safety
- Restore preflight refuses missing/corrupt/stale artifacts, foreign transaction identities and non-PLANNED states.
- This verifies chunk-NBT inputs only. POI and entity-region data remain outside this preflight and no live chunk or vanilla region is modified.


## [0.34.0] - 2026-12-22

### Added
- Transaction-bound live chunk rollback backups, stored separately under .restore-backups.
- /ncs storage restore-backup captures the currently loaded chunk on the server thread and persists its validated NBT asynchronously.
- /ncs storage restore-backup-status reloads and verifies backup identity, DataVersion, payload SHA-256 and envelope checksum.
- Immutable backup files keyed by universe, planet, chunk and restore transaction UUID.

### Changed
- Restore backup capture now revalidates the durable plan, source snapshot and prepared artifact before writing.
- Restore backup capture remains read-only with respect to the live world and keeps the transaction in PLANNED.

### Safety
- No live chunk application, vanilla region write, POI/entity restore or transaction-state advancement is performed in 0.34.0.


## [0.33.0] - 2026-12-22

### Added
- Added a durable per-chunk restore transaction journal with UUID, logical identity, DataVersions, source/prepared SHA-256 values and a record checksum.
- Journal updates use a forced temporary file and atomic replacement; malformed records and unsafe symbolic-link paths are rejected.
- Added a strict state machine: PLANNED → APPLYING → COMMITTED or ROLLBACK_REQUIRED → ROLLED_BACK, with expected-state and transaction-ID checks.
- Added restore planning that revalidates the current source journal/payload against the prepared snapshot's source provenance, DataVersions, NBT coordinates and structure before writing a PLANNED transaction.
- Added `/ncs storage restore-plan` and `/ncs storage restore-plan-status`, both using the dedicated storage worker.
- Prevented duplicate plans while a prior transaction for the same chunk is non-terminal; terminal plans may be superseded by a new transaction.
- Added tests for plan provenance, stale source snapshots, coordinate mismatch, duplicate plans, valid and invalid state transitions, stale IDs, checksum corruption and truncation.

### Notes
- Version 0.33.0 creates and reads PLANNED records only. It does not transition to APPLYING, write chunk/region data, restore POI/entities or execute rollback.
- Manual in-game persistence, restart, duplicate-plan and non-mutation checks remain required before closing the phase.

## [0.32.0] - 2026-12-22

### Added
- Added `/ncs storage prepare-restore` to prepare a verified snapshot for the current Minecraft chunk data version.
- Revalidates journal/payload metadata, SHA-256, bounded NBT structure and source coordinates before migration.
- Runs Minecraft's `DataFixTypes.CHUNK` DataFixer from the source snapshot DataVersion to the current server save DataVersion on the dedicated storage worker.
- Rejects future-version snapshots instead of attempting a downgrade.
- Validates the migrated NBT's original chunk coordinates, required fields and target DataVersion before staging.
- Stores the migrated copy in a separate versioned `.prepared-snapshots` archive with source digest, target/source DataVersions, payload digest and atomic replacement.
- Leaves the source `.ncp` payload and `.txn` journal unchanged; no live chunk or vanilla region file is mutated.
- Added tests for prepared-store round trips, provenance, replacement isolation, source archive preservation, checksum corruption, universe ownership and downgrade rejection.

### Notes
- This creates a DataFixer-normalized staging copy only. It does not deserialize the copy into a live chunk or apply block entities, POI, entities, ticks, heightmaps or lighting.
- Manual in-game responsiveness, file immutability and prepared-file checks remain required before closing the phase.

## [0.31.0] - 2026-12-22

### Added
- Added /ncs storage restore-preview, an asynchronous, read-only preflight for a snapshot at the player's current logical chunk address.
- The preflight validates the journal/payload identity, source coordinates, timestamp, compressed size and SHA-256 before parsing NBT.
- Parses compressed vanilla chunk NBT with a bounded JDK-only reader on the storage worker (128 MiB, 64 nesting levels, and at most 1,000,000 entries per collection).
- Validates embedded xPos/zPos against journal source coordinates and checks DataVersion, Status and the lowercase `sections` field used by vanilla chunk NBT.
- Reports section and block-entity counts plus payload size and digest; returns compact metadata only and never constructs or applies a live Minecraft Chunk.
- Keeps restore preview mutually exclusive with other snapshot disk operations and cancels it during server shutdown.
- Added tests for valid NBT, coordinate mismatch, missing required fields, invalid gzip data and journal/payload mismatch.

### Notes
- This is an inspection step only. It does not invoke ChunkSerializer.deserialize or DataFixer and does not load archived NBT into the live world.
- POI and entity-region data remain separate from the chunk NBT payload and are not restored by this command.
- Manual in-game responsiveness and non-mutation checks remain required before closing the phase.

## [0.30.0] - 2026-12-22

### Added
- Automatically capture a compressed vanilla chunk-NBT snapshot when a registered primary-planet chunk unloads from the native Square Planet Overworld.
- Added direct WorldChunk capture for the Fabric unload callback, avoiding a second chunk lookup after unload begins.
- Kept Minecraft NBT serialization on the server thread and moved write-ahead journal/payload commits to the dedicated I/O worker.
- Added a bounded single-worker executor and a two-snapshot reservation limit to cap retained payload memory and prevent duplicate in-flight snapshots for one logical chunk.
- Added `/ncs storage auto-capture` to report capture scope, manifest registration count, queue occupancy, serialization thread and restore status.
- Automatic capture is skipped during startup recovery or another manual disk operation; queue overflow is logged and leaves vanilla chunk saving untouched.
- Added unit tests for duplicate reservations, bounded capacity, release/retry and distinct logical planet identities.

### Notes
- Automatic capture is deliberately limited to chunks already registered in the persistent manifest. Use `/ncs storage register` or `/ncs storage snapshot` to enroll a chunk.
- This release does not restore archived NBT into live chunks and does not persist POI or entity-region data independently.
- NBT serialization/compression still runs on the server thread; in-game TPS and unload behavior must be validated before closing the phase.

## [0.29.0] - 2026-12-22

### Added
- Connected the runtime planet chunk mapping index to Fabric `ServerChunkEvents.CHUNK_LOAD` and `CHUNK_UNLOAD` for the Overworld using the native square-planet generator.
- Added `PlanetChunkLifecycleIndex`, a Minecraft-independent lifecycle adapter around the bidirectional logical-address/temporary-slot index.
- Runtime bindings are created when chunks load and removed only when the unload callback still matches the expected slot; repeated callbacks are idempotent.
- Added `/ncs storage mapping` to report active mapping count, revision and current non-remapping/non-persistent status.
- Runtime mapping state is scoped to the active Overworld and cleared when the server stops.
- Added tests for lifecycle load/unload, idempotency, reused slots, collision handling and immutable snapshots.

### Notes
- The current prototype maps logical chunk coordinates to identical Minecraft slots for the single primary planet.
- This increment observes residency only; it does not capture snapshots on unload, restore NBT, persist block entities/POI/entities or physically remap chunks.
- Manual in-game lifecycle checks remain required before closing this phase.

## [0.28.0] - 2026-12-22

### Changed
- `/ncs storage recover` now queues journal and payload verification on the dedicated snapshot storage worker instead of reading and hashing files on the server thread.
- The storage worker returns only compact verification metadata; compressed NBT is not retained in the pending command result.
- The command reports immediately that recovery is queued, and the server-thread tick handler applies the verified chunk address to the persistent manifest and saves it only after successful verification.
- A missing journal is reported as a non-error result and leaves the manifest untouched.
- Manual recovery is blocked while startup recovery is active and remains mutually exclusive with snapshot commits, verification, archive audits and manifest previews.
- Pending manual recovery is cancelled during server shutdown.

### Tests
- Added unit tests for valid recovery pairs, missing journals, missing payloads, corrupt payloads and journal/payload mismatches.

### Notes
- Recovery reconciles manifest identity only. It does not load archived NBT into a live Minecraft chunk.
- Manual in-game performance and persistence checks remain required before closing this phase.

## [0.27.0] - 2026-12-21

### Added
- Added `/ncs storage reconcile-preview`, an asynchronous read-only comparison between the persistent chunk manifest and verified snapshot journal/payload pairs.
- Classifies verified snapshots already represented in the manifest, verified snapshots missing from the manifest, and manifest entries without a verified snapshot.
- Corrupt, missing or metadata-mismatched payloads are excluded from addition candidates and counted separately.
- Streams journal records on the existing dedicated storage worker and retains only manifest match bookkeeping plus up to five sample addresses per discrepancy category.
- Reports the captured manifest revision and explicitly states that no changes were applied.
- Snapshot commit, verification, audit, recovery and direct manifest register/unregister operations are mutually exclusive with the preview; the pending Future is cancelled during shutdown.
- Added tests for consistent manifests, missing-manifest candidates, entries without verified snapshots, corrupt payloads, bounded samples and malformed journal entries.

### Notes
- This is a preview only. It does not register or unregister chunks, repair journal records, delete payload files or restore NBT into live chunks.
- Manual in-game checks remain required before this phase can be closed.

## [0.26.0] - 2026-12-21

### Added
- Added `/ncs storage audit`, a read-only asynchronous audit of all snapshot journals and payload files belonging to the active universe.
- The audit streams journal records and validates each linked payload without building a full in-memory inventory.
- Reports valid journal/payload pairs, invalid or missing payloads, journal issues, orphan payload files, malformed paths, unsafe symbolic links, temporary files and unreadable planet directories.
- Runs on the dedicated storage worker and returns only a compact summary to the server thread.
- Audit operations are mutually exclusive with manual snapshot commits and verification, blocked during startup recovery and cancelled during server shutdown.
- Added unit tests for valid pairs, corrupt/missing/orphan payloads, malformed paths, temporary files and symbolic links.

### Notes
- The audit is strictly read-only: it does not repair, move or delete archive files, and does not modify the persistent chunk manifest.
- Manual in-game responsiveness and non-mutation checks remain required.


## [0.25.0] - 2026-12-21

### Changed
- `/ncs storage verify` now queues journal and payload verification on the dedicated storage I/O worker instead of reading and hashing the archive on the server thread.
- Verification now requires a matching write-ahead journal record and checks payload identity, source chunk coordinates, timestamp, compressed size and SHA-256.
- The worker returns only compact verification metadata; the compressed NBT buffer is not retained in the pending command result.
- The server thread reports the final result and manifest registration state after the Future completes.
- Snapshot commit and verification operations share one worker and are mutually exclusive; verification is unavailable while startup recovery is active.
- Pending verification is cancelled during server shutdown.

### Tests
- Added tests for matching journal/payload verification, missing journals and inconsistent replacement snapshots.

### Notes
- Verification is read-only and does not change the manifest. Live chunk serialization remains server-thread-only.


## [0.24.0] - 2026-12-21

### Added
- Added a dedicated single-thread snapshot commit worker for the filesystem transaction.
- `/ncs storage snapshot` now serializes the loaded chunk on the server thread, then queues write-ahead journal creation, atomic payload storage and disk read-back verification off-thread.
- Manifest registration and PersistentState saving occur on the server thread only after the worker confirms the persisted payload.
- A single in-flight commit is enforced; repeated requests are rejected while one is pending.
- Pending writes are cancelled during server shutdown, while retained journal records allow startup recovery to reconcile interrupted writes.
- Added unit tests for successful commits, mismatched payload rejection and consistent replacement of existing snapshots.

### Notes
- Chunk serialization still runs on the server thread because it accesses live Minecraft world state. The worker handles only detached byte arrays and filesystem I/O.
- Manual in-game latency, interruption and TPS checks remain required.


## [0.23.0] - 2026-12-21

### Added
- Added `/ncs storage recovery` to inspect live automatic snapshot-recovery progress from an in-game player or server console.
- The status output reports discovered, processed, reconciled, already-consistent and rejected records, worker activity, bounded queue occupancy/capacity, and the per-tick application limit.
- The status command is read-only and does not access or mutate world storage.

### Notes
- Recovery status is available only while the startup recovery session remains active. Once complete, the command reports that no recovery is currently running.
- Manual in-game stress, restart and TPS measurements remain required before closing the recovery phase.

All notable changes to No Cube's Sky are documented here.

## [0.22.0] - 2026-12-21

### Added
- Added a streaming journal scan API that emits one validated record or scan issue at a time instead of retaining the complete recovery set.
- Kept the existing sorted scan result API as a compatibility collector for current callers and unit tests.
- Combined journal scanning and payload verification in the same sequential disk worker.
- Added a bounded 32-event outcome queue; the worker applies back-pressure when the server tick thread is behind.
- Limited server-thread manifest application to eight completed outcomes per tick, with one final PersistentStateManager save.
- Added queue/progress diagnostics and CI guards for streaming, bounded buffering and per-tick application.
- Added tests for streamed record/issue counts, corrupted journal isolation and interruption propagation.

### Notes
- Recovery memory for pending outcomes is independent of the total number of journals, excluding filesystem-provider directory iteration buffers. Manual in-game load, shutdown and TPS tests remain pending.
- Snapshots are still metadata-verified only; no live chunk NBT restoration or vanilla region replacement is performed.

## [0.21.0] - 2026-12-21

### Added
- Moved complete snapshot-journal directory enumeration, filename/identity parsing and journal checksum validation onto the existing dedicated single-thread recovery worker.
- Kept journal scan results immutable and collected them only after the future completes; scan issues are logged and counted on the server thread.
- Added explicit journal-scan completion/in-flight state to recovery progress and startup/final log messages.
- Kept payload verification sequential on the same worker, with at most one verification in flight, while manifest updates and the final save remain on the server thread.
- Extended CI source guards to ensure journal scanning is submitted to the I/O worker and the server only collects a completed scan.

### Notes
- The server startup callback now schedules the scan instead of enumerating journal files itself. Recovery metadata application remains server-thread-only; snapshots are still not restored into live chunks and vanilla region files are not replaced.
- In-game responsiveness, shutdown/retry and TPS measurements remain pending manual validation.

## [0.20.0] - 2026-12-21

### Added
- Moved archived chunk payload reads and SHA-256 verification to a dedicated single-thread daemon I/O worker.
- Kept all logical manifest mutations and the final PersistentStateManager save on the Minecraft server tick thread.
- Limited recovery to one in-flight payload verification so disk work cannot accumulate without bound.
- Added orderly cancellation of the pending verification and worker shutdown during SERVER_STOPPING; retained journal records are retried on the next startup.
- Extracted journal-to-payload validation into a Minecraft-independent verifier with tests for matching payloads, digest mismatch, timestamp mismatch and source-coordinate mismatch.
- Extended CI to assert the asynchronous recovery worker, lifecycle cancellation and packaged verifier.

### Notes
- Journal enumeration still occurs during server start. Payload reads and checksum calculation are asynchronous; recovery still reconciles metadata only and does not restore NBT into live chunks or replace vanilla region files.


## [0.19.0] - 2026-12-21

### Added
- Changed startup snapshot recovery to a server-tick-driven session that verifies at most one archived payload per tick.
- Added a bounded, immutable-input recovery batch cursor with deterministic ordering, no skipped or repeated entries, and explicit batch-size validation.
- Added incremental recovery progress counters and a final summary that reports processed, reconciled, already-consistent and rejected journals.
- Kept journal discovery at server start but moved payload loading, checksum comparison and manifest registration across server ticks.
- Added unit tests for batch bounds, ordering, empty input, invalid batch sizes, and immutable batch contents.
- Extended packaged-JAR CI checks for incremental recovery and the server tick integration.

### Notes
- The journal tree is still enumerated once after server start; payload verification and manifest reconciliation are now incremental. The archive remains an external verified snapshot and is not restored into active chunks or vanilla region files.


## [0.18.0] - 2026-12-21

### Added
- Added safe startup enumeration of every per-planet journal directory and logical chunk record.
- Added canonical UUID/coordinate path validation, no-follow filesystem traversal, per-record checksum validation and isolated scan issues so one damaged file does not block valid journals.
- Added automatic server-start recovery that validates each retained journal against its archived compressed chunk payload before reconciling the persistent logical chunk manifest.
- Batched manifest persistence into one Overworld PersistentStateManager save after all verified records have been processed.
- Added recovery summary logging and per-record warnings while allowing the server to continue when an individual journal or payload is invalid.
- Added unit tests for deterministic multi-planet scanning, corrupt-record isolation and empty/malformed journal directories.

### Notes
- Startup recovery repairs only the logical chunk manifest from payloads that match their journal. It does not deserialize snapshots into live chunks, replace vanilla region files, or capture POI/entity-region data.


## [0.17.0] - 2026-12-21

### Added
- Added a per-logical-chunk write-ahead journal containing universe/planet/chunk identity, source coordinates, capture timestamp, payload length and expected SHA-256.
- Added a checksummed, fixed-length journal envelope with atomic replacement and forced file writes before replacing a snapshot archive.
- Updated snapshot transactions to validate the saved archive against the journal, register the logical chunk, and synchronously save the Overworld PersistentStateManager.
- Added `/ncs storage recover` to verify and replay the current chunk's journal intent, idempotently restoring missing manifest registration.
- Retained the latest journal record per logical chunk so the manifest can be reconciled again after a later interrupted save.
- Added automated tests for journal round trips, identity isolation, replacement, checksum corruption, truncation, ownership and metadata validation.
- Extended CI packaged-JAR verification for the journal and its record type.

### Notes
- Recovery reconciles only the snapshot archive and logical chunk manifest for the current chunk. It does not restore NBT into the live world, capture POI/entity-region files, or automatically scan all journals at server startup.

## [0.16.1] - 2026-12-21

### Fixed
- Registered `/ncs storage snapshot` and `/ncs storage verify` in the active Brigadier command tree; the archive and serializer existed but these subcommands were not exposed.
- Connected `snapshot` to capture the player's already-loaded Overworld chunk, archive its compressed native NBT, and register the logical identity only after the archive write succeeds.
- Connected `verify` to load the archive for the player's current universe/planet/chunk address and report its validated SHA-256, payload size, capture time and manifest status.
- Added actionable command errors for non-player use, unsupported dimensions, unloaded chunks, missing snapshots and invalid archive files.

### Notes
- This backward-compatible patch repairs command registration and wiring. It does not restore archived NBT into the live world or replace vanilla chunk saving.

## [0.16.0] - 2026-12-21

### Added
- Added a versioned disk archive for compressed native chunk-NBT snapshots, keyed by universe UUID, planet UUID and logical chunk X/Z.
- Added server-thread capture of already-loaded Overworld chunks through Minecraft's ChunkSerializer without requesting new chunk loads.
- Added SHA-256 payload validation, strict identity/length/version checks and rejection of truncated or trailing data.
- Added temporary-file writes, file force and atomic replacement where supported to protect existing snapshots from partial writes.
- Added /ncs storage snapshot to archive the current loaded chunk and register its logical identity in the persistent manifest after a successful write.
- Added /ncs storage verify to read the current chunk archive and verify its identity and checksum.
- Added automated tests for round trips, identity isolation, overwrite behavior, checksum corruption, truncation, argument bounds and deletion.
- Extended CI packaged-JAR verification for the payload store, storage receipt and server-world capture adapter.

### Notes
- This is a manually requested archive snapshot, not a live chunk storage backend. It does not replace normal region saves or reload archived chunk data into Minecraft. POI and separately stored entity-region data remain excluded; automatic chunk lifecycle integration, crash-recovery journaling and live remapping are pending.


## [0.15.0] - 2026-12-21

### Added
- Added an immutable, universe-scoped logical planet-chunk manifest with monotonic revision tracking.
- Added Overworld PersistentState NBT storage for registered planet/chunk identities.
- Added strict load validation for manifest data version, UUIDs, duplicate entries and universe ownership.
- Added /ncs storage, /ncs storage register and /ncs storage unregister to inspect and manage the current primary-planet chunk identity.
- Added unit tests for immutability, idempotent registration, per-planet isolation, removal, universe validation and revision behavior.
- Extended CI packaged-JAR verification for the persistent manifest model and SavedData adapter.

### Notes
- The manifest stores logical chunk ownership metadata only. It does not serialize chunk payloads, rewrite vanilla region files, or persist temporary Minecraft chunk slots. Chunk NBT, block entities, POI, lighting, heightmaps, unloaded entities, crash recovery and physical remapping remain pending in Fase 4.


## [0.14.0] - 2026-12-21

### Added
- Added stable logical chunk addresses scoped by universe UUID, planet UUID and logical chunk X/Z.
- Added a separate temporary Minecraft chunk-slot value so local coordinates are not used as planet identity.
- Added a thread-safe bijective mapping index with collision rejection, idempotent binds and revision tracking.
- Added stale-unload protection that only releases a mapping when the expected slot still matches.
- Added prevalidated atomic full-map replacement; invalid replacements leave the prior index and revision unchanged.
- Added unit tests for identity isolation, slot collisions, stale unloads, atomic replacement and immutable snapshots.
- Extended CI verification for the packaged chunk identity and mapping classes.

### Notes
- The mapping index is an in-memory coordination layer, not a disk-backed chunk store. Vanilla region files, chunk NBT, block entities, POI, lighting, heightmaps, unloaded entities, crash recovery and live world remapping remain pending in Fase 4.


## [0.13.0] - 2026-12-21

### Added
- Added a server-thread-only capture adapter for entities currently registered in the active Overworld ServerWorld.
- Captured live entity positions, rotation, velocity, ground/fall state, fall-flying and player-flight flags, sprinting state and vehicle/passenger identities.
- Added mounted-graph validation against the live ServerWorld entity set.
- Added `/ncs origin capture` to report participant counts and prepare a rebase preflight when the reference player exceeds the configured threshold.
- Kept the capture and preflight read-only; no world, entity, chunk, block or client state is changed.
- Extended CI packaged-JAR verification for the server-world capture adapter.

### Notes
- The capture covers entities currently registered in the Overworld only. Unloaded chunk entities, block entities, chunk/block remapping, transaction application/rollback and client synchronization remain pending in Fase 4.

## [0.12.0] - 2026-12-21

### Added
- Added immutable participant snapshots for future floating-origin transactions, including position, rotation, velocity, ground/fall state, flight flags, sprinting state and vehicle/passenger identities.
- Added validated rebase-batch planning that translates all captured participant positions while preserving every other captured state field.
- Added complete, reciprocal and acyclic vehicle/passenger graph validation.
- Added pre-commit validation that rejects changed origin frames, participant identities, participant state and mounted relationships.
- Added unit tests for translated snapshots, state preservation, deterministic ordering, incomplete mount graphs and stale-transaction rejection.
- Extended CI packaged-JAR verification for the rebase coordinator, batch plan and participant snapshot classes.

### Notes
- This increment prepares and validates a future transaction; it does not move live Minecraft chunks, blocks, entities, players or clients.
- Server-thread entity capture/application, chunk and block storage remapping, rollback, client synchronization and in-game multiplayer verification remain pending in Fase 4.

## [0.11.0] - 2026-12-21

### Added
- Added Overworld-persisted floating-origin frame state scoped to the universe UUID.
- Added persistent preview telemetry for player, preview timestamp, reference coordinates, planned shift and post-shift local position.
- Added maximum local-axis offset and round-trip precision error measurements.
- Updated `/ncs origin` to report the saved frame and accumulated telemetry.
- Updated `/ncs origin preview` to record each diagnostic preview and its precision metrics.
- Added unit tests for telemetry accumulation, recenter-plan association, invalid values and precision measurement.
- Extended CI packaged-JAR verification for `OriginTelemetry` and `FloatingOriginSavedData`.

### Notes
- Saved frame data is a logical coordinate contract; preview telemetry does not apply a physical rebase.
- Live chunk/block translation, entity movement, rotation/velocity/flying-state preservation and client synchronization remain pending in Fase 4.

## [0.10.0] - 2026-12-21

### Added
- Added continuous local-space coordinates with fractional block precision.
- Added bidirectional transforms between universe light-year positions and local block-space positions.
- Added a default scale of 1,000,000,000,000 local blocks per light-year.
- Added a pure-Java OriginManager with a 16,384-block per-axis threshold and 1,024-block alignment grid.
- Added immutable recenter plans that translate the local frame while preserving the reference position's logical universe coordinates.
- Added `/ncs origin` and `/ncs origin preview` diagnostics.
- Added tests for long-distance coordinate round trips, AU-to-local scale, recenter threshold, aligned translations, logical-position preservation and stale-plan rejection.
- Extended CI packaged-JAR checks for the coordinate transform and origin manager.

### Notes
- The recenter preview is mathematical only. It does not move Minecraft blocks, chunks, entities, players or network clients.
- Live server-side recentering, entity-state preservation, client synchronization and multiplayer validation remain future work in Fase 4.

## [0.9.0] - 2026-12-21

### Added
- Added per-player, per-universe exploration progress stored independently from the universe catalogue.
- Added automatic first-contact discovery for the active square planet and first-visit records for registered surface regions.
- Added stable region resolution from canonical planet sector/region addresses.
- Added `/ncs universe discoveries` to report each player's discovered celestial bodies and explored-region progress.
- Added tests for immutable discovery records, first-visit timestamps, idempotent revisits and region lookup.
- Extended CI packaging verification for the exploration model and persistent-state classes.

### Notes
- Tracking is server-authoritative and only active in the Overworld with the native square-planet generator.
- The current prototype still contains one planet with 16 registered regions; in-game persistence and multiplayer checks remain pending.

## [0.8.0] - 2026-12-21

### Added
- Added persisted galaxy and star-system logical positions measured in light-years.
- Added explicit AU orbital offsets and conversion of planet/moon positions into the universe light-year coordinate frame.
- Added planet-local coordinate mapping with periodic X/Z wrapping and vertical Y preservation.
- Added deterministic sector/region addressing for a 256-block sector grid subdivided into 64-block regions.
- Added `/ncs universe coordinates` to inspect Minecraft-to-planet coordinates, surface address and logical universe position.
- Added `/ncs universe catalog` to list the persisted universe hierarchy.
- Added unit tests for light-year/astronomical-unit conversions, coordinate wrapping, negative world coordinates, nearest periodic copies, grid addresses and schema migration.

### Changed
- Increased universe schema and PersistentState data versions to 3. Version-1/2 catalogues migrate while preserving stable identities and the saved worldgen seed; absent legacy positions default to the origin.
- Replaced the ambiguous normalized orbital unit with astronomical units (AU).

### Notes
- The prototype still contains one galaxy/system/planet. Discovery state, multiple-planet generation, orbital simulation and per-planet region chunk storage remain future work.
- In-game save/reload and dedicated-server persistence checks are still pending.


## [0.7.1] - 2026-12-21

### Fixed
- Fixed `compileTestJava` failing because the unit-test source set does not expose Minecraft's `net.minecraft.nbt` package.
- Extracted the data-version/schema migration rules into the Minecraft-independent `UniverseMigration` class so the migration path is unit-testable without an NBT test dependency.

### Added
- Added pure-Java tests for version-1 seed migration, UUID preservation, schema migration, mismatch preservation and unsupported data-version rejection.


## [0.7.0] - 2026-12-21

### Added
- Linked the primary planet's persisted generation seed to the active native SquarePlanetChunkGenerator / PeriodicPlanetBiomeSource seed.
- Added seed-consistency diagnostics to `/ncs worldgen` and `/ncs universe planet`.
- Added PersistentState data-version 1 → 2 and universe schema-version 1 → 2 migration.

### Changed
- The primary planet's stored seed now reflects the exact seed currently used by the native terrain/biome sampler.
- Existing generated chunks are not rewritten by the migration; the generator configuration remains the source of the terrain seed.

### Notes
- The world preset still uses a configured prototype seed shared by worlds using that preset; independent seed assignment for multiple planets remains future work.
- In-game save/reload and dedicated-server persistence tests are still pending.



## [0.6.0] - 2026-12-21

### Added
- Added an immutable logical universe hierarchy: Universe, Galaxy, StarSystem, Star, Planet, Moon, Orbit, Sector and Region.
- Added deterministic UUID identities and world-seed-derived prototype planet/moon seeds.
- Added Overworld-backed PersistentState NBT storage for one universe catalogue per save.
- Added `/ncs universe` and `/ncs universe planet` inspection commands.
- Added unit tests for deterministic identities, hierarchy relationships, immutable collections and model validation.

### Notes
- The catalogue is a persistent data-model prototype and is not yet connected to the 0.5.0 fixed-seed world preset or chunk generator.
- In-game save/reload and dedicated-server persistence checks are still pending.


## [0.5.0] - 2026-12-21

### Added
- Registered the native no-cubes-sky:periodic_planet BiomeSource and no-cubes-sky:square_planet ChunkGenerator codecs for Minecraft 1.20.1.
- Added the No Cube's Sky: Square Planet world preset, visible in the world creation screen.
- Generated chunks now receive the periodic height field and six-profile surface palette directly from Minecraft's chunk-generation pipeline.
- Added /ncs worldgen to report whether the current world is using the native square-planet generator.

### Notes
- The preset uses a 256-block horizontal period, a fixed prototype seed and the standard Overworld vertical range.
- Six existing vanilla biome registry entries are used as profile representatives; no new custom Biome definitions are registered yet.
- Caves are disabled; full planet streaming, per-planet persistence and automatic boundary teleportation remain future work.
- Phase 2 remains open until the new preset and dedicated-server behavior are validated in-game.


## [0.4.1] - 2026-12-21

### Fixed
- Corrected an oversized hexadecimal seed literal in the periodic biome sampler unit tests so the test suite compiles on Java 17.

## [0.4.0] - 2026-12-21

### Added
- Periodic temperature and moisture fields for procedural square planets.
- Six deterministic terrain profiles: ocean, grassland, desert, tundra, highlands and wetland.
- Profile-specific surface and subsurface block palettes.
- `/ncs planet biome` to inspect the current profile, relative height, temperature and moisture.
- Unit tests for climate seam equality, deterministic profile selection, climate range and profile diversity.

### Changed
- The 256x256 terrain materializer now selects surface blocks from the periodic biome profile at each column.
- CI verifies that the terrain-profile sampler and profile enum are packaged in the JAR.

## [0.3.0] - 2026-12-21

### Added
- Deterministic periodic multi-octave terrain-height sampler for square planets.
- In-world 256x256 terrain materializer in the Overworld, processed one chunk per server tick.
- Grassland, stone, sand and ocean columns driven by the same periodic height function.
- `/ncs planet generate` and terrain-generation progress in `/ncs planet status`.
- Unit tests for opposite-edge sample equality, seam continuity, determinism and height bounds.

### Changed
- Reduced the temporary boundary-test surface from 512x512 to 256x256 to keep the world-generation prototype bounded.
- CI verifies that the periodic sampler and terrain materializer are included in the packaged JAR.

## [0.2.0] - 2026-12-21

### Added
- Experimental 512x512 square-planet test session, centered on the player.
- Server-side north/south and east/west edge wrapping, including diagonal corners.
- `/ncs planet test`, `edge`, `status` and `exit` commands.
- Unit tests for boundaries, all four edges, corners, repeated wrapping and invalid coordinates.

### Changed
- CI now reads the MAJOR.MINOR.PATCH version from `gradle.properties` instead of hardcoding an artifact version.

## [0.1.0] - 2026-12-21

### Added
- Initial Fabric mod project for Minecraft 1.20.1 and Java 17.
- Separate common, client and dedicated-server entrypoints.
- `/ncs info` command for installation and version smoke tests.
- Strict MAJOR.MINOR.PATCH version parser and unit tests.
- Gradle build bootstrap and GitHub Actions build workflow.
