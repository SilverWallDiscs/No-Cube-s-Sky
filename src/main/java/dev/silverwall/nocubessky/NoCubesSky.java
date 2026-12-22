package dev.silverwall.nocubessky;

import com.mojang.brigadier.CommandDispatcher;
import dev.silverwall.nocubessky.core.SemanticVersion;
import dev.silverwall.nocubessky.coordinates.CoordinateTransform;
import dev.silverwall.nocubessky.coordinates.LocalSpacePosition;
import dev.silverwall.nocubessky.coordinates.MinecraftBlockPosition;
import dev.silverwall.nocubessky.coordinates.OriginManager;
import dev.silverwall.nocubessky.coordinates.RebaseBatchPlan;
import dev.silverwall.nocubessky.coordinates.RebaseCoordinator;
import dev.silverwall.nocubessky.coordinates.ServerWorldRebaseCapture;
import dev.silverwall.nocubessky.coordinates.OriginTelemetry;
import dev.silverwall.nocubessky.coordinates.PlanetCoordinateMapper;
import dev.silverwall.nocubessky.coordinates.FloatingOriginSavedData;
import dev.silverwall.nocubessky.coordinates.PlanetGridAddress;
import dev.silverwall.nocubessky.storage.PlanetChunkAddress;
import dev.silverwall.nocubessky.storage.PlanetChunkManifestSavedData;
import dev.silverwall.nocubessky.storage.PlanetChunkPayloadStore;
import dev.silverwall.nocubessky.storage.PlanetChunkSnapshotJournal;
import dev.silverwall.nocubessky.storage.PlanetChunkSnapshotCommitter;
import dev.silverwall.nocubessky.storage.PlanetChunkSnapshotArchiveAuditor;
import dev.silverwall.nocubessky.storage.PlanetChunkSnapshotManifestReconciler;
import dev.silverwall.nocubessky.storage.PlanetChunkSnapshotRecoveryVerifier;
import dev.silverwall.nocubessky.storage.PlanetChunkLifecycleIndex;
import dev.silverwall.nocubessky.storage.PlanetChunkSnapshotQueue;
import dev.silverwall.nocubessky.storage.PlanetChunkSnapshotRestorePreview;
import dev.silverwall.nocubessky.storage.PlanetChunkSnapshotPreparer;
import dev.silverwall.nocubessky.storage.PlanetChunkSnapshotPreparedStore;
import dev.silverwall.nocubessky.storage.PlanetChunkRestorePlanner;
import dev.silverwall.nocubessky.storage.PlanetChunkRestoreBackupService;
import dev.silverwall.nocubessky.storage.PlanetChunkRestorePreflight;
import dev.silverwall.nocubessky.storage.PlanetChunkRestoreArmer;
import dev.silverwall.nocubessky.storage.PlanetChunkRestoreRecoveryPreview;
import dev.silverwall.nocubessky.storage.PlanetChunkRestoreTransactionJournal;
import dev.silverwall.nocubessky.storage.PlanetChunkSnapshotRecovery;
import dev.silverwall.nocubessky.storage.ServerWorldChunkPayloadCapture;
import dev.silverwall.nocubessky.storage.SnapshotPayloadVerifier;
import dev.silverwall.nocubessky.coordinates.PlanetLocalPosition;
import dev.silverwall.nocubessky.planet.PlanetTestCommands;
import dev.silverwall.nocubessky.universe.ExplorationProgress;
import dev.silverwall.nocubessky.universe.ExplorationProgressSavedData;
import dev.silverwall.nocubessky.planet.PlanetTestRuntime;
import dev.silverwall.nocubessky.universe.Universe;
import dev.silverwall.nocubessky.universe.UniverseSavedData;
import dev.silverwall.nocubessky.universe.UniversePosition;
import dev.silverwall.nocubessky.worldgen.PlanetWorldgen;
import dev.silverwall.nocubessky.worldgen.SquarePlanetChunkGenerator;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ConcurrentHashMap;

public final class NoCubesSky implements ModInitializer {
    public static final String MOD_ID = "no-cubes-sky";
    public static final Logger LOGGER = LoggerFactory.getLogger("No Cube's Sky");

    private static PlanetChunkSnapshotRecovery.RecoverySession startupSnapshotRecovery;
    private static ExecutorService snapshotCommitExecutor;
    private static PendingSnapshotCommit pendingSnapshotCommit;
    private static PendingSnapshotVerification pendingSnapshotVerification;
    private static PendingSnapshotAudit pendingSnapshotAudit;
    private static PendingSnapshotManifestPreview pendingSnapshotManifestPreview;
    private static PendingSnapshotRecovery pendingSnapshotRecovery;
    private static PendingSnapshotRestorePreview pendingSnapshotRestorePreview;
    private static PendingSnapshotPreparation pendingSnapshotPreparation;
    private static PendingSnapshotRestorePlan pendingSnapshotRestorePlan;
    private static PendingSnapshotRestorePlanStatus pendingSnapshotRestorePlanStatus;
    private static PendingSnapshotRestoreBackup pendingSnapshotRestoreBackup;
    private static PendingSnapshotRestoreBackupStatus pendingSnapshotRestoreBackupStatus;
    private static PendingSnapshotRestorePreflight pendingSnapshotRestorePreflight;
    private static PendingSnapshotRestoreArm pendingSnapshotRestoreArm;
    private static PendingSnapshotRestoreRecoveryPreview pendingSnapshotRestoreRecoveryPreview;
    private static final PlanetChunkSnapshotQueue AUTOMATIC_SNAPSHOT_QUEUE = new PlanetChunkSnapshotQueue();
    private static final ArrayDeque<PendingAutomaticSnapshot> pendingAutomaticSnapshots = new ArrayDeque<>();
    private static final Map<ServerWorld, PlanetChunkLifecycleIndex> ACTIVE_PLANET_CHUNK_INDEXES =
            new ConcurrentHashMap<>();

