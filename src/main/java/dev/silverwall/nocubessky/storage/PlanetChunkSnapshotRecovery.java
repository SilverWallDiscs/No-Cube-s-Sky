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
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Incremental reconciliation of durable chunk snapshot intents with their
 * verified payloads and the Overworld-persisted logical chunk manifest.
 *
 * <p>Journal discovery happens once after the server starts. Payload reads and
 * checksum verification run on a dedicated single-thread I/O worker; verified
 * results are applied to the persistent manifest on the server tick thread.</p>
 *
 * <p>This recovery deliberately does not deserialize payloads into live chunks
 * or rewrite vanilla region files. It only repairs metadata whose archived
 * payload can be proven to match its retained journal record.</p>
 */
public final class PlanetChunkSnapshotRecovery {
    /** Only one payload verification may be in flight for a server. */
    public static final int MAX_IN_FLIGHT_VERIFICATIONS = 1;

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
        private final ExecutorService ioExecutor;
        private final int discoveredRecords;
        private int processedRecords;
        private int reconciledRecords;
        private int alreadyConsistentRecords;
        private int rejectedRecords;
        private boolean manifestChanged;
        private boolean manifestSaved;
        private boolean completed;
        private boolean cancelled;
        private Future<?> pendingVerification;
        private PlanetChunkSnapshotJournal.SnapshotRecord pendingRecord;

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
            this.ioExecutor = Executors.newSingleThreadExecutor(task -> {
                Thread worker = new Thread(task, "NoCubesSky-Snapshot-Recovery-IO");
                worker.setDaemon(true);
                return worker;
            });
            this.completed = records.isEmpty();
            if (this.completed) {
                this.ioExecutor.shutdown();
            }
        }

        private RecoverySession(int initialRejectedRecords) {
            this.overworld = null;
            this.cursor = new RecoveryBatchCursor<>(List.of());
            this.payloadStore = null;
            this.manifest = null;
            this.ioExecutor = null;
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
         * Polls the outstanding I/O task and schedules at most one next payload.
         * This method must be called from END_SERVER_TICK. It never waits for
         * disk I/O and persists the manifest once, after all results are applied.
         */
        public RecoveryProgress tick() {
            if (completed || cancelled) {
                return progress();
            }

            applyCompletedVerification();

            if (pendingVerification == null && !cursor.isComplete()) {
                PlanetChunkSnapshotJournal.SnapshotRecord nextRecord =
                        cursor.nextBatch(MAX_IN_FLIGHT_VERIFICATIONS).get(0);
                pendingRecord = nextRecord;
                pendingVerification = ioExecutor.submit(() -> {
                    SnapshotPayloadVerifier.verify(payloadStore, nextRecord);
                    return null;
                });
            }

            if (cursor.isComplete() && pendingVerification == null) {
                if (manifestChanged) {
                    overworld.getServer().getOverworld().getPersistentStateManager().save();
                    manifestSaved = true;
                }
                completed = true;
                ioExecutor.shutdown();
            }

            return progress();
        }

        private void applyCompletedVerification() {
            if (pendingVerification == null || !pendingVerification.isDone()) {
                return;
            }

            PlanetChunkSnapshotJournal.SnapshotRecord verifiedRecord = pendingRecord;
            try {
                pendingVerification.get();
                PlanetChunkAddress address = verifiedRecord.address();
                if (manifest.register(address.planetId(), address.chunkX(), address.chunkZ())) {
                    reconciledRecords++;
                    manifestChanged = true;
                } else {
                    alreadyConsistentRecords++;
                }
                processedRecords++;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(
                        "Interrupted while collecting a completed snapshot verification.",
                        interrupted
                );
            } catch (ExecutionException | CancellationException verificationFailure) {
                processedRecords++;
                rejectedRecords++;
                Throwable cause = verificationFailure instanceof ExecutionException
                        ? verificationFailure.getCause()
                        : verificationFailure;
                NoCubesSky.LOGGER.warn(
                        "Skipping unrecoverable chunk snapshot journal for planet={} chunk=({},{}): {}",
                        verifiedRecord.address().planetId(),
                        verifiedRecord.address().chunkX(),
                        verifiedRecord.address().chunkZ(),
                        cause == null ? verificationFailure.getMessage() : cause.getMessage()
                );
            } finally {
                pendingVerification = null;
                pendingRecord = null;
            }
        }

        /**
         * Cancels outstanding disk work during server shutdown. Journals remain
         * untouched, so an incomplete session is safely retried next startup.
         */
        public void cancel() {
            if (completed || cancelled) {
                return;
            }
            cancelled = true;
            if (pendingVerification != null) {
                pendingVerification.cancel(true);
                pendingVerification = null;
                pendingRecord = null;
            }
            ioExecutor.shutdownNow();
        }

        public RecoveryProgress progress() {
            return new RecoveryProgress(
                    discoveredRecords,
                    processedRecords,
                    reconciledRecords,
                    alreadyConsistentRecords,
                    rejectedRecords,
                    completed,
                    manifestSaved,
                    pendingVerification != null
            );
        }

        public boolean isComplete() {
            return completed;
        }

        public boolean isCancelled() {
            return cancelled;
        }
    }

    public record RecoveryProgress(
            int discoveredRecords,
            int processedRecords,
            int reconciledRecords,
            int alreadyConsistentRecords,
            int rejectedRecords,
            boolean complete,
            boolean manifestSaved,
            boolean verificationInFlight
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
