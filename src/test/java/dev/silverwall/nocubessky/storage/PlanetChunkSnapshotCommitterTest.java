package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkSnapshotCommitterTest {
    private static final UUID UNIVERSE =
            UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("20000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void commitPersistsIntentBeforeVerifiedPayloadAndReturnsReceipt() throws IOException {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, -4, 9);
        byte[] payload = new byte[]{1, 3, 5, 7, 9};
        PlanetChunkSnapshotJournal.SnapshotRecord record = record(address, payload);

        PlanetChunkPayloadStore.Receipt receipt = PlanetChunkSnapshotCommitter.commit(
                temporaryDirectory, UNIVERSE, record, payload
        );

        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        assertEquals(record, journal.read(address).orElseThrow());
        assertArrayEquals(payload, store.load(address).compressedNbt());
        assertEquals(record.payloadSha256(), receipt.sha256());
        assertEquals(record.payloadBytes(), receipt.payloadBytes());
    }

    @Test
    void mismatchedPayloadIsRejectedBeforeAnyJournalOrPayloadIsWritten() {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 2, 6);
        byte[] expectedPayload = new byte[]{1, 2, 3};
        byte[] differentPayload = new byte[]{4, 5, 6};
        PlanetChunkSnapshotJournal.SnapshotRecord record = record(address, expectedPayload);

        IOException failure = assertThrows(IOException.class, () -> PlanetChunkSnapshotCommitter.commit(
                temporaryDirectory, UNIVERSE, record, differentPayload
        ));

        assertTrue(failure.getMessage().contains("SHA-256"));
        assertFalse(new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE).hasRecord(address));
        assertFalse(new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE).exists(address));
    }

    @Test
    void committingReplacementLeavesJournalAndPayloadDescribingSameLatestSnapshot() throws IOException {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 0, 0);
        byte[] firstPayload = new byte[]{10, 11};
        byte[] replacementPayload = new byte[]{20, 21, 22};
        PlanetChunkSnapshotCommitter.commit(
                temporaryDirectory, UNIVERSE, record(address, firstPayload), firstPayload
        );

        PlanetChunkSnapshotCommitter.commit(
                temporaryDirectory, UNIVERSE, record(address, replacementPayload), replacementPayload
        );

        PlanetChunkSnapshotJournal.SnapshotRecord latest =
                new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE).read(address).orElseThrow();
        PlanetChunkPayloadStore.StoredPayload stored =
                new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE).load(address);
        assertEquals(latest.payloadSha256(), stored.sha256());
        assertEquals(latest.capturedAtMillis(), stored.capturedAtMillis());
        assertArrayEquals(replacementPayload, stored.compressedNbt());
    }

    private static PlanetChunkSnapshotJournal.SnapshotRecord record(
            PlanetChunkAddress address, byte[] payload
    ) {
        return new PlanetChunkSnapshotJournal.SnapshotRecord(
                address, address.chunkX(), address.chunkZ(), 123456L, payload.length,
                PlanetChunkSnapshotJournal.sha256Hex(payload)
        );
    }
}
