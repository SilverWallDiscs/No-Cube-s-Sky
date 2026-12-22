package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SnapshotPayloadVerifierTest {
    private static final UUID UNIVERSE =
            UUID.fromString("40000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("50000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void acceptsPayloadWhoseMetadataAndDigestMatchJournal() throws IOException {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, -4, 7);
        byte[] payload = new byte[]{9, 8, 7, 6, 5};
        store.save(address, -4, 7, 123456L, payload);
        PlanetChunkSnapshotJournal.SnapshotRecord record =
                new PlanetChunkSnapshotJournal.SnapshotRecord(
                        address, -4, 7, 123456L, payload.length,
                        PlanetChunkSnapshotJournal.sha256Hex(payload)
                );

        SnapshotPayloadVerifier.VerificationResult result =
                assertDoesNotThrow(() -> SnapshotPayloadVerifier.verify(store, record));
        assertEquals(address, result.address());
        assertEquals(-4, result.sourceChunkX());
        assertEquals(7, result.sourceChunkZ());
        assertEquals(123456L, result.capturedAtMillis());
        assertEquals(payload.length, result.payloadBytes());
        assertEquals(store.filePathFor(address).toFile().length(), result.fileBytes());
        assertEquals(record.payloadSha256(), result.sha256());
    }

    @Test
    void verifiesJournalAndPayloadTogetherAndReturnsCompactMetadata() throws IOException {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 10, -11);
        byte[] payload = new byte[]{11, 12, 13, 14};
        PlanetChunkSnapshotJournal.SnapshotRecord record =
                new PlanetChunkSnapshotJournal.SnapshotRecord(
                        address, 10, -11, 98765L, payload.length,
                        PlanetChunkSnapshotJournal.sha256Hex(payload)
                );
        journal.writeIntent(record);
        store.save(address, 10, -11, 98765L, payload);

        SnapshotPayloadVerifier.VerificationResult result =
                SnapshotPayloadVerifier.verify(journal, store, address);

        assertEquals(address, result.address());
        assertEquals(payload.length, result.payloadBytes());
        assertEquals(record.payloadSha256(), result.sha256());
        assertTrue(result.fileBytes() > result.payloadBytes());
    }

    @Test
    void rejectsVerificationWhenJournalRecordIsMissing() throws IOException {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 20, 21);
        store.save(address, 20, 21, 1L, new byte[]{1, 2, 3});

        IOException failure = assertThrows(
                IOException.class,
                () -> SnapshotPayloadVerifier.verify(journal, store, address)
        );
        assertTrue(failure.getMessage().contains("journal record is missing"));
    }

    @Test
    void rejectsVerificationWhenJournalAndPayloadDescribeDifferentSnapshots() throws IOException {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 30, 31);
        byte[] oldPayload = new byte[]{1, 1, 1};
        byte[] newPayload = new byte[]{2, 2, 2};
        store.save(address, 30, 31, 100L, oldPayload);
        PlanetChunkSnapshotJournal.SnapshotRecord newerRecord =
                new PlanetChunkSnapshotJournal.SnapshotRecord(
                        address, 30, 31, 200L, newPayload.length,
                        PlanetChunkSnapshotJournal.sha256Hex(newPayload)
                );
        journal.writeIntent(newerRecord);

        IOException failure = assertThrows(
                IOException.class,
                () -> SnapshotPayloadVerifier.verify(journal, store, address)
        );
        assertTrue(failure.getMessage().contains("metadata or SHA-256"));
    }

    @Test
    void rejectsPayloadWhenJournalDigestDoesNotMatch() throws IOException {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 1, 2);
        byte[] payload = new byte[]{1, 2, 3};
        store.save(address, 1, 2, 42L, payload);
        PlanetChunkSnapshotJournal.SnapshotRecord record =
                new PlanetChunkSnapshotJournal.SnapshotRecord(
                        address, 1, 2, 42L, payload.length, "0".repeat(64)
                );

        IOException failure = assertThrows(
                IOException.class,
                () -> SnapshotPayloadVerifier.verify(store, record)
        );
        assertTrue(failure.getMessage().contains("SHA-256"));
    }

    @Test
    void rejectsPayloadWhenJournalTimestampDoesNotMatch() throws IOException {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 3, 4);
        byte[] payload = new byte[]{4, 5, 6};
        store.save(address, 3, 4, 100L, payload);
        PlanetChunkSnapshotJournal.SnapshotRecord record =
                new PlanetChunkSnapshotJournal.SnapshotRecord(
                        address, 3, 4, 101L, payload.length,
                        PlanetChunkSnapshotJournal.sha256Hex(payload)
                );

        IOException failure = assertThrows(
                IOException.class,
                () -> SnapshotPayloadVerifier.verify(store, record)
        );
        assertTrue(failure.getMessage().contains("metadata"));
    }

    @Test
    void rejectsPayloadWhenSourceCoordinatesDoNotMatch() throws IOException {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 3, 4);
        byte[] payload = new byte[]{4, 5, 6};
        store.save(address, 3, 4, 100L, payload);
        PlanetChunkSnapshotJournal.SnapshotRecord record =
                new PlanetChunkSnapshotJournal.SnapshotRecord(
                        address, 8, 9, 100L, payload.length,
                        PlanetChunkSnapshotJournal.sha256Hex(payload)
                );

        IOException failure = assertThrows(
                IOException.class,
                () -> SnapshotPayloadVerifier.verify(store, record)
        );
        assertTrue(failure.getMessage().contains("metadata"));
    }
}
