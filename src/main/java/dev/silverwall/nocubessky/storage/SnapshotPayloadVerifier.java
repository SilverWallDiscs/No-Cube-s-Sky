package dev.silverwall.nocubessky.storage;

import java.io.IOException;
import java.util.Objects;

/**
 * Performs filesystem I/O and checksum validation for a journal-to-payload pair.
 * This class has no Minecraft world or PersistentState dependencies and can
 * safely run on the dedicated storage I/O worker.
 */
public final class SnapshotPayloadVerifier {
    private SnapshotPayloadVerifier() {
    }

    public static VerificationResult verify(
            PlanetChunkSnapshotJournal journal,
            PlanetChunkPayloadStore payloadStore,
            PlanetChunkAddress address
    ) throws IOException {
        Objects.requireNonNull(journal, "journal");
        Objects.requireNonNull(address, "address");
        PlanetChunkSnapshotJournal.SnapshotRecord record = journal.read(address)
                .orElseThrow(() -> new IOException("Snapshot journal record is missing for " + address + "."));
        return verify(payloadStore, record);
    }

    public static VerificationResult verify(
            PlanetChunkPayloadStore payloadStore,
            PlanetChunkSnapshotJournal.SnapshotRecord record
    ) throws IOException {
        Objects.requireNonNull(payloadStore, "payloadStore");
        Objects.requireNonNull(record, "record");

        PlanetChunkAddress address = record.address();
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
        return new VerificationResult(
                address,
                stored.sourceChunkX(),
                stored.sourceChunkZ(),
                stored.capturedAtMillis(),
                payload.length,
                stored.fileBytes(),
                stored.sha256()
        );
    }

    public record VerificationResult(
            PlanetChunkAddress address,
            int sourceChunkX,
            int sourceChunkZ,
            long capturedAtMillis,
            int payloadBytes,
            long fileBytes,
            String sha256
    ) {
        public VerificationResult {
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(sha256, "sha256");
            if (capturedAtMillis < 0L || payloadBytes <= 0 || fileBytes <= 0L
                    || !sha256.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("Snapshot verification result metadata is invalid.");
            }
        }
    }
}
