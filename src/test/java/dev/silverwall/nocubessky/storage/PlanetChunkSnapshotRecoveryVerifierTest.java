package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkSnapshotRecoveryVerifierTest {
    private static final UUID UNIVERSE =
            UUID.fromString("60000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("70000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void returnsCompactMetadataForVerifiedJournalPayloadPairWithoutChangingFiles() throws IOException {
        PlanetChunkAddress address = address(-12, 19);
        byte[] payload = new byte[]{3, 6, 9, 12, 15};
        writePair(address, payload);
        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        byte[] journalBefore = Files.readAllBytes(journal.filePathFor(address));
        byte[] payloadBefore = Files.readAllBytes(store.filePathFor(address));

        Optional<SnapshotPayloadVerifier.VerificationResult> verified =
                PlanetChunkSnapshotRecoveryVerifier.verify(temporaryDirectory, address);

        assertTrue(verified.isPresent());
        assertEquals(address, verified.orElseThrow().address());
        assertEquals(payload.length, verified.orElseThrow().payloadBytes());
        assertEquals(PlanetChunkSnapshotJournal.sha256Hex(payload), verified.orElseThrow().sha256());
        assertArrayEquals(journalBefore, Files.readAllBytes(journal.filePathFor(address)));
        assertArrayEquals(payloadBefore, Files.readAllBytes(store.filePathFor(address)));
    }

    @Test
    void reportsMissingJournalWithoutTreatingAnOrphanPayloadAsRecoverable() throws IOException {
        PlanetChunkAddress address = address(4, 5);
        new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE)
                .save(address, 4, 5, 100L, new byte[]{1, 2, 3});

        Optional<SnapshotPayloadVerifier.VerificationResult> verified =
                PlanetChunkSnapshotRecoveryVerifier.verify(temporaryDirectory, address);

        assertTrue(verified.isEmpty());
    }

    @Test
    void rejectsRecoveryWhenJournalExistsButPayloadIsMissing() throws IOException {
        PlanetChunkAddress address = address(6, 7);
        byte[] payload = new byte[]{2, 4, 6};
        new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE).writeIntent(record(address, payload));

        IOException failure = assertThrows(
                IOException.class,
                () -> PlanetChunkSnapshotRecoveryVerifier.verify(temporaryDirectory, address)
        );
        assertTrue(failure.getMessage().toLowerCase().contains("payload"));
    }

    @Test
    void rejectsCorruptPayloadWithoutChangingJournalOrPayloadDuringVerification() throws IOException {
        PlanetChunkAddress address = address(8, 9);
        writePair(address, new byte[]{5, 10, 15, 20});
        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        byte[] journalBefore = Files.readAllBytes(journal.filePathFor(address));
        Path payloadFile = store.filePathFor(address);
        byte[] corrupted = Files.readAllBytes(payloadFile);
        corrupted[corrupted.length - 1] ^= 0x55;
        Files.write(payloadFile, corrupted);
        byte[] corruptedBefore = Files.readAllBytes(payloadFile);

        assertThrows(IOException.class,
                () -> PlanetChunkSnapshotRecoveryVerifier.verify(temporaryDirectory, address));

        assertArrayEquals(journalBefore, Files.readAllBytes(journal.filePathFor(address)));
        assertArrayEquals(corruptedBefore, Files.readAllBytes(payloadFile));
    }

    @Test
    void rejectsJournalAndPayloadFromDifferentSnapshots() throws IOException {
        PlanetChunkAddress address = address(10, 11);
        new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE)
                .save(address, 10, 11, 100L, new byte[]{1, 1, 1});
        new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE)
                .writeIntent(record(address, new byte[]{2, 2, 2}));

        assertThrows(IOException.class,
                () -> PlanetChunkSnapshotRecoveryVerifier.verify(temporaryDirectory, address));
    }

    private void writePair(PlanetChunkAddress address, byte[] payload) throws IOException {
        new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE).writeIntent(record(address, payload));
        new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE)
                .save(address, address.chunkX(), address.chunkZ(), 100L, payload);
    }

    private static PlanetChunkSnapshotJournal.SnapshotRecord record(
            PlanetChunkAddress address, byte[] payload
    ) {
        return new PlanetChunkSnapshotJournal.SnapshotRecord(
                address, address.chunkX(), address.chunkZ(), 100L,
                payload.length, PlanetChunkSnapshotJournal.sha256Hex(payload)
        );
    }

    private static PlanetChunkAddress address(int x, int z) {
        return new PlanetChunkAddress(UNIVERSE, PLANET, x, z);
    }
}
