package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkSnapshotPreparedStoreTest {
    private static final UUID UNIVERSE =
            UUID.fromString("c0000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("d0000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void roundTripsPreparedPayloadAndItsSourceProvenance() throws IOException {
        PlanetChunkAddress address = address(-12, 5);
        byte[] payload = new byte[]{10, 20, 30, 40, 50};
        PlanetChunkSnapshotPreparedStore store =
                new PlanetChunkSnapshotPreparedStore(temporaryDirectory, UNIVERSE);
        PlanetChunkSnapshotPreparedStore.Receipt receipt = store.save(record(address, payload), payload);

        PlanetChunkSnapshotPreparedStore.StoredPreparedSnapshot loaded = store.load(address);

        assertEquals(receipt.file(), store.filePathFor(address));
        assertEquals(record(address, payload), loaded.record());
        assertArrayEquals(payload, loaded.compressedNbt());
        assertTrue(Files.isRegularFile(receipt.file()));
    }

    @Test
    void replacesOnlyThePreparedCopyAndLeavesTheSourceArchiveUntouched() throws IOException {
        PlanetChunkAddress address = address(3, -9);
        byte[] first = new byte[]{1, 2, 3};
        byte[] second = new byte[]{4, 5, 6, 7};
        PlanetChunkPayloadStore sourceStore = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        sourceStore.save(address, 3, -9, 10L, new byte[]{99, 98, 97});
        Path sourceFile = sourceStore.filePathFor(address);
        byte[] sourceBefore = Files.readAllBytes(sourceFile);
        PlanetChunkSnapshotPreparedStore preparedStore =
                new PlanetChunkSnapshotPreparedStore(temporaryDirectory, UNIVERSE);

        preparedStore.save(record(address, first), first);
        preparedStore.save(record(address, second), second);

        assertArrayEquals(second, preparedStore.load(address).compressedNbt());
        assertArrayEquals(sourceBefore, Files.readAllBytes(sourceFile));
        try (var entries = Files.list(preparedStore.filePathFor(address).getParent())) {
            assertEquals(1L, entries.count());
        }
    }

    @Test
    void rejectsTamperedPreparedPayload() throws IOException {
        PlanetChunkAddress address = address(7, 8);
        byte[] payload = new byte[]{11, 12, 13};
        PlanetChunkSnapshotPreparedStore store =
                new PlanetChunkSnapshotPreparedStore(temporaryDirectory, UNIVERSE);
        Path file = store.save(record(address, payload), payload).file();
        byte[] bytes = Files.readAllBytes(file);
        bytes[bytes.length - 1] ^= 0x55;
        Files.write(file, bytes);

        IOException failure = assertThrows(IOException.class, () -> store.load(address));
        assertTrue(failure.getMessage().contains("SHA-256"));
    }

    @Test
    void rejectsAddressFromAnotherUniverse() {
        PlanetChunkSnapshotPreparedStore store =
                new PlanetChunkSnapshotPreparedStore(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress foreign = new PlanetChunkAddress(
                UUID.fromString("e0000000-0000-0000-0000-000000000001"), PLANET, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> store.filePathFor(foreign));
    }

    @Test
    void rejectsFutureVersionDowngrade() {
        assertThrows(IOException.class,
                () -> PlanetChunkSnapshotPreparer.validateDataVersionRange(4000, 3465));
    }

    @Test
    void acceptsSameVersionAndForwardMigration() throws IOException {
        assertDoesNotThrow(() -> PlanetChunkSnapshotPreparer.validateDataVersionRange(3465, 3465));
        assertDoesNotThrow(() -> PlanetChunkSnapshotPreparer.validateDataVersionRange(3000, 3465));
    }

    private static PlanetChunkAddress address(int x, int z) {
        return new PlanetChunkAddress(UNIVERSE, PLANET, x, z);
    }

    private static PlanetChunkSnapshotPreparedStore.PreparedSnapshotRecord record(
            PlanetChunkAddress address, byte[] payload) {
        return new PlanetChunkSnapshotPreparedStore.PreparedSnapshotRecord(
                address, 3465, 3465, 123L,
                PlanetChunkSnapshotJournal.sha256Hex(new byte[]{91, 92}),
                payload.length,
                PlanetChunkSnapshotJournal.sha256Hex(payload)
        );
    }
}
