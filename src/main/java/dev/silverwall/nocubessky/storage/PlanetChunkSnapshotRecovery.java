package dev.silverwall.nocubessky.storage;

import dev.silverwall.nocubessky.NoCubesSky;
import dev.silverwall.nocubessky.universe.Universe;
import dev.silverwall.nocubessky.universe.UniverseSavedData;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.World;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Incremental reconciliation of durable chunk snapshot intents with their
 * verified payloads and the Overworld-persisted logical chunk manifest.
 *
 * <p>Journal discovery happens once after the server starts. Payload reads and
 * manifest reconciliation are then processed in bounded batches from the
 * server tick loop, preventing all snapshot payloads from being loaded in a
 * single startup callback.</p>
 *
 * <p>This recovery deliberately does not deserialize payloads into live chunks
 * or rewrite vanilla region files. It only repairs metadata whose archived
 * payload can be proven to match its retained journal record.</p>
 */
public final class PlanetChunkSnapshotRecovery {
    /** Maximum journal payloads verified during one server tick. */
    public static final int RECORDS_PER_SERVER_TICK = 1;

    private PlanetChunkSnapshotRecovery() {
    }

    public static RecoverySession begin(ServerWorld overworld) throws IOException {
        Objects.requireNonNull(overworld, "overworld");
        if (!World.OVERWORLD.equals(overworld.getRegistryKey())) {
            throw new IllegalArgumentException("Automatic snapshot recovery requires the Overworld.");
        }

        Path archiveRoot = overworld.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky")
                .resolve("planet-chunks");
        Path journalRoot = archiveRoot.resolve(".snapshot-journal");
        if (!Files.isDirectory(journalRoot, LinkOption.NOFOLLOW_LINKS)) {
            return RecoverySession.empty();
        }

        Universe universe = UniverseSavedData.get(overworld).universe();
        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(archiveRoot, universe.id());
        PlanetChunkSnapshotJournal.ScanResult scan = journal.scan();
        for (PlanetChunkSnapshotJournal.ScanIssue issue : scan.issues()) {
            NoCubesSky.LOGGER.warn(
                    "Skipping invalid snapshot journal file {}: {}",
                    issue.file(),
                    issue.reason()
            );
        }

        if (scan.records().isEmpty()) {
            return RecoverySession.emptyWithRejected(scan.issues().size());
        }

        PlanetChunkPayloadStore payloadStore = new PlanetChunkPayloadStore(archiveRoot, universe.id());
        PlanetChunkManifestSavedData manifest =
                PlanetChunkManifestSavedData.get(overworld, universe);
        return new RecoverySession(
                overworld,
                scan.records(),
                scan.issues().size(),
                payloadStore,
                manifest
        );
    }

    public static final class RecoverySession {
        private final ServerWorld overworld;
        private final RecoveryBatchCursor<PlanetChunkSnapshotJournal.SnapshotRecord> cursor;
        private final PlanetChunkPayloadStore payloadStore;
        private final PlanetChunkManifestSavedData manifest;
        private final int discoveredRecords;
        private int processedRecords;
        private int reconciledRecords;
        private int alreadyConsistentRecords;
        private int rejectedRecords;
        private boolean manifestChanged;
        private boolean manifestSaved;
        private boolean completed;

        private RecoverySession(
                ServerWorld overworld,
                List<PlanetChunkSnapshotJournal.SnapshotRecord> records,
                int initialRejectedRecords,
                PlanetChunkPayloadStore payloadStore,
                PlanetChunkManifestSavedData manifest
        ) {
            this.overworld = Objects.requireNonNull(overworld, "overworld");
            this.cursor = new RecoveryBatchCursor<>(records);
            this.payloadStore = Objects.requireNonNull(payloadStore, "payloadStore");
            this.manifest = Objects.requireNonNull(manifest, "manifest");
            this.discoveredRecords = records.size();
            this.rejectedRecords = initialRejectedRecords;
            this.completed = records.isEmpty();
        }

        private RecoverySession(int initialRejectedRecords) {
            this.overworld = null;
            this.cursor = new RecoveryBatchCursor<>(List.of());
            this.payloadStore = null;
            this.manifest = null;
            this.discoveredRecords = 0;
            this.rejectedRecords = initialRejectedRecords;
            this.completed = true;
        }

        private static RecoverySession empty() {
            return new RecoverySession(0);
        }

        private static RecoverySession emptyWithRejected(int rejectedRecords) {
            return new RecoverySession(rejectedRecords);
        }

        /**
         * Verifies up to maximumRecords payloads on the server thread.
         * Call this from END_SERVER_TICK. The manifest is explicitly persisted
         * once when the final batch completes.
         */
        public RecoveryProgress processBatch(int maximumRecords) {
            if (maximumRecords <= 0) {
                throw new IllegalArgumentException("Recovery batch size must be positive.");
            }
            if (completed) {
                return progress();
            }

            for (PlanetChunkSnapshotJournal.SnapshotRecord record : cursor.nextBatch(maximumRecords)) {
                processRecord(record);
            }

            if (cursor.isComplete()) {
                if (manifestChanged) {
                    overworld.getServer().getOverworld().getPersistentStateManager().save();
                    manifestSaved = true;
                }
                completed = true;
            }
            return progress();
        }

        private void processRecord(PlanetChunkSnapshotJournal.SnapshotRecord record) {
            processedRecords++;
            PlanetChunkAddress address = record.address();
            try {
                PlanetChunkPayloadStore.StoredPayload stored = payloadStore.load(address);
                byte[] payload = stored.compressedNbt();
                if (!stored.address().equals(address)
                        || stored.sourceChunkX() != record.sourceChunkX()
                        || stored.sourceChunkZ() != record.sourceChunkZ()
                        || stored.capturedAtMillis() != record.capturedAtMillis()
                        || payload.length != record.payloadBytes()
                        || !stored.sha256().equals(record.payloadSha256())
                        || !PlanetChunkSnapshotJournal.sha256Hex(payload).equals(record.payloadSha256())) {
                    throw new IOException("Archived payload metadata or SHA-256 does not match its journal intent.");
                }

                if (manifest.register(address.planetId(), address.chunkX(), address.chunkZ())) {
                    reconciledRecords++;
                    manifestChanged = true;
                } else {
                    alreadyConsistentRecords++;
                }
            } catch (IOException | RuntimeException invalidSnapshot) {
                rejectedRecords++;
                NoCubesSky.LOGGER.warn(
                        "Skipping unrecoverable chunk snapshot journal for planet={} chunk=({},{}): {}",
                        address.planetId(),
                        address.chunkX(),
                        address.chunkZ(),
                        invalidSnapshot.getMessage()
                );
            }
        }

        public RecoveryProgress progress() {
            return new RecoveryProgress(
                    discoveredRecords,
                    processedRecords,
                    reconciledRecords,
                    alreadyConsistentRecords,
                    rejectedRecords,
                    completed,
                    manifestSaved
            );
        }

        public boolean isComplete() {
            return completed;
        }
    }

    public record RecoveryProgress(
            int discoveredRecords,
            int processedRecords,
            int reconciledRecords,
            int alreadyConsistentRecords,
            int rejectedRecords,
            boolean complete,
            boolean manifestSaved
    ) {
        public RecoveryProgress {
            if (discoveredRecords < 0 || processedRecords < 0
                    || reconciledRecords < 0 || alreadyConsistentRecords < 0
                    || rejectedRecords < 0 || processedRecords > discoveredRecords) {
                throw new IllegalArgumentException("Recovery progress counters are invalid.");
            }
        }
    }
}
