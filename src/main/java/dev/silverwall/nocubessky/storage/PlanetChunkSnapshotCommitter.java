package dev.silverwall.nocubessky.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;

/**
 * Performs the durable filesystem portion of a chunk snapshot commit.
 *
 * <p>The caller must serialize the live Minecraft chunk on the server thread.
 * This class then writes the write-ahead journal, stores the compressed payload,
 * reloads it from disk and compares every journal field before reporting success.
 * It deliberately contains no Minecraft world or entity access and is safe to
 * execute on a dedicated I/O worker.</p>
 */
public final class PlanetChunkSnapshotCommitter {
    private PlanetChunkSnapshotCommitter() {
    }

    public static PlanetChunkPayloadStore.Receipt commit(
            Path archiveRoot,
            UUID universeId,
            PlanetChunkSnapshotJournal.SnapshotRecord record,
            byte[] compressedNbt
    ) throws IOException {
        Objects.requireNonNull(archiveRoot, "archiveRoot");
        Objects.requireNonNull(universeId, "universeId");
        Objects.requireNonNull(record, "record");
        Objects.requireNonNull(compressedNbt, "compressedNbt");

        byte[] payload = compressedNbt.clone();
        if (payload.length != record.payloadBytes()) {
            throw new IOException("Captured payload length does not match the snapshot journal record.");
        }
        String digest = PlanetChunkSnapshotJournal.sha256Hex(payload);
        if (!digest.equals(record.payloadSha256())) {
            throw new IOException("Captured payload SHA-256 does not match the snapshot journal record.");
        }

        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(archiveRoot, universeId);
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(archiveRoot, universeId);

        // Preserve the write-ahead invariant: durable intent must precede payload creation.
        journal.writeIntent(record);
        PlanetChunkPayloadStore.Receipt receipt = store.save(
                record.address(),
                record.sourceChunkX(),
                record.sourceChunkZ(),
                record.capturedAtMillis(),
                payload
        );
        PlanetChunkPayloadStore.StoredPayload persisted = store.load(record.address());
        if (!receipt.sha256().equals(record.payloadSha256())
                || !persisted.sha256().equals(record.payloadSha256())
                || persisted.sourceChunkX() != record.sourceChunkX()
                || persisted.sourceChunkZ() != record.sourceChunkZ()
                || persisted.capturedAtMillis() != record.capturedAtMillis()
                || persisted.compressedNbt().length != record.payloadBytes()) {
            throw new IOException("Saved chunk payload does not match its write-ahead journal record.");
        }
        return receipt;
    }
}
