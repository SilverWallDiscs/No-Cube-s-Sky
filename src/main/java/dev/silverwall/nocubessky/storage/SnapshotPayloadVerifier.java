package dev.silverwall.nocubessky.storage;

import java.io.IOException;
import java.util.Objects;

/**
 * Performs file I/O and checksum validation for one journal-to-payload pair.
 * This class has no Minecraft world or PersistentState dependencies and can
 * safely run on the dedicated recovery I/O worker.
 */
final class SnapshotPayloadVerifier {
    private SnapshotPayloadVerifier() {
    }

    static void verify(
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
    }
}
