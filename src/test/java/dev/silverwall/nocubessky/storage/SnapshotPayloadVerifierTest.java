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

        assertDoesNotThrow(() -> SnapshotPayloadVerifier.verify(store, record));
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
