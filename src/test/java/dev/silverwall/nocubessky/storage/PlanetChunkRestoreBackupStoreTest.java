package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkRestoreBackupStoreTest {
    private static final UUID UNIVERSE =
            UUID.fromString("c0000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("d0000000-0000-0000-0000-000000000001");
    private static final UUID TRANSACTION =
            UUID.fromString("f0000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void roundTripsTransactionBoundBackupAndVerifiesBothDigests() throws IOException {
        PlanetChunkAddress address = address(-2, 9);
        byte[] nbt = new byte[]{1, 2, 3, 4, 5};
        var record = record(address, nbt);
        var store = store();

        var receipt = store.save(record, nbt);
        var loaded = store.load(address, TRANSACTION);

        assertTrue(Files.isRegularFile(receipt.file()));
        assertEquals(record, loaded.record());
        assertArrayEquals(nbt, loaded.compressedNbt());
        assertEquals(receipt.fileBytes(), loaded.fileBytes());
    }

    @Test
    void refusesToOverwriteAnExistingBackupForTheSameTransaction() throws IOException {
        PlanetChunkAddress address = address(1, 4);
        byte[] first = new byte[]{1, 2, 3};
        store().save(record(address, first), first);

        byte[] second = new byte[]{4, 5, 6};
        assertThrows(IOException.class, () -> store().save(record(address, second), second));
        assertArrayEquals(first, store().load(address, TRANSACTION).compressedNbt());
    }

    @Test
    void rejectsChecksumCorruptionAndTruncatedFiles() throws IOException {
        PlanetChunkAddress address = address(3, 7);
        byte[] nbt = new byte[]{7, 8, 9, 10};
        Path file = store().save(record(address, nbt), nbt).file();

        byte[] encoded = Files.readAllBytes(file);
        encoded[encoded.length - 1] ^= 0x40;
        Files.write(file, encoded);
        assertThrows(IOException.class, () -> store().load(address, TRANSACTION));

        Files.write(file, new byte[]{1, 2, 3});
        assertThrows(IOException.class, () -> store().load(address, TRANSACTION));
    }

    @Test
    void rejectsForeignUniverseAndWrongTransactionIdentity() throws IOException {
        var store = store();
        PlanetChunkAddress foreign = new PlanetChunkAddress(
                UUID.fromString("e0000000-0000-0000-0000-000000000001"), PLANET, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> store.filePathFor(foreign, TRANSACTION));

        PlanetChunkAddress address = address(0, 0);
        byte[] nbt = new byte[]{11, 12};
        store.save(record(address, nbt), nbt);
        assertThrows(IOException.class, () -> store.load(address, UUID.randomUUID()));
    }

    @Test
    void rejectsPayloadLengthOrDigestMismatchBeforeWriting() {
        PlanetChunkAddress address = address(5, 5);
        byte[] nbt = new byte[]{1, 2, 3};
        var incorrectDigest = new PlanetChunkRestoreBackupStore.BackupRecord(
                address, TRANSACTION, 3465, 10L, nbt.length, "0".repeat(64));
        assertThrows(IOException.class, () -> store().save(incorrectDigest, nbt));
        assertFalse(Files.exists(store().filePathFor(address, TRANSACTION)));
    }

    private PlanetChunkRestoreBackupStore store() {
        return new PlanetChunkRestoreBackupStore(temporaryDirectory, UNIVERSE);
    }

    private static PlanetChunkRestoreBackupStore.BackupRecord record(PlanetChunkAddress address, byte[] nbt) {
        return new PlanetChunkRestoreBackupStore.BackupRecord(
                address, TRANSACTION, 3465, 10L, nbt.length,
                PlanetChunkSnapshotJournal.sha256Hex(nbt));
    }

    private static PlanetChunkAddress address(int x, int z) {
        return new PlanetChunkAddress(UNIVERSE, PLANET, x, z);
    }
}