    @Override
    public void onInitialize() {
        PlanetWorldgen.register();
        PlanetTestRuntime.initialize();
        ServerTickEvents.END_WORLD_TICK.register(NoCubesSky::trackExploration);
        ServerChunkEvents.CHUNK_LOAD.register(NoCubesSky::trackPlanetChunkLoaded);
        ServerChunkEvents.CHUNK_UNLOAD.register(NoCubesSky::trackPlanetChunkUnloaded);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            processPendingSnapshotRecovery();
            processPendingSnapshotRestorePreview();
            processPendingSnapshotPreparation();
            processPendingSnapshotRestorePlan();
            processPendingSnapshotRestorePlanStatus();
            processPendingSnapshotRestoreBackup();
            processPendingSnapshotRestoreBackupStatus();
            processPendingSnapshotRestorePreflight();
            processPendingSnapshotRestoreArm();
            processPendingSnapshotRestoreRecoveryPreview();
            processPendingSnapshotManifestPreview();
            processPendingSnapshotAudit();
            processPendingSnapshotVerification();
            processPendingSnapshotCommit();
            processPendingAutomaticSnapshotCommits();
            processStartupSnapshotRecovery();
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            snapshotCommitExecutor = new ThreadPoolExecutor(
                    1, 1, 0L, TimeUnit.MILLISECONDS,
                    new ArrayBlockingQueue<>(1),
                    task -> {
                        Thread worker = new Thread(task, "NoCubesSky-Snapshot-Commit-IO");
                        worker.setDaemon(true);
                        return worker;
                    },
                    new ThreadPoolExecutor.AbortPolicy()
            );
            try {
                startupSnapshotRecovery = PlanetChunkSnapshotRecovery.begin(server.getOverworld());
                PlanetChunkSnapshotRecovery.RecoveryProgress progress =
                        startupSnapshotRecovery.progress();
                if (progress.complete()) {
                    logSnapshotRecoveryFinished(progress);
                } else {
                    LOGGER.info(
                            "Queued bounded asynchronous chunk snapshot recovery | worker-in-flight={} | buffered-events={} / {} | apply-per-tick={}",
                            progress.workerInFlight(), progress.bufferedEvents(), progress.bufferCapacity(),
                            PlanetChunkSnapshotRecovery.MAX_EVENTS_APPLIED_PER_TICK
                    );
                }
            } catch (IOException | RuntimeException failure) {
                startupSnapshotRecovery = null;
                LOGGER.error(
                        "Automatic chunk snapshot recovery could not be initialized. The server will continue "
                                + "and retained journal records can be checked manually.",
                        failure
                );
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            cancelPendingSnapshotCommit();
            cancelStartupSnapshotRecovery();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server ->
                ACTIVE_PLANET_CHUNK_INDEXES.remove(server.getOverworld()));
        String version = getVersion();
        SemanticVersion.parse(version);
        LOGGER.info("No Cube's Sky {} initialized for Minecraft 1.20.1.", version);
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            registerCommands(dispatcher);
            PlanetTestCommands.register(dispatcher);
        });
    }


    private static int showStartupSnapshotRecovery(ServerCommandSource source) {
        PlanetChunkSnapshotRecovery.RecoverySession session = startupSnapshotRecovery;
        if (session == null) {
            source.sendFeedback(() -> Text.literal(
                    "Automatic snapshot recovery is not currently running. "
                            + "It may have completed, found no journals, or not been initialized."
            ), false);
            return 1;
        }
        PlanetChunkSnapshotRecovery.RecoveryProgress progress = session.progress();
        String status = progress.complete() ? "complete" : "running";
        source.sendFeedback(() -> Text.literal(
                "Snapshot recovery | status=" + status
                        + " | discovered=" + progress.discoveredRecords()
                        + " | processed=" + progress.processedRecords()
                        + " | reconciled=" + progress.reconciledRecords()
                        + " | already-consistent=" + progress.alreadyConsistentRecords()
                        + " | rejected=" + progress.rejectedRecords()
                        + " | worker-in-flight=" + progress.workerInFlight()
                        + " | queue=" + progress.bufferedEvents() + "/" + progress.bufferCapacity()
                        + " | apply-limit-per-tick=" + PlanetChunkSnapshotRecovery.MAX_EVENTS_APPLIED_PER_TICK
        ), false);
        return 1;
    }

    private static void processPendingSnapshotAudit() {
        PendingSnapshotAudit pending = pendingSnapshotAudit;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotAudit = null;
        try {
            PlanetChunkSnapshotArchiveAuditor.AuditResult result = pending.future().get();
            String message = "Snapshot archive audit finished"
                    + " | journal-records=" + result.journalRecords()
                    + " | journal-issues=" + result.journalIssues()
                    + " | verified-pairs=" + result.verifiedPayloadPairs()
                    + " | invalid-pairs=" + result.invalidPayloadPairs()
                    + " | payload-files=" + result.payloadFiles()
                    + " | orphan-payloads=" + result.orphanPayloadFiles()
                    + " | malformed-paths=" + result.malformedPayloadEntries()
                    + " | unsafe-symlinks=" + result.unsafeEntries()
                    + " | temporary-files=" + result.temporaryFiles()
                    + " | unreadable-directories=" + result.unreadableDirectories()
                    + " | read-only=true";
            ServerPlayerEntity player = pending.world().getServer()
                    .getPlayerManager().getPlayer(pending.playerId());
            if (player != null) {
                player.sendMessage(Text.literal(message), false);
            } else {
                LOGGER.info("{}", message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            LOGGER.warn("Snapshot archive audit result collection was interrupted.", interrupted);
            notifySnapshotAuditFailure(pending, "Audit result collection was interrupted.");
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.error("Snapshot archive audit failed.", cause == null ? failure : cause);
            notifySnapshotAuditFailure(pending, reason == null ? "Unknown audit error." : reason);
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to report snapshot archive audit result.", failure);
            notifySnapshotAuditFailure(pending, "Unable to report audit result: " + failure.getMessage());
        }
    }

    private static void processPendingSnapshotRecovery() {
        PendingSnapshotRecovery pending = pendingSnapshotRecovery;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotRecovery = null;

        Optional<SnapshotPayloadVerifier.VerificationResult> verification;
        try {
            verification = pending.future().get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            LOGGER.warn("Manual snapshot recovery result collection was interrupted.", interrupted);
            notifySnapshotRecoveryFailure(pending, "Recovery result collection was interrupted.");
            return;
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.warn("Asynchronous manual snapshot recovery verification failed.",
                    cause == null ? failure : cause);
            notifySnapshotRecoveryFailure(pending,
                    reason == null ? "Unknown snapshot verification error." : reason);
            return;
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to collect manual snapshot recovery result.", failure);
            notifySnapshotRecoveryFailure(pending,
                    failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
            return;
        }

        if (verification.isEmpty()) {
            String message = "Snapshot recovery not applied"
                    + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                    + " | reason=journal-record-missing"
                    + " | manifest-changed=false";
            sendSnapshotRecoveryMessage(pending, message);
            return;
        }

        SnapshotPayloadVerifier.VerificationResult result = verification.orElseThrow();
        try {
            PlanetChunkManifestSavedData manifest =
                    PlanetChunkManifestSavedData.get(pending.world(), pending.universe());
            boolean newlyRegistered = manifest.register(
                    result.address().planetId(), result.address().chunkX(), result.address().chunkZ());
            pending.world().getServer().getOverworld().getPersistentStateManager().save();

            String message = "Snapshot journal reconciled"
                    + " | planet=" + pending.planetName()
                    + " | chunk=(" + result.address().chunkX() + "," + result.address().chunkZ() + ")"
                    + " | payload=" + result.payloadBytes() + " bytes"
                    + " | sha256=" + result.sha256()
                    + " | manifest=" + (newlyRegistered ? "re-registered-and-saved" : "already-consistent")
                    + " | journal=retained"
                    + " | verification=completed-on-storage-worker";
            sendSnapshotRecoveryMessage(pending, message);
        } catch (RuntimeException failure) {
            LOGGER.error("Verified snapshot could not be persisted to the chunk manifest.", failure);
            notifySnapshotRecoveryFailure(pending,
                    "Payload verified, but manifest persistence failed; retained journal can be retried. "
                            + failure.getMessage());
        }
    }

    private static void sendSnapshotRecoveryMessage(PendingSnapshotRecovery pending, String message) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        } else {
            LOGGER.info("{}", message);
        }
    }

    private static void notifySnapshotRecoveryFailure(PendingSnapshotRecovery pending, String reason) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        String message = "Snapshot recovery failed"
                + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                + " | journal=retained"
                + " | cause=" + reason;
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        } else {
            LOGGER.warn("{}", message);
        }
    }

    private static void processPendingSnapshotPreparation() {
        PendingSnapshotPreparation pending = pendingSnapshotPreparation;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotPreparation = null;
        try {
            PlanetChunkSnapshotPreparedStore.Receipt receipt = pending.future().get();
            var record = receipt.record();
            String message = "Chunk snapshot prepared for restoration"
                    + " | planet=" + pending.planetName()
                    + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                    + " | data-version=" + record.sourceDataVersion() + "->" + record.targetDataVersion()
                    + " | prepared-payload=" + record.payloadBytes() + " bytes"
                    + " | sha256=" + record.payloadSha256()
                    + " | source-sha256=" + record.sourceSnapshotSha256()
                    + " | file=" + receipt.file()
                    + " | source-archive-preserved=true"
                    + " | restore-applied=false";
            ServerPlayerEntity player = pending.world().getServer()
                    .getPlayerManager().getPlayer(pending.playerId());
            if (player != null) {
                player.sendMessage(Text.literal(message), false);
            } else {
                LOGGER.info("{}", message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            LOGGER.warn("Snapshot preparation result collection was interrupted.", interrupted);
            notifySnapshotPreparationFailure(pending, "Result collection was interrupted.");
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.warn("Snapshot DataFixer preparation failed for {}.",
                    pending.address(), cause == null ? failure : cause);
            notifySnapshotPreparationFailure(pending,
                    reason == null ? "Unknown DataFixer preparation error." : reason);
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to collect prepared snapshot result.", failure);
            notifySnapshotPreparationFailure(pending,
                    failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
        }
    }

    private static void notifySnapshotPreparationFailure(PendingSnapshotPreparation pending, String reason) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        String message = "Chunk snapshot preparation rejected"
                + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                + " | cause=" + reason
                + " | source-archive-preserved=true"
                + " | restore-applied=false";
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        } else {
            LOGGER.warn("{}", message);
        }
    }

    private static void processPendingSnapshotRestorePreview() {
        PendingSnapshotRestorePreview pending = pendingSnapshotRestorePreview;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotRestorePreview = null;
        try {
            PlanetChunkSnapshotRestorePreview.PreviewResult result = pending.future().get();
            String message = "Snapshot restore preflight completed"
                    + " | planet=" + pending.planetName()
                    + " | chunk=(" + result.address().chunkX() + "," + result.address().chunkZ() + ")"
                    + " | source=(" + result.sourceChunkX() + "," + result.sourceChunkZ() + ")"
                    + " | data-version=" + result.dataVersion()
                    + " | status=" + result.status()
                    + " | sections=" + result.sections()
                    + " | block-entities=" + result.blockEntities()
                    + " | payload=" + result.payloadBytes() + " bytes"
                    + " | file=" + result.fileBytes() + " bytes"
                    + " | sha256=" + result.sha256()
                    + " | read-only=true | restore-applied=false | entity-data-included=false";
            ServerPlayerEntity player = pending.world().getServer()
                    .getPlayerManager().getPlayer(pending.playerId());
            if (player != null) {
                player.sendMessage(Text.literal(message), false);
            } else {
                LOGGER.info("{}", message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            LOGGER.warn("Snapshot restore preflight result collection was interrupted.", interrupted);
            notifySnapshotRestorePreviewFailure(pending, "Result collection was interrupted.");
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.warn("Snapshot restore preflight failed for {}.",
                    pending.address(), cause == null ? failure : cause);
            notifySnapshotRestorePreviewFailure(pending,
                    reason == null ? "Unknown restore preflight error." : reason);
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to collect snapshot restore preflight result.", failure);
            notifySnapshotRestorePreviewFailure(pending,
                    failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
        }
    }

    private static void notifySnapshotRestorePreviewFailure(
            PendingSnapshotRestorePreview pending, String reason
    ) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        String message = "Snapshot restore preflight rejected"
                + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                + " | cause=" + reason
                + " | world-changed=false";
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        } else {
            LOGGER.warn("{}", message);
        }
    }

    private static void processPendingSnapshotManifestPreview() {
        PendingSnapshotManifestPreview pending = pendingSnapshotManifestPreview;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotManifestPreview = null;
        try {
            PlanetChunkSnapshotManifestReconciler.PreviewResult result = pending.future().get();
            String message = "Snapshot manifest reconciliation preview finished"
                    + " | manifest-revision=" + result.manifestRevision()
                    + " | manifest-entries=" + result.manifestEntries()
                    + " | journal-records=" + result.journalRecords()
                    + " | journal-issues=" + result.journalIssues()
                    + " | verified-pairs=" + result.verifiedPayloadPairs()
                    + " | invalid-pairs=" + result.invalidJournalPayloadPairs()
                    + " | already-matched=" + result.matchingManifestEntries()
                    + " | addition-candidates=" + result.snapshotsMissingFromManifest()
                    + " | manifest-without-verified-snapshot=" + result.manifestEntriesWithoutVerifiedSnapshot()
                    + " | addition-sample=" + formatPreviewAddressSample(
                            result.snapshotsMissingFromManifestSample())
                    + " | no-snapshot-sample=" + formatPreviewAddressSample(
                            result.manifestEntriesWithoutVerifiedSnapshotSample())
                    + " | read-only=true | changes-applied=false";
            ServerPlayerEntity player = pending.world().getServer()
                    .getPlayerManager().getPlayer(pending.playerId());
            if (player != null) {
                player.sendMessage(Text.literal(message), false);
            } else {
                LOGGER.info("{}", message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            LOGGER.warn("Snapshot manifest preview result collection was interrupted.", interrupted);
            notifySnapshotManifestPreviewFailure(pending, "Preview result collection was interrupted.");
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.error("Snapshot manifest reconciliation preview failed.", cause == null ? failure : cause);
            notifySnapshotManifestPreviewFailure(pending,
                    reason == null ? "Unknown preview error." : reason);
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to report snapshot manifest preview result.", failure);
            notifySnapshotManifestPreviewFailure(pending,
                    "Unable to report preview result: " + failure.getMessage());
        }
    }

    private static void notifySnapshotManifestPreviewFailure(
            PendingSnapshotManifestPreview pending, String reason
    ) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        if (player != null) {
            player.sendMessage(Text.literal("Snapshot manifest preview failed: " + reason), false);
        }
    }

    private static String formatPreviewAddressSample(List<PlanetChunkAddress> addresses) {
        StringBuilder result = new StringBuilder("[");
        for (int index = 0; index < addresses.size(); index++) {
            if (index > 0) {
                result.append(", ");
            }
            PlanetChunkAddress address = addresses.get(index);
            result.append(address.planetId()).append("@(")
                    .append(address.chunkX()).append(",").append(address.chunkZ()).append(")");
        }
        return result.append("]").toString();
    }

    private static void notifySnapshotAuditFailure(PendingSnapshotAudit pending, String reason) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        if (player != null) {
            player.sendMessage(Text.literal("Snapshot archive audit failed: " + reason), false);
        }
    }

    private static void processPendingSnapshotVerification() {
        PendingSnapshotVerification pending = pendingSnapshotVerification;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotVerification = null;
        try {
            SnapshotPayloadVerifier.VerificationResult result = pending.future().get();
            boolean registered = PlanetChunkManifestSavedData.get(pending.world(), pending.universe())
                    .manifest()
                    .contains(result.address().planetId(), result.address().chunkX(), result.address().chunkZ());
            String message = "Chunk snapshot verified | planet=" + pending.planetName()
                    + " | chunk=(" + result.address().chunkX() + "," + result.address().chunkZ() + ")"
                    + " | payload=" + result.payloadBytes() + " bytes"
                    + " | file=" + result.fileBytes() + " bytes"
                    + " | captured-at=" + result.capturedAtMillis()
                    + " | sha256=" + result.sha256()
                    + " | journal-matched=true"
                    + " | manifest-registered=" + registered;
            ServerPlayerEntity player = pending.world().getServer()
                    .getPlayerManager().getPlayer(pending.playerId());
            if (player != null) {
                player.sendMessage(Text.literal(message), false);
            } else {
                LOGGER.info("{}", message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            LOGGER.warn("Snapshot verification result collection was interrupted.", interrupted);
            notifySnapshotVerificationFailure(pending, "Verification result collection was interrupted.");
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException
                    ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.warn("Asynchronous snapshot verification failed: {}",
                    reason == null ? "Unknown verification error." : reason);
            notifySnapshotVerificationFailure(pending,
                    reason == null ? "Unknown verification error." : reason);
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to report asynchronous snapshot verification result.", failure);
            notifySnapshotVerificationFailure(pending,
                    "Unable to report verification result: " + failure.getMessage());
        }
    }

    private static void notifySnapshotVerificationFailure(
            PendingSnapshotVerification pending, String reason
    ) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        String message = "Chunk snapshot verification failed: " + reason;
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        }
    }

    private static boolean hasPendingSnapshotDiskOperation() {
        return hasPendingNonAutomaticSnapshotDiskOperation() || !pendingAutomaticSnapshots.isEmpty();
    }

    private static boolean hasPendingNonAutomaticSnapshotDiskOperation() {
        return pendingSnapshotCommit != null || pendingSnapshotVerification != null || pendingSnapshotAudit != null
                || pendingSnapshotManifestPreview != null || pendingSnapshotRecovery != null
                || pendingSnapshotRestorePreview != null || pendingSnapshotPreparation != null
                || pendingSnapshotRestorePlan != null || pendingSnapshotRestorePlanStatus != null
                || pendingSnapshotRestoreBackup != null || pendingSnapshotRestoreBackupStatus != null
                || pendingSnapshotRestorePreflight != null || pendingSnapshotRestoreArm != null
                || pendingSnapshotRestoreRecoveryPreview != null;
    }

    private static void processPendingAutomaticSnapshotCommits() {
        while (!pendingAutomaticSnapshots.isEmpty()) {
            PendingAutomaticSnapshot pending = pendingAutomaticSnapshots.peekFirst();
            if (!pending.future().isDone()) {
                return;
            }
            pendingAutomaticSnapshots.removeFirst();
            try {
                PlanetChunkPayloadStore.Receipt receipt = pending.future().get();
                LOGGER.info(
                        "Automatic chunk snapshot committed | planet={} | chunk=({}, {}) | payload={} bytes | sha256={}",
                        pending.planetName(), pending.address().chunkX(), pending.address().chunkZ(),
                        receipt.payloadBytes(), receipt.sha256()
                );
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                LOGGER.warn("Automatic snapshot result collection was interrupted; startup recovery can retry it.",
                        interrupted);
                return;
            } catch (ExecutionException | CancellationException failure) {
                Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
                LOGGER.error("Automatic chunk snapshot commit failed for {}.",
                        pending.address(), cause == null ? failure : cause);
            } catch (RuntimeException failure) {
                LOGGER.error("Unable to collect automatic snapshot result for {}.", pending.address(), failure);
            } finally {
                AUTOMATIC_SNAPSHOT_QUEUE.release(pending.address());
            }
        }
    }

    private static void processPendingSnapshotCommit() {
        PendingSnapshotCommit pending = pendingSnapshotCommit;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotCommit = null;
        try {
            PlanetChunkPayloadStore.Receipt receipt = pending.future().get();
            PlanetChunkManifestSavedData manifest =
                    PlanetChunkManifestSavedData.get(pending.world(), pending.universe());
            boolean newlyRegistered = manifest.register(
                    pending.address().planetId(), pending.address().chunkX(), pending.address().chunkZ());
            pending.world().getServer().getOverworld().getPersistentStateManager().save();

            String message = "Chunk snapshot committed | planet=" + pending.planetName()
                    + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                    + " | payload=" + receipt.payloadBytes() + " bytes"
                    + " | sha256=" + receipt.sha256()
                    + " | manifest=" + (newlyRegistered ? "registered-and-saved" : "already-registered")
                    + " | journal=retained-for-recovery"
                    + " | file=" + receipt.file();
            ServerPlayerEntity player = pending.world().getServer()
                    .getPlayerManager().getPlayer(pending.playerId());
            if (player != null) {
                player.sendMessage(Text.literal(message), false);
            } else {
                LOGGER.info("{}", message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            LOGGER.warn("Snapshot commit result collection was interrupted; retained journal will be recovered later.",
                    interrupted);
            notifySnapshotCommitFailure(pending, "Commit result collection was interrupted.");
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException
                    ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.error("Asynchronous snapshot commit failed; the journal is retained when it was written.",
                    cause == null ? failure : cause);
            notifySnapshotCommitFailure(pending, reason == null ? "Unknown disk error." : reason);
        } catch (RuntimeException failure) {
            LOGGER.error("Snapshot payload committed, but manifest reconciliation failed. "
                    + "Startup journal recovery will retry it.", failure);
            notifySnapshotCommitFailure(pending,
                    "Payload committed, but manifest save failed; startup recovery will retry it.");
        }
    }

    private static void notifySnapshotCommitFailure(PendingSnapshotCommit pending, String reason) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        String message = "Chunk snapshot commit failed. Its journal was retained when written; "
                + "startup recovery can retry it. Cause: " + reason;
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        }
    }

    private static void cancelPendingSnapshotCommit() {
        while (!pendingAutomaticSnapshots.isEmpty()) {
            PendingAutomaticSnapshot automatic = pendingAutomaticSnapshots.removeFirst();
            automatic.future().cancel(true);
            AUTOMATIC_SNAPSHOT_QUEUE.release(automatic.address());
        }
        PendingSnapshotCommit pending = pendingSnapshotCommit;
        pendingSnapshotCommit = null;
        if (pending != null) {
            pending.future().cancel(true);
        }
        PendingSnapshotVerification verification = pendingSnapshotVerification;
        pendingSnapshotVerification = null;
        if (verification != null) {
            verification.future().cancel(true);
        }
        PendingSnapshotAudit audit = pendingSnapshotAudit;
        pendingSnapshotAudit = null;
        if (audit != null) {
            audit.future().cancel(true);
        }
        PendingSnapshotRecovery recovery = pendingSnapshotRecovery;
        pendingSnapshotRecovery = null;
        if (recovery != null) {
            recovery.future().cancel(true);
        }
        PendingSnapshotManifestPreview manifestPreview = pendingSnapshotManifestPreview;
        pendingSnapshotManifestPreview = null;
        if (manifestPreview != null) {
            manifestPreview.future().cancel(true);
        }
        PendingSnapshotRestorePlan restorePlan = pendingSnapshotRestorePlan;
        pendingSnapshotRestorePlan = null;
        if (restorePlan != null) {
            restorePlan.future().cancel(true);
        }
        PendingSnapshotRestorePlanStatus restorePlanStatus = pendingSnapshotRestorePlanStatus;
        pendingSnapshotRestorePlanStatus = null;
        if (restorePlanStatus != null) {
            restorePlanStatus.future().cancel(true);
        }
        PendingSnapshotRestoreBackup restoreBackup = pendingSnapshotRestoreBackup;
        pendingSnapshotRestoreBackup = null;
        if (restoreBackup != null) {
            restoreBackup.future().cancel(true);
        }
        PendingSnapshotRestoreBackupStatus restoreBackupStatus = pendingSnapshotRestoreBackupStatus;
        pendingSnapshotRestoreBackupStatus = null;
        if (restoreBackupStatus != null) {
            restoreBackupStatus.future().cancel(true);
        }
        PendingSnapshotRestorePreflight restorePreflight = pendingSnapshotRestorePreflight;
        pendingSnapshotRestorePreflight = null;
        if (restorePreflight != null) {
            restorePreflight.future().cancel(true);
        }
        PendingSnapshotRestoreRecoveryPreview recoveryPreview = pendingSnapshotRestoreRecoveryPreview;
        pendingSnapshotRestoreRecoveryPreview = null;
        if (recoveryPreview != null) {
            recoveryPreview.future().cancel(true);
        }
        PendingSnapshotRestoreArm restoreArm = pendingSnapshotRestoreArm;
        pendingSnapshotRestoreArm = null;
        if (restoreArm != null) {
            restoreArm.future().cancel(true);
        }
        PendingSnapshotPreparation preparation = pendingSnapshotPreparation;
        pendingSnapshotPreparation = null;
        if (preparation != null) {
            preparation.future().cancel(true);
        }
        PendingSnapshotRestorePreview restorePreview = pendingSnapshotRestorePreview;
        pendingSnapshotRestorePreview = null;
        if (restorePreview != null) {
            restorePreview.future().cancel(true);
        }
        ExecutorService executor = snapshotCommitExecutor;
        snapshotCommitExecutor = null;
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    private static void processStartupSnapshotRecovery() {
        PlanetChunkSnapshotRecovery.RecoverySession session = startupSnapshotRecovery;
        if (session == null) {
            return;
        }
        try {
            PlanetChunkSnapshotRecovery.RecoveryProgress progress = session.tick();
            if (progress.complete()) {
                logSnapshotRecoveryFinished(progress);
                startupSnapshotRecovery = null;
            }
        } catch (RuntimeException failure) {
            session.cancel();
            startupSnapshotRecovery = null;
            LOGGER.error(
                    "Incremental snapshot recovery stopped. Unprocessed journal records will be retried "
                            + "on the next server start.",
                    failure
            );
        }
    }

    private static void cancelStartupSnapshotRecovery() {
        PlanetChunkSnapshotRecovery.RecoverySession session = startupSnapshotRecovery;
        startupSnapshotRecovery = null;
        if (session != null) {
            session.cancel();
        }
    }

    private static void logSnapshotRecoveryFinished(
            PlanetChunkSnapshotRecovery.RecoveryProgress progress
    ) {
        if (progress.discoveredRecords() == 0 && progress.rejectedRecords() == 0) {
            return;
        }
        LOGGER.info(
                "Automatic chunk snapshot recovery finished | discovered={} | processed={} | reconciled={} "
                        + "| already-consistent={} | rejected={} | worker-in-flight={} | buffered-events={} / {}",
                progress.discoveredRecords(), progress.processedRecords(), progress.reconciledRecords(),
                progress.alreadyConsistentRecords(), progress.rejectedRecords(), progress.workerInFlight(),
                progress.bufferedEvents(), progress.bufferCapacity()
        );
    }

    private static String getVersion() {
        return FabricLoader.getInstance()
                .getModContainer(MOD_ID)
                .orElseThrow(() -> new IllegalStateException("No Cube's Sky metadata is missing."))
                .getMetadata().getVersion().getFriendlyString();
    }

    private static void registerCommands(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("ncs")
                .then(CommandManager.literal("info").executes(context -> {
                    context.getSource().sendFeedback(
                            () -> Text.literal("No Cube's Sky v" + getVersion()
                                    + " | Minecraft 1.20.1 | Fabric | Flat square planets: prototype"),
                            false
                    );
                    return 1;
                }))
                .then(CommandManager.literal("worldgen").executes(context -> showWorldgen(context.getSource())))
                .then(CommandManager.literal("origin")
                        .executes(context -> showOriginConfiguration(context.getSource()))
                        .then(CommandManager.literal("preview")
                                .executes(context -> previewOriginRecenter(context.getSource())))
                        .then(CommandManager.literal("capture")
                                .executes(context -> captureOriginParticipants(context.getSource()))))
                .then(CommandManager.literal("universe")
                        .executes(context -> showUniverse(context.getSource()))
                        .then(CommandManager.literal("planet")
                                .executes(context -> showPrimaryPlanet(context.getSource())))
                        .then(CommandManager.literal("coordinates")
                                .executes(context -> showUniverseCoordinates(context.getSource())))
                        .then(CommandManager.literal("catalog")
                                .executes(context -> showUniverseCatalog(context.getSource())))
                        .then(CommandManager.literal("discoveries")
                                .executes(context -> showUniverseDiscoveries(context.getSource()))))
                .then(CommandManager.literal("storage")
                        .executes(context -> showPlanetChunkStorage(context.getSource()))
                        .then(CommandManager.literal("mapping")
                                .executes(context -> showActivePlanetChunkMapping(context.getSource())))
                        .then(CommandManager.literal("auto-capture")
                                .executes(context -> showAutomaticSnapshotCaptureStatus(context.getSource())))
                        .then(CommandManager.literal("snapshot")
                                .executes(context -> snapshotCurrentPlanetChunk(context.getSource())))
                        .then(CommandManager.literal("verify")
                                .executes(context -> verifyCurrentPlanetChunkSnapshot(context.getSource())))
                        .then(CommandManager.literal("recover")
                                .executes(context -> recoverCurrentPlanetChunkSnapshot(context.getSource())))
                        .then(CommandManager.literal("recovery")
                                .executes(context -> showStartupSnapshotRecovery(context.getSource())))
                        .then(CommandManager.literal("audit")
                                .executes(context -> auditPlanetChunkSnapshotArchive(context.getSource())))
                        .then(CommandManager.literal("reconcile-preview")
                                .executes(context -> previewPlanetChunkSnapshotManifest(context.getSource())))
                        .then(CommandManager.literal("restore-preview")
                                .executes(context -> previewCurrentPlanetChunkSnapshotRestore(context.getSource())))
                        .then(CommandManager.literal("prepare-restore")
                                .executes(context -> prepareCurrentPlanetChunkSnapshot(context.getSource())))
                        .then(CommandManager.literal("restore-plan")
                                .executes(context -> createCurrentPlanetChunkRestorePlan(context.getSource())))
                        .then(CommandManager.literal("restore-plan-status")
                                .executes(context -> showCurrentPlanetChunkRestorePlan(context.getSource())))
                        .then(CommandManager.literal("restore-backup")
                                .executes(context -> captureCurrentPlanetChunkRestoreBackup(context.getSource())))
                        .then(CommandManager.literal("restore-backup-status")
                                .executes(context -> showCurrentPlanetChunkRestoreBackup(context.getSource())))
                        .then(CommandManager.literal("restore-preflight")
                                .executes(context -> preflightCurrentPlanetChunkRestore(context.getSource())))
                        .then(CommandManager.literal("restore-arm")
                                .executes(context -> armCurrentPlanetChunkRestore(context.getSource())))
                        .then(CommandManager.literal("restore-recovery-preview")
                                .executes(context -> previewCurrentPlanetChunkRestoreRecovery(context.getSource())))
                        .then(CommandManager.literal("register")
                                .executes(context -> registerCurrentPlanetChunk(context.getSource())))
                        .then(CommandManager.literal("unregister")
                                .executes(context -> unregisterCurrentPlanetChunk(context.getSource())))));
    }

    private static int showUniverse(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        Universe.Galaxy galaxy = universe.primaryGalaxy();
        Universe.StarSystem system = universe.primarySystem();
        Universe.Planet planet = universe.primaryPlanet();
        String message = "Universe: " + universe.name()
                + " | id=" + universe.id()
                + " | galaxies=" + universe.galaxies().size()
                + " | primary system=" + system.name()
                + " | planets=" + system.planets().size()
                + " | primary planet=" + planet.name()
                + " | world-seed-derived catalogue";
        source.sendFeedback(() -> Text.literal(message), false);
        return 1;
    }

    private static int showPrimaryPlanet(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        UniverseSavedData savedData = UniverseSavedData.get(player.getServerWorld());
        Universe universe = savedData.universe();
        Universe.Planet planet = universe.primaryPlanet();
        var generator = player.getServerWorld().getChunkManager().getChunkGenerator();
        boolean nativeGenerator = generator instanceof SquarePlanetChunkGenerator;
        boolean worldgenSeedMatches = nativeGenerator
                && savedData.matchesActivePlanetSeed(((SquarePlanetChunkGenerator) generator).getPlanetSeed());
        int regionCount = planet.sectors().stream().mapToInt(sector -> sector.regions().size()).sum();
        String message = "Planet: " + planet.name()
                + " | id=" + planet.id()
                + " | seed=" + planet.seed()
                + " | size=" + planet.size()
                + " | profile=" + planet.generatorProfile()
                + " | moons=" + planet.moons().size()
                + " | sectors=" + planet.sectors().size()
                + " | regions=" + regionCount
                + " | native-worldgen=" + nativeGenerator
                + " | worldgen-seed-match=" + worldgenSeedMatches
                + " | orbit-unit=AU";
        source.sendFeedback(() -> Text.literal(message), false);
        return 1;
    }

    private static int showUniverseCoordinates(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        Universe.Planet planet = universe.primaryPlanet();
        BlockPos minecraftPosition = player.getBlockPos();
        PlanetLocalPosition local = PlanetCoordinateMapper.fromMinecraftBlock(
                minecraftPosition.getX(),
                minecraftPosition.getY(),
                minecraftPosition.getZ(),
                planet.size()
        );
        PlanetGridAddress address = PlanetCoordinateMapper.addressOf(local);
        MinecraftBlockPosition nearestBlock = PlanetCoordinateMapper.toNearestMinecraftBlock(
                local,
                minecraftPosition.getX(),
                minecraftPosition.getY(),
                minecraftPosition.getZ()
        );
        UniversePosition global = universe.primaryPlanetUniversePosition();

        String message = String.format(
                Locale.ROOT,
                "Planet coordinates | minecraft=(%d,%d,%d) | local=(%d,%d,%d)/%d"
                        + " | nearest-copy=(%d,%d,%d) | sector=(%d,%d) region=(%d,%d)"
                        + " | universe=(%.9f,%.9f,%.9f) ly",
                minecraftPosition.getX(), minecraftPosition.getY(), minecraftPosition.getZ(),
                local.x(), local.y(), local.z(), local.planetSize(),
                nearestBlock.x(), nearestBlock.y(), nearestBlock.z(),
                address.sectorX(), address.sectorZ(), address.regionX(), address.regionZ(),
                global.xLightYears(), global.yLightYears(), global.zLightYears()
        );
        source.sendFeedback(() -> Text.literal(message), false);
        return 1;
    }

    private static int showUniverseCatalog(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        int bodies = 0;
        source.sendFeedback(
                () -> Text.literal("Universe catalogue: " + universe.name() + " | galaxies="
                        + universe.galaxies().size() + " | schema=" + universe.schemaVersion()),
                false
        );
        for (Universe.Galaxy galaxy : universe.galaxies()) {
            source.sendFeedback(() -> Text.literal("Galaxy: " + galaxy.name() + " | id=" + galaxy.id()
                    + " | systems=" + galaxy.starSystems().size()), false);
            for (Universe.StarSystem system : galaxy.starSystems()) {
                source.sendFeedback(() -> Text.literal("  System: " + system.name()
                        + " | star=" + system.primaryStar().name()
                        + " | planets=" + system.planets().size()
                        + " | offset=(" + system.position().xLightYears()
                        + "," + system.position().yLightYears()
                        + "," + system.position().zLightYears() + ") ly"), false);
                for (Universe.Planet planet : system.planets()) {
                    bodies++;
                    source.sendFeedback(() -> Text.literal("    Planet: " + planet.name()
                            + " | id=" + planet.id()
                            + " | size=" + planet.size()
                            + " | moons=" + planet.moons().size()
                            + " | seed=" + planet.seed()), false);
                    bodies += planet.moons().size();
                    for (Universe.Moon moon : planet.moons()) {
                        source.sendFeedback(() -> Text.literal("      Moon: " + moon.name()
                                + " | id=" + moon.id()
                                + " | seed=" + moon.seed()), false);
                    }
                }
            }
        }
        int bodyCount = bodies;
        source.sendFeedback(() -> Text.literal("Catalogue entries listed: " + bodyCount), false);
        return 1;
    }


    /**
     * Records first contact with the active prototype planet and each registered
     * surface region. Repeated ticks do not overwrite first-visit timestamps.
     */
    private static void trackExploration(ServerWorld world) {
        if (!World.OVERWORLD.equals(world.getRegistryKey())
                || !(world.getChunkManager().getChunkGenerator() instanceof SquarePlanetChunkGenerator)) {
            return;
        }

        Universe universe = UniverseSavedData.get(world).universe();
        Universe.Planet planet = universe.primaryPlanet();
        ExplorationProgressSavedData progressData = ExplorationProgressSavedData.get(world);
        long visitedAt = System.currentTimeMillis();

        for (ServerPlayerEntity player : world.getPlayers()) {
            BlockPos position = player.getBlockPos();
            PlanetLocalPosition local = PlanetCoordinateMapper.fromMinecraftBlock(
                    position.getX(), position.getY(), position.getZ(), planet.size()
            );
            PlanetGridAddress address = PlanetCoordinateMapper.addressOf(local);

            if (progressData.discoverBody(player.getUuid(), universe.id(), planet.id(), visitedAt)) {
                player.sendMessage(Text.literal("New discovery: " + planet.name()), false);
            }

            planet.regionAt(address).ifPresent(region -> {
                if (progressData.exploreRegion(player.getUuid(), universe.id(), region.id(), visitedAt)) {
                    player.sendMessage(Text.literal(
                            "New region explored: sector (" + address.sectorX() + "," + address.sectorZ()
                                    + "), region (" + address.regionX() + "," + address.regionZ() + ")"
                    ), false);
                }
            });
        }
    }

    private static int showUniverseDiscoveries(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        ExplorationProgress progress = ExplorationProgressSavedData.get(player.getServerWorld())
                .getProgress(player.getUuid(), universe.id());

        int totalBodies = 0;
        int discoveredBodies = 0;
        int totalRegions = 0;
        int exploredRegions = progress.exploredRegions().size();
        for (Universe.Galaxy galaxy : universe.galaxies()) {
            for (Universe.StarSystem system : galaxy.starSystems()) {
                for (Universe.Planet planet : system.planets()) {
                    totalBodies++;
                    if (progress.hasDiscoveredBody(planet.id())) {
                        discoveredBodies++;
                    }
                    for (Universe.Moon moon : planet.moons()) {
                        totalBodies++;
                        if (progress.hasDiscoveredBody(moon.id())) {
                            discoveredBodies++;
                        }
                    }
                    for (Universe.Sector sector : planet.sectors()) {
                        totalRegions += sector.regions().size();
                    }
                }
            }
        }

        int finalTotalBodies = totalBodies;
        int finalDiscoveredBodies = discoveredBodies;
        int finalTotalRegions = totalRegions;
        source.sendFeedback(() -> Text.literal(
                "Discovery journal | universe=" + universe.name()
                        + " | celestial-bodies=" + finalDiscoveredBodies + "/" + finalTotalBodies
                        + " | explored-regions=" + exploredRegions + "/" + finalTotalRegions
        ), false);
        return 1;
    }


    private static FloatingOriginSavedData getFloatingOriginData(ServerWorld world) {
        Universe universe = UniverseSavedData.get(world).universe();
        return FloatingOriginSavedData.get(world, universe);
    }

    private static int showOriginConfiguration(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        FloatingOriginSavedData saved = getFloatingOriginData(player.getServerWorld());
        OriginManager manager = saved.createManager();
        OriginTelemetry telemetry = saved.telemetry();
        source.sendFeedback(() -> Text.literal(
                "Floating-origin framework | blocks-per-light-year="
                        + CoordinateTransform.DEFAULT_BLOCKS_PER_LIGHT_YEAR
                        + " | recenter-threshold=" + manager.recenterThresholdBlocks()
                        + " blocks per axis | alignment-grid=" + manager.alignmentGridBlocks()
                        + " blocks | logical-position-preserving=true"
                        + " | world-repositioning=not-active"
        ), false);
        source.sendFeedback(() -> Text.literal(
                "Persistent frame | universe=" + saved.universeId()
                        + " | previews=" + telemetry.previewCount()
                        + " | max-axis-seen=" + String.format(Locale.ROOT, "%.3f", telemetry.maximumAxisOffsetBlocks())
                        + " | max-roundtrip-error=" + String.format(Locale.ROOT, "%.12f", telemetry.maximumRoundTripErrorBlocks())
                        + " blocks"
        ), false);
        source.sendFeedback(() -> Text.literal(
                "Use /ncs origin preview to record a safe coordinate-frame proposal. "
                        + "This diagnostic does not move entities, chunks or blocks."
        ), false);
        return 1;
    }

    private static int previewOriginRecenter(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        FloatingOriginSavedData saved = getFloatingOriginData(player.getServerWorld());
        OriginManager manager = saved.createManager();
        LocalSpacePosition localPosition = new LocalSpacePosition(
                player.getX(), player.getY(), player.getZ()
        );
        var plan = manager.previewRecenter(localPosition);
        OriginTelemetry telemetry = saved.recordPreview(
                player.getUuid(), localPosition, plan, System.currentTimeMillis()
        );

        if (plan.isEmpty()) {
            source.sendFeedback(() -> Text.literal(String.format(
                    Locale.ROOT,
                    "Origin preview | no shift required | local=(%.3f,%.3f,%.3f)"
                            + " | max-axis-offset=%.3f/%.0f blocks",
                    localPosition.x(), localPosition.y(), localPosition.z(),
                    localPosition.maximumAbsoluteComponent(), manager.recenterThresholdBlocks()
            )), false);
            source.sendFeedback(() -> Text.literal(String.format(
                    Locale.ROOT,
                    "Telemetry saved | preview-count=%d | roundtrip-error=%.12f blocks",
                    telemetry.previewCount(), telemetry.maximumRoundTripErrorBlocks()
            )), false);
            return 1;
        }

        OriginManager.RecenterPlan recenterPlan = plan.orElseThrow();
        UniversePosition preserved = recenterPlan.preservedUniversePosition();
        source.sendFeedback(() -> Text.literal(String.format(
                Locale.ROOT,
                "Origin preview | shift=(%.3f,%.3f,%.3f) blocks"
                        + " | new-local=(%.3f,%.3f,%.3f)"
                        + " | preserved-universe=(%.12f,%.12f,%.12f) ly",
                recenterPlan.localShift().x(), recenterPlan.localShift().y(), recenterPlan.localShift().z(),
                recenterPlan.referenceAfter().x(), recenterPlan.referenceAfter().y(), recenterPlan.referenceAfter().z(),
                preserved.xLightYears(), preserved.yLightYears(), preserved.zLightYears()
        )), false);
        source.sendFeedback(() -> Text.literal(String.format(
                Locale.ROOT,
                "Telemetry saved | preview-count=%d | max-axis-seen=%.3f"
                        + " | roundtrip-error=%.12f blocks",
                telemetry.previewCount(), telemetry.maximumAxisOffsetBlocks(),
                telemetry.maximumRoundTripErrorBlocks()
        )), false);
        source.sendFeedback(() -> Text.literal(
                "Preview only: no entities, chunks, blocks, velocity, passengers or player state were moved."
        ), false);
        return 1;
    }

    private static int captureOriginParticipants(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        if (!World.OVERWORLD.equals(world.getRegistryKey())) {
            source.sendError(Text.literal("Origin capture currently supports the Overworld only."));
            return 0;
        }

        FloatingOriginSavedData saved = getFloatingOriginData(world);
        ServerWorldRebaseCapture.Capture capture;
        try {
            capture = ServerWorldRebaseCapture.capture(world);
        } catch (IllegalStateException captureFailure) {
            source.sendError(Text.literal("Origin capture rejected: " + captureFailure.getMessage()));
            return 0;
        }

        source.sendFeedback(() -> Text.literal(
                "Server entity capture | dimension=" + capture.dimensionId()
                        + " | participants=" + capture.participants().size()
                        + " | players=" + capture.playerCount()
                        + " | mounted-participants=" + capture.mountedParticipantCount()
                        + " | server-thread=true"
        ), false);

        LocalSpacePosition referencePosition = new LocalSpacePosition(
                player.getX(), player.getY(), player.getZ()
        );
        OriginManager manager = saved.createManager();
        var framePlan = manager.previewRecenter(referencePosition);
        if (framePlan.isEmpty()) {
            source.sendFeedback(() -> Text.literal(
                    "Rebase preflight | no shift required | current frame remains active."
            ), false);
            source.sendFeedback(() -> Text.literal(
                    "Capture only: no entity, chunk, block or client state was changed."
            ), false);
            return 1;
        }

        RebaseBatchPlan batch;
        try {
            batch = RebaseCoordinator.prepare(
                    UUID.randomUUID(),
                    capture.capturedAtMillis(),
                    saved.transform(),
                    framePlan.orElseThrow(),
                    player.getUuid(),
                    capture.participants()
            );
        } catch (IllegalArgumentException | IllegalStateException planFailure) {
            source.sendError(Text.literal("Rebase preflight rejected: " + planFailure.getMessage()));
            return 0;
        }

        source.sendFeedback(() -> Text.literal(String.format(
                Locale.ROOT,
                "Rebase preflight | batch=%s | participants=%d"
                        + " | shift=(%.3f,%.3f,%.3f) blocks",
                batch.transactionId(),
                batch.participantsBefore().size(),
                batch.localShift().x(), batch.localShift().y(), batch.localShift().z()
        )), false);
        source.sendFeedback(() -> Text.literal(
                "Prepared only: no entities, chunks, blocks, velocity, passengers or clients were moved."
        ), false);
        return 1;
    }

    private static PlanetChunkManifestSavedData getPlanetChunkManifestData(ServerWorld world) {
        Universe universe = UniverseSavedData.get(world).universe();
        return PlanetChunkManifestSavedData.get(world, universe);
    }

    private static boolean requireOverworldStoragePlayer(ServerCommandSource source, ServerPlayerEntity player) {
        if (!World.OVERWORLD.equals(player.getServerWorld().getRegistryKey())) {
            source.sendError(Text.literal("Planet chunk manifest commands currently support the Overworld only."));
            return false;
        }
        return true;
    }

    private static PlanetChunkLifecycleIndex getPlanetChunkLifecycleIndex(ServerWorld world) {
        if (!World.OVERWORLD.equals(world.getRegistryKey())
                || !(world.getChunkManager().getChunkGenerator() instanceof SquarePlanetChunkGenerator)) {
            return null;
        }
        return ACTIVE_PLANET_CHUNK_INDEXES.computeIfAbsent(world, ignored -> {
            Universe universe = UniverseSavedData.get(world).universe();
            return new PlanetChunkLifecycleIndex(universe.id(), universe.primaryPlanet().id());
        });
    }

    private static void trackPlanetChunkLoaded(
            ServerWorld world, net.minecraft.world.chunk.WorldChunk chunk
    ) {
        PlanetChunkLifecycleIndex lifecycle = getPlanetChunkLifecycleIndex(world);
        if (lifecycle == null) {
            return;
        }
        int chunkX = chunk.getPos().x;
        int chunkZ = chunk.getPos().z;
        try {
            // Until physical remapping exists, logical and temporary coordinates are identical.
            lifecycle.onChunkLoaded(chunkX, chunkZ, chunkX, chunkZ);
        } catch (IllegalStateException collision) {
            LOGGER.error("Unable to bind loaded planet chunk ({}, {}) to its runtime slot.",
                    chunkX, chunkZ, collision);
        }
    }

    private static void trackPlanetChunkUnloaded(
            ServerWorld world, net.minecraft.world.chunk.WorldChunk chunk
    ) {
        PlanetChunkLifecycleIndex lifecycle = ACTIVE_PLANET_CHUNK_INDEXES.get(world);
        if (lifecycle == null) {
            return;
        }
        int chunkX = chunk.getPos().x;
        int chunkZ = chunk.getPos().z;
        captureRegisteredPlanetChunkOnUnload(world, chunk);
        boolean removed = lifecycle.onChunkUnloaded(chunkX, chunkZ, chunkX, chunkZ);
        if (!removed) {
            LOGGER.debug("Ignoring stale or unmatched chunk unload callback for ({}, {}).", chunkX, chunkZ);
        }
    }

    private static void captureRegisteredPlanetChunkOnUnload(ServerWorld world, WorldChunk chunk) {
        try {
            if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
                return;
            }
            if (hasPendingNonAutomaticSnapshotDiskOperation()) {
                return;
            }

            ExecutorService executor = snapshotCommitExecutor;
            if (executor == null || executor.isShutdown()) {
                return;
            }

            Universe universe = UniverseSavedData.get(world).universe();
            var planet = universe.primaryPlanet();
            int chunkX = chunk.getPos().x;
            int chunkZ = chunk.getPos().z;
            PlanetChunkManifestSavedData manifestData = PlanetChunkManifestSavedData.get(world, universe);
            if (!manifestData.manifest().contains(planet.id(), chunkX, chunkZ)) {
                return;
            }

            PlanetChunkAddress address = new PlanetChunkAddress(universe.id(), planet.id(), chunkX, chunkZ);
            PlanetChunkSnapshotQueue.ReservationResult reservation = AUTOMATIC_SNAPSHOT_QUEUE.tryReserve(address);
            if (reservation == PlanetChunkSnapshotQueue.ReservationResult.ALREADY_PENDING) {
                LOGGER.debug("Skipping duplicate automatic chunk snapshot for {}.", address);
                return;
            }
            if (reservation == PlanetChunkSnapshotQueue.ReservationResult.CAPACITY_REACHED) {
                LOGGER.warn(
                        "Automatic snapshot queue is full ({}/{}); skipping archive capture for {}. "
                                + "Vanilla chunk saving remains enabled.",
                        AUTOMATIC_SNAPSHOT_QUEUE.pendingCount(), AUTOMATIC_SNAPSHOT_QUEUE.capacity(), address
                );
                return;
            }

            try {
                // Fabric guarantees the unloading chunk is still present during this callback.
                // Minecraft NBT serialization stays on this thread; only durable filesystem work is queued.
                byte[] compressedNbt = ServerWorldChunkPayloadCapture.capture(world, chunk);
                long capturedAtMillis = System.currentTimeMillis();
                PlanetChunkSnapshotJournal.SnapshotRecord record = new PlanetChunkSnapshotJournal.SnapshotRecord(
                        address,
                        chunkX,
                        chunkZ,
                        capturedAtMillis,
                        compressedNbt.length,
                        PlanetChunkSnapshotJournal.sha256Hex(compressedNbt)
                );
                var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                        .resolve("no-cubes-sky").resolve("planet-chunks");
                Future<PlanetChunkPayloadStore.Receipt> future = executor.submit(
                        () -> PlanetChunkSnapshotCommitter.commit(archiveRoot, universe.id(), record, compressedNbt)
                );
                pendingAutomaticSnapshots.addLast(
                        new PendingAutomaticSnapshot(future, address, planet.name())
                );
                LOGGER.debug(
                        "Automatic chunk snapshot captured | planet={} | chunk=({}, {}) | payload={} bytes | pending={}/{}",
                        planet.name(), chunkX, chunkZ, compressedNbt.length,
                        AUTOMATIC_SNAPSHOT_QUEUE.pendingCount(), AUTOMATIC_SNAPSHOT_QUEUE.capacity()
                );
            } catch (IOException | RuntimeException failure) {
                AUTOMATIC_SNAPSHOT_QUEUE.release(address);
                LOGGER.warn("Unable to queue automatic chunk snapshot for {}. Vanilla chunk saving remains enabled.",
                        address, failure);
            }
        } catch (RuntimeException failure) {
            LOGGER.error("Automatic snapshot unload callback failed. Vanilla chunk saving remains enabled.", failure);
        }
    }

    private static int showAutomaticSnapshotCaptureStatus(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        ServerWorld world = player.getServerWorld();
        if (!(world.getChunkManager().getChunkGenerator() instanceof SquarePlanetChunkGenerator)) {
            source.sendError(Text.literal(
                    "Automatic planet chunk capture requires the native square-planet generator."
            ));
            return 0;
        }
        Universe universe = UniverseSavedData.get(world).universe();
        long registered = PlanetChunkManifestSavedData.get(world, universe).manifest()
                .countForPlanet(universe.primaryPlanet().id());
        boolean recovering = startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete();
        source.sendFeedback(() -> Text.literal(
                "Automatic chunk snapshots | enabled=true"
                        + " | trigger=chunk-unload"
                        + " | scope=manifest-registered-only"
                        + " | registered=" + registered
                        + " | pending=" + AUTOMATIC_SNAPSHOT_QUEUE.pendingCount()
                        + "/" + AUTOMATIC_SNAPSHOT_QUEUE.capacity()
                        + " | startup-recovery=" + (recovering ? "active" : "idle")
                        + " | serialization=server-thread"
                        + " | disk-commit=bounded-worker"
                        + " | restore=false"
        ), false);
        return 1;
    }

    private static int showActivePlanetChunkMapping(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        ServerWorld world = player.getServerWorld();
        if (!(world.getChunkManager().getChunkGenerator() instanceof SquarePlanetChunkGenerator)) {
            source.sendError(Text.literal(
                    "Runtime planet chunk mapping is available only with the native square-planet generator."
            ));
            return 0;
        }
        PlanetChunkLifecycleIndex lifecycle = ACTIVE_PLANET_CHUNK_INDEXES.get(world);
        if (lifecycle == null) {
            source.sendFeedback(() -> Text.literal(
                    "Planet chunk runtime mapping | active-chunks=0 | revision=0 | initialized=false"
                            + " | physical-remapping=false | persistent=false"
            ), false);
            return 1;
        }
        source.sendFeedback(() -> Text.literal(
                "Planet chunk runtime mapping"
                        + " | universe=" + lifecycle.universeId()
                        + " | planet=" + lifecycle.planetId()
                        + " | active-chunks=" + lifecycle.activeChunkCount()
                        + " | revision=" + lifecycle.revision()
                        + " | physical-remapping=false"
                        + " | persistent=false"
        ), false);
        return 1;
    }

    private static int showPlanetChunkStorage(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        var planet = universe.primaryPlanet();
        var manifest = getPlanetChunkManifestData(player.getServerWorld()).manifest();
        source.sendFeedback(() -> Text.literal(
                "Planet chunk manifest | universe=" + universe.id()
                        + " | primary-planet=" + planet.name()
                        + " | chunks=" + manifest.countForPlanet(planet.id())
                        + " | all-planets=" + manifest.chunks().size()
                        + " | revision=" + manifest.revision()
                        + " | persisted=true | payload-archive=manual-snapshot"
        ), false);
        return 1;
    }

    private static PlanetChunkPayloadStore getPlanetChunkPayloadStore(ServerWorld world, UUID universeId) {
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky")
                .resolve("planet-chunks");
        return new PlanetChunkPayloadStore(archiveRoot, universeId);
    }

    private static PlanetChunkAddress getCurrentPlanetChunkAddress(
            ServerPlayerEntity player,
            Universe universe
    ) {
        BlockPos position = player.getBlockPos();
        int chunkX = Math.floorDiv(position.getX(), 16);
        int chunkZ = Math.floorDiv(position.getZ(), 16);
        return new PlanetChunkAddress(universe.id(), universe.primaryPlanet().id(), chunkX, chunkZ);
    }

    private static PlanetChunkSnapshotJournal getPlanetChunkSnapshotJournal(
            ServerWorld world,
            UUID universeId
    ) {
        var journalRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky")
                .resolve("planet-chunks");
        return new PlanetChunkSnapshotJournal(journalRoot, universeId);
    }

    private static int snapshotCurrentPlanetChunk(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal(
                    "Wait until startup snapshot recovery finishes before starting a new snapshot commit."
            ));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal(
                    "A chunk snapshot disk operation is already in progress. Wait for it to finish before starting another."
            ));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot disk worker is not available yet. Try again after server startup."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        try {
            // Minecraft chunk serialization stays on the server thread; only filesystem I/O is offloaded.
            byte[] compressedNbt = ServerWorldChunkPayloadCapture.capture(
                    world, address.chunkX(), address.chunkZ()
            );
            long capturedAtMillis = System.currentTimeMillis();
            String payloadSha256 = PlanetChunkSnapshotJournal.sha256Hex(compressedNbt);
            PlanetChunkSnapshotJournal.SnapshotRecord record = new PlanetChunkSnapshotJournal.SnapshotRecord(
                    address,
                    address.chunkX(),
                    address.chunkZ(),
                    capturedAtMillis,
                    compressedNbt.length,
                    payloadSha256
            );
            var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                    .resolve("no-cubes-sky").resolve("planet-chunks");
            Future<PlanetChunkPayloadStore.Receipt> future = executor.submit(
                    () -> PlanetChunkSnapshotCommitter.commit(archiveRoot, universe.id(), record, compressedNbt)
            );
            pendingSnapshotCommit = new PendingSnapshotCommit(
                    future, world, universe, address, universe.primaryPlanet().name(), player.getUuid()
            );
            source.sendFeedback(() -> Text.literal(
                    "Chunk snapshot captured | planet=" + universe.primaryPlanet().name()
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | payload=" + compressedNbt.length + " bytes"
                            + " | disk-commit=queued-asynchronously"
                            + " | manifest=awaiting-server-thread-commit"
            ), false);
            return 1;
        } catch (IOException | RuntimeException failure) {
            source.sendError(Text.literal(
                    "Chunk snapshot could not be captured or queued. No manifest change was made. Cause: "
                            + failure.getMessage()
            ));
            return 0;
        }
    }

    private static int recoverCurrentPlanetChunkSnapshot(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal(
                    "Wait until startup snapshot recovery finishes before running manual recovery."
            ));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal(
                    "Another snapshot disk operation is already in progress. Wait for it to finish first."
            ));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot disk worker is not available yet. Try again after server startup."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky").resolve("planet-chunks");
        try {
            Future<Optional<SnapshotPayloadVerifier.VerificationResult>> future = executor.submit(
                    () -> PlanetChunkSnapshotRecoveryVerifier.verify(archiveRoot, address)
            );
            pendingSnapshotRecovery = new PendingSnapshotRecovery(
                    future, world, universe, address, universe.primaryPlanet().name(), player.getUuid()
            );
            source.sendFeedback(() -> Text.literal(
                    "Manual snapshot recovery queued asynchronously"
                            + " | planet=" + universe.primaryPlanet().name()
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | journal-and-payload-verification=queued"
                            + " | manifest-update=awaiting-verification"
            ), false);
            return 1;
        } catch (RuntimeException failure) {
            source.sendError(Text.literal(
                    "Manual snapshot recovery could not be queued. Cause: " + failure.getMessage()
            ));
            return 0;
        }
    }


    private static int createCurrentPlanetChunkRestorePlan(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (!(player.getServerWorld().getChunkManager().getChunkGenerator() instanceof SquarePlanetChunkGenerator)) {
            source.sendError(Text.literal("Restore planning requires the native square-planet generator."));
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal("Wait until startup snapshot recovery finishes before creating a restore plan."));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal("Another snapshot disk operation is already in progress."));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot storage worker is not available yet."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky").resolve("planet-chunks");
        try {
            Future<PlanetChunkRestorePlanner.PlanResult> future =
                    executor.submit(() -> PlanetChunkRestorePlanner.create(archiveRoot, address));
            pendingSnapshotRestorePlan = new PendingSnapshotRestorePlan(
                    future, world, address, universe.primaryPlanet().name(), player.getUuid());
            source.sendFeedback(() -> Text.literal(
                    "Chunk restore plan validation queued"
                            + " | planet=" + universe.primaryPlanet().name()
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | source-and-prepared-provenance=checking"
                            + " | world-mutation=false"
            ), false);
            return 1;
        } catch (RuntimeException failure) {
            source.sendError(Text.literal("Restore plan could not be queued. Cause: " + failure.getMessage()));
            return 0;
        }
    }

    private static int showCurrentPlanetChunkRestorePlan(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal("Wait until startup snapshot recovery finishes before checking restore-plan status."));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal("Another snapshot disk operation is already in progress."));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot storage worker is not available yet."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky").resolve("planet-chunks");
        try {
            Future<Optional<PlanetChunkRestoreTransactionJournal.TransactionRecord>> future =
                    executor.submit(() -> PlanetChunkRestorePlanner.status(archiveRoot, address));
            pendingSnapshotRestorePlanStatus = new PendingSnapshotRestorePlanStatus(
                    future, world, address, player.getUuid());
            source.sendFeedback(() -> Text.literal(
                    "Chunk restore transaction status queued"
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | disk-read=queued"
            ), false);
            return 1;
        } catch (RuntimeException failure) {
            source.sendError(Text.literal("Restore transaction status could not be queued. Cause: "
                    + failure.getMessage()));
            return 0;
        }
    }

    private static void processPendingSnapshotRestorePlan() {
        PendingSnapshotRestorePlan pending = pendingSnapshotRestorePlan;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotRestorePlan = null;
        try {
            PlanetChunkRestorePlanner.PlanResult result = pending.future().get();
            var transaction = result.transaction();
            String message = "Chunk restore plan created"
                    + " | transaction=" + transaction.transactionId()
                    + " | state=" + transaction.state()
                    + " | planet=" + pending.planetName()
                    + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                    + " | data-version=" + result.sourceDataVersion() + "->" + result.preparedDataVersion()
                    + " | source-file=" + result.sourceFileBytes() + " bytes"
                    + " | prepared-file=" + result.preparedFileBytes() + " bytes"
                    + " | journal=" + result.journalFile()
                    + " | restore-applied=false";
            ServerPlayerEntity player = pending.world().getServer()
                    .getPlayerManager().getPlayer(pending.playerId());
            if (player != null) {
                player.sendMessage(Text.literal(message), false);
            } else {
                LOGGER.info("{}", message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            notifySnapshotRestorePlanFailure(pending, "Result collection was interrupted.");
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.warn("Chunk restore plan validation failed for {}.",
                    pending.address(), cause == null ? failure : cause);
            notifySnapshotRestorePlanFailure(pending,
                    reason == null ? "Unknown restore plan error." : reason);
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to collect chunk restore plan result.", failure);
            notifySnapshotRestorePlanFailure(pending,
                    failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
        }
    }

    private static void notifySnapshotRestorePlanFailure(PendingSnapshotRestorePlan pending, String reason) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        String message = "Chunk restore plan rejected"
                + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                + " | cause=" + reason
                + " | world-mutation=false";
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        } else {
            LOGGER.warn("{}", message);
        }
    }

    private static void processPendingSnapshotRestorePlanStatus() {
        PendingSnapshotRestorePlanStatus pending = pendingSnapshotRestorePlanStatus;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotRestorePlanStatus = null;
        try {
            Optional<PlanetChunkRestoreTransactionJournal.TransactionRecord> optional = pending.future().get();
            String message;
            if (optional.isEmpty()) {
                message = "Chunk restore transaction | status=not-found"
                        + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")";
            } else {
                var record = optional.orElseThrow();
                message = "Chunk restore transaction"
                        + " | transaction=" + record.transactionId()
                        + " | state=" + record.state()
                        + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                        + " | data-version=" + record.sourceDataVersion() + "->" + record.targetDataVersion()
                        + " | prepared-sha256=" + record.preparedSha256()
                        + " | source-sha256=" + record.sourceSnapshotSha256()
                        + " | updated-at=" + record.updatedAtMillis()
                        + " | restore-applied=false";
            }
            ServerPlayerEntity player = pending.world().getServer()
                    .getPlayerManager().getPlayer(pending.playerId());
            if (player != null) {
                player.sendMessage(Text.literal(message), false);
            } else {
                LOGGER.info("{}", message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            notifySnapshotRestorePlanStatusFailure(pending, "Result collection was interrupted.");
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.warn("Chunk restore transaction status read failed for {}.",
                    pending.address(), cause == null ? failure : cause);
            notifySnapshotRestorePlanStatusFailure(pending,
                    reason == null ? "Unknown restore transaction status error." : reason);
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to collect chunk restore transaction status.", failure);
            notifySnapshotRestorePlanStatusFailure(pending,
                    failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
        }
    }

    private static void notifySnapshotRestorePlanStatusFailure(
            PendingSnapshotRestorePlanStatus pending, String reason
    ) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        String message = "Chunk restore transaction status unavailable"
                + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                + " | cause=" + reason;
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        } else {
            LOGGER.warn("{}", message);
        }
    }




    private static int armCurrentPlanetChunkRestore(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (!(player.getServerWorld().getChunkManager().getChunkGenerator() instanceof SquarePlanetChunkGenerator)) {
            source.sendError(Text.literal("Restore authorization requires the native square-planet generator."));
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal("Wait until startup snapshot recovery finishes before authorizing restore."));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal("Another snapshot disk operation is already in progress."));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot storage worker is not available yet."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky").resolve("planet-chunks");
        try {
            Future<PlanetChunkRestoreArmer.ArmResult> future =
                    executor.submit(() -> PlanetChunkRestoreArmer.arm(archiveRoot, address));
            pendingSnapshotRestoreArm = new PendingSnapshotRestoreArm(
                    future, world, address, player.getUuid());
            source.sendFeedback(() -> Text.literal(
                    "Chunk restore authorization queued"
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | full-preflight=required"
                            + " | world-mutation=false"
                            + " | next-state=READY_TO_APPLY"
            ), false);
            return 1;
        } catch (RuntimeException failure) {
            source.sendError(Text.literal("Chunk restore authorization could not be queued. Cause: "
                    + failure.getMessage()));
            return 0;
        }
    }

    private static void processPendingSnapshotRestoreArm() {
        PendingSnapshotRestoreArm pending = pendingSnapshotRestoreArm;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotRestoreArm = null;
        try {
            PlanetChunkRestoreArmer.ArmResult result = pending.future().get();
            var transaction = result.transaction();
            var preflight = result.preflight();
            String message = "Chunk restore authorized"
                    + " | transaction=" + transaction.transactionId()
                    + " | state=" + transaction.state()
                    + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                    + " | data-version=" + transaction.sourceDataVersion() + "->" + transaction.targetDataVersion()
                    + " | source-sha256=" + preflight.sourceSha256()
                    + " | prepared-sha256=" + preflight.preparedSha256()
                    + " | backup-sha256=" + preflight.backupSha256()
                    + " | artifacts=verified"
                    + " | world-mutation=false"
                    + " | restore-applied=false";
            ServerPlayerEntity player = pending.world().getServer()
                    .getPlayerManager().getPlayer(pending.playerId());
            if (player != null) {
                player.sendMessage(Text.literal(message), false);
            } else {
                LOGGER.info("{}", message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            notifySnapshotRestoreArmFailure(pending, "Result collection was interrupted.");
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.warn("Chunk restore authorization rejected for {}.",
                    pending.address(), cause == null ? failure : cause);
            notifySnapshotRestoreArmFailure(pending,
                    reason == null ? "Unknown restore authorization error." : reason);
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to collect chunk restore authorization result.", failure);
            notifySnapshotRestoreArmFailure(pending,
                    failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
        }
    }

    private static void notifySnapshotRestoreArmFailure(PendingSnapshotRestoreArm pending, String reason) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        String message = "Chunk restore authorization rejected"
                + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                + " | cause=" + reason
                + " | world-mutation=false"
                + " | restore-applied=false";
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        } else {
            LOGGER.warn("{}", message);
        }
    }


    private static int previewCurrentPlanetChunkRestoreRecovery(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal("Wait until startup snapshot recovery finishes before previewing restore recovery."));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal("Another snapshot disk operation is already in progress."));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot storage worker is not available yet."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky").resolve("planet-chunks");
        try {
            Future<PlanetChunkRestoreRecoveryPreview.RecoveryResult> future =
                    executor.submit(() -> PlanetChunkRestoreRecoveryPreview.inspect(archiveRoot, address));
            pendingSnapshotRestoreRecoveryPreview = new PendingSnapshotRestoreRecoveryPreview(
                    future, world, address, player.getUuid());
            source.sendFeedback(() -> Text.literal(
                    "Chunk restore recovery preview queued"
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | read-only=true"
                            + " | world-mutation=false"
            ), false);
            return 1;
        } catch (RuntimeException failure) {
            source.sendError(Text.literal("Restore recovery preview could not be queued. Cause: "
                    + failure.getMessage()));
            return 0;
        }
    }

    private static void processPendingSnapshotRestoreRecoveryPreview() {
        PendingSnapshotRestoreRecoveryPreview pending = pendingSnapshotRestoreRecoveryPreview;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotRestoreRecoveryPreview = null;
        try {
            PlanetChunkRestoreRecoveryPreview.RecoveryResult result = pending.future().get();
            var transaction = result.transaction();
            String artifactDetails = "";
            if (result.artifacts().isPresent()) {
                var verified = result.artifacts().orElseThrow();
                artifactDetails = " | source-sha256=" + verified.sourceSha256()
                        + " | prepared-sha256=" + verified.preparedSha256()
                        + " | backup-sha256=" + verified.backupSha256();
            } else if (result.artifactFailure().isPresent()) {
                String reason = result.artifactFailure().orElseThrow().replace('\n', ' ');
                artifactDetails = " | artifact-error="
                        + reason.substring(0, Math.min(reason.length(), 180));
            }
            int nativeNbtVerified = result.artifacts().map(
                    PlanetChunkRestorePreflight.PreflightResult::minecraftNativeNbtPayloadsVerified
            ).orElse(0);
            String message = "Chunk restore recovery preview"
                    + " | status=" + result.status().code()
                    + " | transaction=" + (transaction.isPresent()
                    ? transaction.orElseThrow().transactionId() : "none")
                    + " | state=" + (transaction.isPresent()
                    ? transaction.orElseThrow().state() : "NOT_FOUND")
                    + " | recovery-class=" + result.status()
                    + " | next-step=" + result.status().nextStep()
                    + " | artifact-status=" + result.artifactStatus().code()
                    + artifactDetails
                    + " | minecraft-native-nbt=" + (nativeNbtVerified == 3 ? "verified" : "not-verified")
                    + " | minecraft-native-nbt-count=" + nativeNbtVerified + "/3"
                    + " | artifacts-revalidated=" + (result.artifactStatus()
                    == PlanetChunkRestoreRecoveryPreview.ArtifactStatus.VERIFIED)
                    + " | world-mutation=false"
                    + " | restore-applied=false";
            ServerPlayerEntity player = pending.world().getServer()
                    .getPlayerManager().getPlayer(pending.playerId());
            if (player != null) {
                player.sendMessage(Text.literal(message), false);
            } else {
                LOGGER.info("{}", message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            notifySnapshotRestoreRecoveryPreviewFailure(pending, "Result collection was interrupted.");
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.warn("Chunk restore recovery preview failed for {}.",
                    pending.address(), cause == null ? failure : cause);
            notifySnapshotRestoreRecoveryPreviewFailure(pending,
                    reason == null ? "Unknown restore recovery preview error." : reason);
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to collect chunk restore recovery preview.", failure);
            notifySnapshotRestoreRecoveryPreviewFailure(pending,
                    failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
        }
    }

    private static void notifySnapshotRestoreRecoveryPreviewFailure(
            PendingSnapshotRestoreRecoveryPreview pending, String reason
    ) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        String message = "Chunk restore recovery preview failed"
                + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                + " | cause=" + reason
                + " | world-mutation=false"
                + " | restore-applied=false";
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        } else {
            LOGGER.warn("{}", message);
        }
    }

    private static int preflightCurrentPlanetChunkRestore(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (!(player.getServerWorld().getChunkManager().getChunkGenerator() instanceof SquarePlanetChunkGenerator)) {
            source.sendError(Text.literal("Restore preflight requires the native square-planet generator."));
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal("Wait until startup snapshot recovery finishes before running restore preflight."));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal("Another snapshot disk operation is already in progress."));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot storage worker is not available yet."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky").resolve("planet-chunks");
        try {
            Future<PlanetChunkRestorePreflight.PreflightResult> future =
                    executor.submit(() -> PlanetChunkRestorePreflight.inspect(archiveRoot, address));
            pendingSnapshotRestorePreflight = new PendingSnapshotRestorePreflight(
                    future, world, address, player.getUuid());
            source.sendFeedback(() -> Text.literal(
                    "Chunk restore preflight queued"
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | source-prepared-plan-backup=checking"
                            + " | world-mutation=false"
            ), false);
            return 1;
        } catch (RuntimeException failure) {
            source.sendError(Text.literal("Chunk restore preflight could not be queued. Cause: "
                    + failure.getMessage()));
            return 0;
        }
    }

    private static void processPendingSnapshotRestorePreflight() {
        PendingSnapshotRestorePreflight pending = pendingSnapshotRestorePreflight;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotRestorePreflight = null;
        try {
            PlanetChunkRestorePreflight.PreflightResult result = pending.future().get();
            String message = "Chunk restore preflight verified"
                    + " | transaction=" + result.transactionId()
                    + " | state=" + result.state()
                    + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                    + " | data-version=" + result.sourceDataVersion() + "->" + result.targetDataVersion()
                    + " | source=" + result.sourcePayloadBytes() + "/" + result.sourceFileBytes() + " bytes"
                    + " | source-sha256=" + result.sourceSha256()
                    + " | prepared=" + result.preparedPayloadBytes() + "/" + result.preparedFileBytes() + " bytes"
                    + " | prepared-sha256=" + result.preparedSha256()
                    + " | prepared-sections=" + result.preparedSections()
                    + " | prepared-block-entities=" + result.preparedBlockEntities()
                    + " | rollback-backup=" + result.backupPayloadBytes() + "/" + result.backupFileBytes() + " bytes"
                    + " | backup-sha256=" + result.backupSha256()
                    + " | backup-sections=" + result.backupSections()
                    + " | backup-block-entities=" + result.backupBlockEntities()
                    + " | chunk-nbt-inputs=verified"
                    + " | poi-entity-data=not-included"
                    + " | world-mutation=false"
                    + " | restore-applied=false";
            ServerPlayerEntity player = pending.world().getServer()
                    .getPlayerManager().getPlayer(pending.playerId());
            if (player != null) {
                player.sendMessage(Text.literal(message), false);
            } else {
                LOGGER.info("{}", message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            notifySnapshotRestorePreflightFailure(pending, "Result collection was interrupted.");
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.warn("Chunk restore preflight rejected for {}.",
                    pending.address(), cause == null ? failure : cause);
            notifySnapshotRestorePreflightFailure(
                    pending, reason == null ? "Unknown restore preflight error." : reason);
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to collect chunk restore preflight result.", failure);
            notifySnapshotRestorePreflightFailure(
                    pending, failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
        }
    }

    private static void notifySnapshotRestorePreflightFailure(
            PendingSnapshotRestorePreflight pending, String reason
    ) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        String message = "Chunk restore preflight rejected"
                + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                + " | cause=" + reason
                + " | world-mutation=false"
                + " | restore-applied=false";
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        } else {
            LOGGER.warn("{}", message);
        }
    }

    private static int captureCurrentPlanetChunkRestoreBackup(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (!(player.getServerWorld().getChunkManager().getChunkGenerator() instanceof SquarePlanetChunkGenerator)) {
            source.sendError(Text.literal("Restore backup capture requires the native square-planet generator."));
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal("Wait until startup snapshot recovery finishes before capturing a restore backup."));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal("Another snapshot disk operation is already in progress."));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot storage worker is not available yet."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky").resolve("planet-chunks");
        try {
            // Minecraft chunk serialization must happen on the server thread. Only disk validation/write is queued.
            byte[] liveChunkNbt = ServerWorldChunkPayloadCapture.capture(world, address.chunkX(), address.chunkZ());
            Future<PlanetChunkRestoreBackupService.BackupResult> future = executor.submit(
                    () -> PlanetChunkRestoreBackupService.capture(archiveRoot, address, liveChunkNbt));
            pendingSnapshotRestoreBackup = new PendingSnapshotRestoreBackup(
                    future, world, address, universe.primaryPlanet().name(), player.getUuid());
            source.sendFeedback(() -> Text.literal(
                    "Chunk restore rollback backup queued"
                            + " | planet=" + universe.primaryPlanet().name()
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | live-chunk-serialization=complete"
                            + " | disk-validation-and-write=queued"
                            + " | restore-applied=false"
            ), false);
            return 1;
        } catch (IOException | RuntimeException failure) {
            source.sendError(Text.literal(
                    "Chunk restore rollback backup could not be queued. Cause: " + failure.getMessage()));
            return 0;
        }
    }

    private static int showCurrentPlanetChunkRestoreBackup(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal("Wait until startup snapshot recovery finishes before checking restore backup status."));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal("Another snapshot disk operation is already in progress."));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot storage worker is not available yet."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky").resolve("planet-chunks");
        try {
            Future<Optional<PlanetChunkRestoreBackupService.BackupResult>> future =
                    executor.submit(() -> PlanetChunkRestoreBackupService.status(archiveRoot, address));
            pendingSnapshotRestoreBackupStatus = new PendingSnapshotRestoreBackupStatus(
                    future, world, address, player.getUuid());
            source.sendFeedback(() -> Text.literal(
                    "Chunk restore rollback backup status queued"
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | disk-read-and-integrity-check=queued"
            ), false);
            return 1;
        } catch (RuntimeException failure) {
            source.sendError(Text.literal(
                    "Restore rollback backup status could not be queued. Cause: " + failure.getMessage()));
            return 0;
        }
    }

    private static void processPendingSnapshotRestoreBackup() {
        PendingSnapshotRestoreBackup pending = pendingSnapshotRestoreBackup;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotRestoreBackup = null;
        try {
            PlanetChunkRestoreBackupService.BackupResult result = pending.future().get();
            var record = result.record();
            String message = "Chunk restore rollback backup captured"
                    + " | transaction=" + record.transactionId()
                    + " | planet=" + pending.planetName()
                    + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                    + " | state=PLANNED"
                    + " | data-version=" + record.dataVersion()
                    + " | sections=" + result.sections()
                    + " | block-entities=" + result.blockEntities()
                    + " | payload=" + record.payloadBytes() + " bytes"
                    + " | file=" + result.fileBytes() + " bytes"
                    + " | sha256=" + record.payloadSha256()
                    + " | backup=" + result.file()
                    + " | world-mutation=false"
                    + " | restore-applied=false";
            ServerPlayerEntity player = pending.world().getServer()
                    .getPlayerManager().getPlayer(pending.playerId());
            if (player != null) {
                player.sendMessage(Text.literal(message), false);
            } else {
                LOGGER.info("{}", message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            notifySnapshotRestoreBackupFailure(pending, "Result collection was interrupted.");
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.warn("Chunk restore rollback backup capture failed for {}.",
                    pending.address(), cause == null ? failure : cause);
            notifySnapshotRestoreBackupFailure(
                    pending, reason == null ? "Unknown restore backup error." : reason);
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to collect chunk restore rollback backup result.", failure);
            notifySnapshotRestoreBackupFailure(pending,
                    failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
        }
    }

    private static void notifySnapshotRestoreBackupFailure(
            PendingSnapshotRestoreBackup pending, String reason
    ) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        String message = "Chunk restore rollback backup rejected"
                + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                + " | cause=" + reason
                + " | world-mutation=false"
                + " | restore-applied=false";
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        } else {
            LOGGER.warn("{}", message);
        }
    }

    private static void processPendingSnapshotRestoreBackupStatus() {
        PendingSnapshotRestoreBackupStatus pending = pendingSnapshotRestoreBackupStatus;
        if (pending == null || !pending.future().isDone()) {
            return;
        }
        pendingSnapshotRestoreBackupStatus = null;
        try {
            Optional<PlanetChunkRestoreBackupService.BackupResult> optional = pending.future().get();
            String message;
            if (optional.isEmpty()) {
                message = "Chunk restore rollback backup | status=not-found"
                        + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")";
            } else {
                var result = optional.orElseThrow();
                var record = result.record();
                message = "Chunk restore rollback backup"
                        + " | status=verified"
                        + " | transaction=" + record.transactionId()
                        + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                        + " | data-version=" + record.dataVersion()
                        + " | sections=" + result.sections()
                        + " | block-entities=" + result.blockEntities()
                        + " | payload=" + record.payloadBytes() + " bytes"
                        + " | file=" + result.fileBytes() + " bytes"
                        + " | sha256=" + record.payloadSha256()
                        + " | backup=" + result.file()
                        + " | restore-applied=false";
            }
            ServerPlayerEntity player = pending.world().getServer()
                    .getPlayerManager().getPlayer(pending.playerId());
            if (player != null) {
                player.sendMessage(Text.literal(message), false);
            } else {
                LOGGER.info("{}", message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            notifySnapshotRestoreBackupStatusFailure(pending, "Result collection was interrupted.");
        } catch (ExecutionException | CancellationException failure) {
            Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
            String reason = cause == null ? failure.getMessage() : cause.getMessage();
            LOGGER.warn("Chunk restore rollback backup status failed for {}.",
                    pending.address(), cause == null ? failure : cause);
            notifySnapshotRestoreBackupStatusFailure(
                    pending, reason == null ? "Unknown restore backup status error." : reason);
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to collect restore rollback backup status.", failure);
            notifySnapshotRestoreBackupStatusFailure(
                    pending, failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
        }
    }

    private static void notifySnapshotRestoreBackupStatusFailure(
            PendingSnapshotRestoreBackupStatus pending, String reason
    ) {
        ServerPlayerEntity player = pending.world().getServer()
                .getPlayerManager().getPlayer(pending.playerId());
        String message = "Chunk restore rollback backup status unavailable"
                + " | chunk=(" + pending.address().chunkX() + "," + pending.address().chunkZ() + ")"
                + " | cause=" + reason;
        if (player != null) {
            player.sendMessage(Text.literal(message), false);
        } else {
            LOGGER.warn("{}", message);
        }
    }

    private static int prepareCurrentPlanetChunkSnapshot(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (!(player.getServerWorld().getChunkManager().getChunkGenerator() instanceof SquarePlanetChunkGenerator)) {
            source.sendError(Text.literal("Snapshot preparation requires the native square-planet generator."));
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal(
                    "Wait until startup snapshot recovery finishes before preparing a snapshot."));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal(
                    "Another snapshot disk operation is already in progress. Wait for it to finish first."));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot storage worker is not available yet."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        int targetDataVersion = SharedConstants.getGameVersion().getSaveVersion().getId();
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky").resolve("planet-chunks");
        try {
            var dataFixer = world.getServer().getDataFixer();
            Future<PlanetChunkSnapshotPreparedStore.Receipt> future = executor.submit(
                    () -> PlanetChunkSnapshotPreparer.prepare(
                            archiveRoot, address, dataFixer, targetDataVersion));
            pendingSnapshotPreparation = new PendingSnapshotPreparation(
                    future, world, address, universe.primaryPlanet().name(), player.getUuid());
            source.sendFeedback(() -> Text.literal(
                    "Snapshot DataFixer preparation queued"
                            + " | planet=" + universe.primaryPlanet().name()
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | target-data-version=" + targetDataVersion
                            + " | source-archive=preserved"
                            + " | live-world-mutation=false"
            ), false);
            return 1;
        } catch (RuntimeException failure) {
            source.sendError(Text.literal(
                    "Snapshot DataFixer preparation could not be queued. Cause: " + failure.getMessage()));
            return 0;
        }
    }

    private static int previewCurrentPlanetChunkSnapshotRestore(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal(
                    "Wait until startup snapshot recovery finishes before previewing snapshot restoration."
            ));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal(
                    "Another snapshot disk operation is already in progress. Wait for it to finish first."
            ));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot disk worker is not available yet. Try again after server startup."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky").resolve("planet-chunks");
        try {
            Future<PlanetChunkSnapshotRestorePreview.PreviewResult> future = executor.submit(
                    () -> PlanetChunkSnapshotRestorePreview.inspect(archiveRoot, address)
            );
            pendingSnapshotRestorePreview = new PendingSnapshotRestorePreview(
                    future, world, address, universe.primaryPlanet().name(), player.getUuid()
            );
            source.sendFeedback(() -> Text.literal(
                    "Snapshot restore preflight queued asynchronously"
                            + " | planet=" + universe.primaryPlanet().name()
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | journal-payload-nbt-check=queued"
                            + " | decompressed-limit="
                            + PlanetChunkSnapshotRestorePreview.MAX_DECOMPRESSED_NBT_BYTES + " bytes"
                            + " | read-only=true | restore-applied=false"
            ), false);
            return 1;
        } catch (RuntimeException failure) {
            source.sendError(Text.literal(
                    "Snapshot restore preflight could not be queued. Cause: " + failure.getMessage()
            ));
            return 0;
        }
    }

    private static int auditPlanetChunkSnapshotArchive(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal(
                    "Wait until startup snapshot recovery finishes before auditing the archive."
            ));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal(
                    "Another snapshot disk operation is already in progress. Wait for it to finish first."
            ));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot disk worker is not available yet. Try again after server startup."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky").resolve("planet-chunks");
        try {
            Future<PlanetChunkSnapshotArchiveAuditor.AuditResult> future = executor.submit(
                    () -> PlanetChunkSnapshotArchiveAuditor.audit(archiveRoot, universe.id())
            );
            pendingSnapshotAudit = new PendingSnapshotAudit(
                    future, world, universe.id(), universe.primaryPlanet().name(), player.getUuid()
            );
            source.sendFeedback(() -> Text.literal(
                    "Snapshot archive audit queued asynchronously | planet-scope=all-universe-planets"
                            + " | disk-audit=queued | mutations=none"
            ), false);
            return 1;
        } catch (RuntimeException failure) {
            source.sendError(Text.literal(
                    "Snapshot archive audit could not be queued. Cause: " + failure.getMessage()
            ));
            return 0;
        }
    }

    private static int previewPlanetChunkSnapshotManifest(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal(
                    "Wait until startup snapshot recovery finishes before previewing manifest reconciliation."
            ));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal(
                    "Another snapshot disk operation is already in progress. Wait for it to finish first."
            ));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot disk worker is not available yet. Try again after server startup."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkManifestSavedData manifestData = PlanetChunkManifestSavedData.get(world, universe);
        var manifestSnapshot = manifestData.manifest();
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky").resolve("planet-chunks");
        try {
            Future<PlanetChunkSnapshotManifestReconciler.PreviewResult> future = executor.submit(
                    () -> PlanetChunkSnapshotManifestReconciler.preview(archiveRoot, manifestSnapshot)
            );
            pendingSnapshotManifestPreview = new PendingSnapshotManifestPreview(
                    future, world, player.getUuid()
            );
            source.sendFeedback(() -> Text.literal(
                    "Snapshot manifest reconciliation preview queued asynchronously"
                            + " | manifest-revision=" + manifestSnapshot.revision()
                            + " | manifest-entries=" + manifestSnapshot.chunks().size()
                            + " | archive-scan=streaming | mutations=none"
            ), false);
            return 1;
        } catch (RuntimeException failure) {
            source.sendError(Text.literal(
                    "Snapshot manifest reconciliation preview could not be queued. Cause: "
                            + failure.getMessage()
            ));
            return 0;
        }
    }

    private static int verifyCurrentPlanetChunkSnapshot(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (startupSnapshotRecovery != null && !startupSnapshotRecovery.isComplete()) {
            source.sendError(Text.literal(
                    "Wait until startup snapshot recovery finishes before verifying a snapshot."
            ));
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal(
                    "Another snapshot disk operation is already in progress. Wait for it to finish first."
            ));
            return 0;
        }
        ExecutorService executor = snapshotCommitExecutor;
        if (executor == null || executor.isShutdown()) {
            source.sendError(Text.literal("Snapshot disk worker is not available yet. Try again after server startup."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        PlanetChunkSnapshotJournal journal = getPlanetChunkSnapshotJournal(world, universe.id());
        PlanetChunkPayloadStore store = getPlanetChunkPayloadStore(world, universe.id());
        try {
            Future<SnapshotPayloadVerifier.VerificationResult> future = executor.submit(
                    () -> SnapshotPayloadVerifier.verify(journal, store, address)
            );
            pendingSnapshotVerification = new PendingSnapshotVerification(
                    future, world, universe, address, universe.primaryPlanet().name(), player.getUuid()
            );
            source.sendFeedback(() -> Text.literal(
                    "Chunk snapshot verification queued asynchronously | planet=" + universe.primaryPlanet().name()
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | disk-verification=queued"
                            + " | journal-and-payload-check=awaiting-worker"
            ), false);
            return 1;
        } catch (RuntimeException failure) {
            source.sendError(Text.literal(
                    "Chunk snapshot verification could not be queued. Cause: " + failure.getMessage()
            ));
            return 0;
        }
    }

    private static int registerCurrentPlanetChunk(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal(
                    "Another snapshot disk operation is already in progress. Wait for it to finish first."
            ));
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        var planet = universe.primaryPlanet();
        BlockPos position = player.getBlockPos();
        int chunkX = Math.floorDiv(position.getX(), 16);
        int chunkZ = Math.floorDiv(position.getZ(), 16);
        PlanetChunkManifestSavedData saved = PlanetChunkManifestSavedData.get(player.getServerWorld(), universe);
        boolean added = saved.register(planet.id(), chunkX, chunkZ);
        source.sendFeedback(() -> Text.literal(
                (added ? "Registered" : "Already registered")
                        + " logical planet chunk | planet=" + planet.name()
                        + " | chunk=(" + chunkX + "," + chunkZ + ")"
                        + " | planet-chunks=" + saved.manifest().countForPlanet(planet.id())
                        + " | revision=" + saved.manifest().revision()
                        + " | payload-written=false"
        ), false);
        return 1;
    }

    private static int unregisterCurrentPlanetChunk(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }
        if (hasPendingSnapshotDiskOperation()) {
            source.sendError(Text.literal(
                    "Another snapshot disk operation is already in progress. Wait for it to finish first."
            ));
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        var planet = universe.primaryPlanet();
        BlockPos position = player.getBlockPos();
        int chunkX = Math.floorDiv(position.getX(), 16);
        int chunkZ = Math.floorDiv(position.getZ(), 16);
        PlanetChunkManifestSavedData saved = PlanetChunkManifestSavedData.get(player.getServerWorld(), universe);
        boolean removed = saved.unregister(planet.id(), chunkX, chunkZ);
        source.sendFeedback(() -> Text.literal(
                (removed ? "Unregistered" : "Not registered")
                        + " logical planet chunk | planet=" + planet.name()
                        + " | chunk=(" + chunkX + "," + chunkZ + ")"
                        + " | planet-chunks=" + saved.manifest().countForPlanet(planet.id())
                        + " | revision=" + saved.manifest().revision()
                        + " | vanilla-chunk-unchanged=true"
        ), false);
        return 1;
    }

    private static int showWorldgen(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        var generator = player.getServerWorld().getChunkManager().getChunkGenerator();
        if (generator instanceof SquarePlanetChunkGenerator planetGenerator) {
            UniverseSavedData savedData = UniverseSavedData.get(player.getServerWorld());
            boolean seedMatches = savedData.matchesActivePlanetSeed(planetGenerator.getPlanetSeed());
            source.sendFeedback(
                    () -> Text.literal("Native square-planet ChunkGenerator active | period="
                            + planetGenerator.getPlanetSize() + " blocks | height=-64..319"
                            + " | planet-seed=" + planetGenerator.getPlanetSeed()
                            + " | catalogue-seed-match=" + seedMatches),
                    false
            );
        } else {
            source.sendFeedback(
                    () -> Text.literal("Native square-planet generator is not active in this world. Current generator: "
                            + generator.getClass().getSimpleName()),
                    false
            );
        }
        return 1;
    }
    private record PendingAutomaticSnapshot(
            Future<PlanetChunkPayloadStore.Receipt> future,
            PlanetChunkAddress address,
            String planetName
    ) {
    }

    private record PendingSnapshotRestoreBackup(
            Future<PlanetChunkRestoreBackupService.BackupResult> future,
            ServerWorld world,
            PlanetChunkAddress address,
            String planetName,
            UUID playerId
    ) {
    }

    private record PendingSnapshotRestoreArm(
            Future<PlanetChunkRestoreArmer.ArmResult> future,
            ServerWorld world,
            PlanetChunkAddress address,
            UUID playerId
    ) {
    }

    private record PendingSnapshotRestoreRecoveryPreview(
            Future<PlanetChunkRestoreRecoveryPreview.RecoveryResult> future,
            ServerWorld world,
            PlanetChunkAddress address,
            UUID playerId
    ) {
    }

    private record PendingSnapshotRestorePreflight(
            Future<PlanetChunkRestorePreflight.PreflightResult> future,
            ServerWorld world,
            PlanetChunkAddress address,
            UUID playerId
    ) {
    }

    private record PendingSnapshotRestoreBackupStatus(
            Future<Optional<PlanetChunkRestoreBackupService.BackupResult>> future,
            ServerWorld world,
            PlanetChunkAddress address,
            UUID playerId
    ) {
    }

    private record PendingSnapshotRestorePlan(
            Future<PlanetChunkRestorePlanner.PlanResult> future,
            ServerWorld world,
            PlanetChunkAddress address,
            String planetName,
            UUID playerId
    ) {
    }

    private record PendingSnapshotRestorePlanStatus(
            Future<Optional<PlanetChunkRestoreTransactionJournal.TransactionRecord>> future,
            ServerWorld world,
            PlanetChunkAddress address,
            UUID playerId
    ) {
    }

    private record PendingSnapshotPreparation(
            Future<PlanetChunkSnapshotPreparedStore.Receipt> future,
            ServerWorld world,
            PlanetChunkAddress address,
            String planetName,
            UUID playerId
    ) {
    }

    private record PendingSnapshotRestorePreview(
            Future<PlanetChunkSnapshotRestorePreview.PreviewResult> future,
            ServerWorld world,
            PlanetChunkAddress address,
            String planetName,
            UUID playerId
    ) {
    }

    private record PendingSnapshotAudit(
            Future<PlanetChunkSnapshotArchiveAuditor.AuditResult> future,
            ServerWorld world,
            UUID universeId,
            String planetName,
            UUID playerId
    ) {
    }

    private record PendingSnapshotRecovery(
            Future<Optional<SnapshotPayloadVerifier.VerificationResult>> future,
            ServerWorld world,
            Universe universe,
            PlanetChunkAddress address,
            String planetName,
            UUID playerId
    ) {
    }

    private record PendingSnapshotManifestPreview(
            Future<PlanetChunkSnapshotManifestReconciler.PreviewResult> future,
            ServerWorld world,
            UUID playerId
    ) {
    }

    private record PendingSnapshotVerification(
            Future<SnapshotPayloadVerifier.VerificationResult> future,
            ServerWorld world,
            Universe universe,
            PlanetChunkAddress address,
            String planetName,
            UUID playerId
    ) {
    }

    private record PendingSnapshotCommit(
            Future<PlanetChunkPayloadStore.Receipt> future,
            ServerWorld world,
            Universe universe,
            PlanetChunkAddress address,
            String planetName,
            UUID playerId
    ) {
    }

}
