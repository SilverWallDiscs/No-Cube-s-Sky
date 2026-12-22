package dev.silverwall.nocubessky.storage;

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

/**
 * Reconciles durable chunk snapshot intents with their verified payloads and
 * the Overworld-persisted logical chunk manifest during server startup.
 *
 * <p>This recovery deliberately does not deserialize payloads into live chunks
 * or rewrite vanilla region files. It only repairs metadata whose archived
 * payload can be proven to match its retained journal record.</p>
 */
public final class PlanetChunkSnapshotRecovery {
    private PlanetChunkSnapshotRecovery() {
    }

    public static RecoveryReport recoverAll(ServerWorld overworld) throws IOException {
        Objects.requireNonNull(overworld, "overworld");
        if (!World.OVERWORLD.equals(overworld.getRegistryKey())) {
            throw new IllegalArgumentException("Automatic snapshot recovery requires the Overworld.");
        }

        Path archiveRoot = overworld.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky")
                .resolve("planet-chunks");
        Path journalRoot = archiveRoot.resolve(".snapshot-journal");
        if (!Files.isDirectory(journalRoot, LinkOption.NOFOLLOW_LINKS)) {
            return new RecoveryReport(0, 0, 0, 0, false);
        }

        Universe universe = UniverseSavedData.get(overworld).universe();
        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(archiveRoot, universe.id());
        PlanetChunkSnapshotJournal.ScanResult scan = journal.scan();
        int rejected = scan.issues().size();
        if (scan.records().isEmpty()) {
            return new RecoveryReport(0, 0, 0, rejected, false);
        }

        PlanetChunkPayloadStore payloadStore = new PlanetChunkPayloadStore(archiveRoot, universe.id());
        PlanetChunkManifestSavedData manifest =
                PlanetChunkManifestSavedData.get(overworld, universe);
        int reconciled = 0;
        int alreadyConsistent = 0;
        boolean changed = false;

        for (PlanetChunkSnapshotJournal.SnapshotRecord record : scan.records()) {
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
                    reconciled++;
                    changed = true;
                } else {
                    alreadyConsistent++;
                }
            } catch (IOException | RuntimeException invalidSnapshot) {
                rejected++;
                dev.silverwall.nocubessky.NoCubesSky.LOGGER.warn(
                        "Skipping unrecoverable chunk snapshot journal for planet={} chunk=({},{}): {}",
                        address.planetId(),
                        address.chunkX(),
                        address.chunkZ(),
                        invalidSnapshot.getMessage()
                );
            }
        }

        if (changed) {
            overworld.getServer().getOverworld().getPersistentStateManager().save();
        }

        return new RecoveryReport(
                scan.records().size(),
                reconciled,
                alreadyConsistent,
                rejected,
                changed
        );
    }

    public record RecoveryReport(
            int discoveredRecords,
            int reconciledRecords,
            int alreadyConsistentRecords,
            int rejectedRecords,
            boolean manifestSaved
    ) {
        public RecoveryReport {
            if (discoveredRecords < 0 || reconciledRecords < 0
                    || alreadyConsistentRecords < 0 || rejectedRecords < 0) {
                throw new IllegalArgumentException("Recovery report counters must not be negative.");
            }
        }
    }
}
