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
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Incremental reconciliation of durable chunk snapshot intents with their
 * verified payloads and the Overworld-persisted logical chunk manifest.
 *
 * <p>A single daemon worker streams journal scan results, verifies each payload,
 * and publishes compact outcomes to a bounded queue. The server tick drains a
 * fixed number of outcomes and is the sole owner of manifest mutation/save.</p>
 *
 * <p>This recovery deliberately does not deserialize payloads into live chunks
 * or rewrite vanilla region files. It only repairs metadata whose archived
 * payload can be proven to match its retained journal record.</p>
 */
public final class PlanetChunkSnapshotRecovery {
    public static final int MAX_IN_FLIGHT_VERIFICATIONS = 1;
    public static final int MAX_BUFFERED_RECOVERY_EVENTS = 32;
    public static final int MAX_EVENTS_APPLIED_PER_TICK = 8;

    private PlanetChunkSnapshotRecovery() {
    }

    public static RecoverySession begin(ServerWorld overworld) throws IOException {
        Objects.requireNonNull(overworld, "overworld");
        if (!World.OVERWORLD.equals(overworld.getRegistryKey())) {
            throw new IllegalArgumentException("Automatic snapshot recovery requires the Overworld.");
        }
        Path archiveRoot = overworld.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky").resolve("planet-chunks");
        Path journalRoot = archiveRoot.resolve(".snapshot-journal");
        if (!Files.isDirectory(journalRoot, LinkOption.NOFOLLOW_LINKS)) {
            return RecoverySession.empty();
        }
        Universe universe = UniverseSavedData.get(overworld).universe();
        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(archiveRoot, universe.id());
        PlanetChunkPayloadStore payloadStore = new PlanetChunkPayloadStore(archiveRoot, universe.id());
        PlanetChunkManifestSavedData manifest = PlanetChunkManifestSavedData.get(overworld, universe);
        return new RecoverySession(overworld, journal, payloadStore, manifest);
    }

    public static final class RecoverySession {
        private final ServerWorld overworld;
        private final PlanetChunkManifestSavedData manifest;
        private final BlockingQueue<RecoveryEvent> completedEvents =
                new ArrayBlockingQueue<>(MAX_BUFFERED_RECOVERY_EVENTS);
        private final ExecutorService ioExecutor;
        private final Future<?> workerTask;
        private int discoveredRecords;
        private int processedRecords;
        private int reconciledRecords;
        private int alreadyConsistentRecords;
        private int rejectedRecords;
        private boolean manifestChanged;
        private boolean manifestSaved;
        private boolean completed;
        private boolean cancelled;

        private RecoverySession(ServerWorld overworld, PlanetChunkSnapshotJournal journal,
                                PlanetChunkPayloadStore payloadStore,
                                PlanetChunkManifestSavedData manifest) {
            this.overworld = Objects.requireNonNull(overworld, "overworld");
            Objects.requireNonNull(journal, "journal");
            Objects.requireNonNull(payloadStore, "payloadStore");
            this.manifest = Objects.requireNonNull(manifest, "manifest");
            this.ioExecutor = Executors.newSingleThreadExecutor(task -> {
                Thread worker = new Thread(task, "NoCubesSky-Snapshot-Recovery-IO");
                worker.setDaemon(true);
                return worker;
            });
            this.workerTask = ioExecutor.submit(() -> {
                journal.scanStreaming(new PlanetChunkSnapshotJournal.ScanListener() {
                    @Override
                    public void onRecord(PlanetChunkSnapshotJournal.SnapshotRecord record)
                            throws InterruptedException {
                        try {
                            SnapshotPayloadVerifier.verify(payloadStore, record);
                            completedEvents.put(new VerifiedSnapshot(record));
                        } catch (IOException | RuntimeException invalidPayload) {
                            String reason = invalidPayload.getMessage();
                            completedEvents.put(new RejectedSnapshot(record,
                                    reason == null ? invalidPayload.getClass().getSimpleName() : reason));
                        }
                    }

                    @Override
                    public void onIssue(PlanetChunkSnapshotJournal.ScanIssue issue)
                            throws InterruptedException {
                        completedEvents.put(new JournalScanIssue(issue));
                    }
                });
                return null;
            });
        }

        private RecoverySession() {
            this.overworld = null;
            this.manifest = null;
            this.ioExecutor = null;
            this.workerTask = null;
            this.completed = true;
        }

        private static RecoverySession empty() {
            return new RecoverySession();
        }

        /**
         * Applies at most MAX_EVENTS_APPLIED_PER_TICK completed outcomes.
         * The worker blocks when its bounded buffer is full, keeping pending
         * recovery memory independent of the total journal record count.
         */
        public RecoveryProgress tick() {
            if (completed || cancelled) {
                return progress();
            }
            int applied = 0;
            while (applied < MAX_EVENTS_APPLIED_PER_TICK) {
                RecoveryEvent event = completedEvents.poll();
                if (event == null) {
                    break;
                }
                apply(event);
                applied++;
            }
            if (workerTask.isDone() && completedEvents.isEmpty()) {
                finishWorker();
            }
            return progress();
        }

        private void apply(RecoveryEvent event) {
            if (event instanceof JournalScanIssue scanIssue) {
                rejectedRecords++;
                NoCubesSky.LOGGER.warn("Skipping invalid snapshot journal file {}: {}",
                        scanIssue.issue().file(), scanIssue.issue().reason());
                return;
            }
            if (event instanceof VerifiedSnapshot verified) {
                discoveredRecords++;
                processedRecords++;
                PlanetChunkAddress address = verified.record().address();
                if (manifest.register(address.planetId(), address.chunkX(), address.chunkZ())) {
                    reconciledRecords++;
                    manifestChanged = true;
                } else {
                    alreadyConsistentRecords++;
                }
                return;
            }
            RejectedSnapshot rejected = (RejectedSnapshot) event;
            discoveredRecords++;
            processedRecords++;
            rejectedRecords++;
            NoCubesSky.LOGGER.warn(
                    "Skipping unrecoverable chunk snapshot journal for planet={} chunk=({},{}): {}",
                    rejected.record().address().planetId(),
                    rejected.record().address().chunkX(),
                    rejected.record().address().chunkZ(),
                    rejected.reason());
        }

        private void finishWorker() {
            try {
                workerTask.get();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while collecting completed snapshot recovery work.",
                        interrupted);
            } catch (ExecutionException | CancellationException workerFailure) {
                Throwable cause = workerFailure instanceof ExecutionException
                        ? workerFailure.getCause() : workerFailure;
                throw new IllegalStateException("Snapshot journal streaming recovery failed.",
                        cause == null ? workerFailure : cause);
            }
            if (manifestChanged) {
                overworld.getServer().getOverworld().getPersistentStateManager().save();
                manifestSaved = true;
            }
            completed = true;
            ioExecutor.shutdown();
        }

        /** Cancels work on shutdown; retained journals are replayed next startup. */
        public void cancel() {
            if (completed || cancelled) {
                return;
            }
            cancelled = true;
            completedEvents.clear();
            workerTask.cancel(true);
            ioExecutor.shutdownNow();
        }

        public RecoveryProgress progress() {
            return new RecoveryProgress(discoveredRecords, processedRecords, reconciledRecords,
                    alreadyConsistentRecords, rejectedRecords, completed,
                    workerTask != null && !workerTask.isDone(), completedEvents.size(),
                    MAX_BUFFERED_RECOVERY_EVENTS);
        }

        public boolean isComplete() {
            return completed;
        }

        public boolean isCancelled() {
            return cancelled;
        }
    }

    private sealed interface RecoveryEvent permits VerifiedSnapshot, RejectedSnapshot, JournalScanIssue {
    }

    private record VerifiedSnapshot(PlanetChunkSnapshotJournal.SnapshotRecord record)
            implements RecoveryEvent {
    }

    private record RejectedSnapshot(PlanetChunkSnapshotJournal.SnapshotRecord record, String reason)
            implements RecoveryEvent {
    }

    private record JournalScanIssue(PlanetChunkSnapshotJournal.ScanIssue issue)
            implements RecoveryEvent {
    }

    public record RecoveryProgress(int discoveredRecords, int processedRecords, int reconciledRecords,
                                   int alreadyConsistentRecords, int rejectedRecords, boolean complete,
                                   boolean workerInFlight, int bufferedEvents, int bufferCapacity) {
        public RecoveryProgress {
            if (discoveredRecords < 0 || processedRecords < 0 || reconciledRecords < 0
                    || alreadyConsistentRecords < 0 || rejectedRecords < 0 || processedRecords > discoveredRecords
                    || bufferedEvents < 0 || bufferCapacity <= 0 || bufferedEvents > bufferCapacity) {
                throw new IllegalArgumentException("Recovery progress counters are invalid.");
            }
        }
    }
}
