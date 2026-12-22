package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkRestorePreflightTest {
    private static final UUID UNIVERSE =
            UUID.fromString("c0000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("d0000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void verifiesSourcePreparedPlanAndRollbackBackupAsOneTransaction() throws IOException {
        PlanetChunkAddress address = address(-4, 7);
        byte[] nbt = chunkNbt(-4, 7, 3465, "minecraft:full");
        prepareTransaction(address, nbt, nbt);
        PlanetChunkRestoreBackupService.capture(temporaryDirectory, address, nbt);

        var result = PlanetChunkRestorePreflight.inspect(temporaryDirectory, address);

        assertEquals(PlanetChunkRestoreTransactionJournal.State.PLANNED, result.state());
        assertEquals(3465, result.sourceDataVersion());
        assertEquals(3465, result.targetDataVersion());
        assertEquals(PlanetChunkRestorePlanner.status(temporaryDirectory, address).orElseThrow().transactionId(),
                result.transactionId());
        assertEquals(PlanetChunkSnapshotJournal.sha256Hex(nbt), result.sourceSha256());
        assertEquals(PlanetChunkSnapshotJournal.sha256Hex(nbt), result.preparedSha256());
        assertEquals(PlanetChunkSnapshotJournal.sha256Hex(nbt), result.backupSha256());
    }

    @Test
    void refusesPreflightWhenRollbackBackupIsMissing() throws IOException {
        PlanetChunkAddress address = address(2, 3);
        byte[] nbt = chunkNbt(2, 3, 3465, "minecraft:full");
        prepareTransaction(address, nbt, nbt);

        IOException failure = assertThrows(IOException.class,
                () -> PlanetChunkRestorePreflight.inspect(temporaryDirectory, address));
        assertTrue(failure.getMessage().contains("missing"));
    }

    @Test
    void rejectsSourceOrPreparedProvenanceChangedAfterBackupCapture() throws IOException {
        PlanetChunkAddress address = address(5, -1);
        byte[] source = chunkNbt(5, -1, 3465, "minecraft:full");
        prepareTransaction(address, source, source);
        PlanetChunkRestoreBackupService.capture(temporaryDirectory, address, source);
        byte[] changedPrepared = chunkNbt(5, -1, 3465, "minecraft:carvers");
        writePrepared(address, source, changedPrepared);

        IOException failure = assertThrows(IOException.class,
                () -> PlanetChunkRestorePreflight.inspect(temporaryDirectory, address));
        assertTrue(failure.getMessage().contains("Prepared snapshot"));
    }

    @Test
    void rejectsCorruptRollbackBackupEvenWhenTheFileStillExists() throws IOException {
        PlanetChunkAddress address = address(8, 4);
        byte[] nbt = chunkNbt(8, 4, 3465, "minecraft:full");
        prepareTransaction(address, nbt, nbt);
        var backup = PlanetChunkRestoreBackupService.capture(temporaryDirectory, address, nbt);
        byte[] encoded = Files.readAllBytes(backup.file());
        encoded[encoded.length - 1] ^= 0x10;
        Files.write(backup.file(), encoded);

        assertThrows(IOException.class,
                () -> PlanetChunkRestorePreflight.inspect(temporaryDirectory, address));
    }

    @Test
    void refusesPreflightAfterTransactionLeavesPlannedState() throws IOException {
        PlanetChunkAddress address = address(9, -3);
        byte[] nbt = chunkNbt(9, -3, 3465, "minecraft:full");
        prepareTransaction(address, nbt, nbt);
        var captured = PlanetChunkRestoreBackupService.capture(temporaryDirectory, address, nbt);
        new PlanetChunkRestoreTransactionJournal(temporaryDirectory, UNIVERSE).transition(
                address,
                captured.record().transactionId(),
                PlanetChunkRestoreTransactionJournal.State.PLANNED,
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY
        );
        new PlanetChunkRestoreTransactionJournal(temporaryDirectory, UNIVERSE).transition(
                address,
                captured.record().transactionId(),
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY,
                PlanetChunkRestoreTransactionJournal.State.APPLYING
        );

        IOException failure = assertThrows(IOException.class,
                () -> PlanetChunkRestorePreflight.inspect(temporaryDirectory, address));
        assertTrue(failure.getMessage().contains("PLANNED"));
    }

    private void prepareTransaction(PlanetChunkAddress address, byte[] sourceNbt, byte[] preparedNbt)
            throws IOException {
        var sourceRecord = new PlanetChunkSnapshotJournal.SnapshotRecord(
                address, address.chunkX(), address.chunkZ(), 100L, sourceNbt.length,
                PlanetChunkSnapshotJournal.sha256Hex(sourceNbt));
        PlanetChunkSnapshotCommitter.commit(temporaryDirectory, UNIVERSE, sourceRecord, sourceNbt);
        writePrepared(address, sourceNbt, preparedNbt);
        PlanetChunkRestorePlanner.create(temporaryDirectory, address);
    }

    private void writePrepared(PlanetChunkAddress address, byte[] sourceNbt, byte[] preparedNbt)
            throws IOException {
        var record = new PlanetChunkSnapshotPreparedStore.PreparedSnapshotRecord(
                address, 3465, 3465, 200L, PlanetChunkSnapshotJournal.sha256Hex(sourceNbt),
                preparedNbt.length, PlanetChunkSnapshotJournal.sha256Hex(preparedNbt));
        new PlanetChunkSnapshotPreparedStore(temporaryDirectory, UNIVERSE).save(record, preparedNbt);
    }

    private static PlanetChunkAddress address(int x, int z) {
        return new PlanetChunkAddress(UNIVERSE, PLANET, x, z);
    }

    private static byte[] chunkNbt(int x, int z, int dataVersion, String status) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (DataOutputStream data = new DataOutputStream(new GZIPOutputStream(output))) {
            data.writeByte(10);
            data.writeUTF("");
            writeInt(data, "xPos", x);
            writeInt(data, "zPos", z);
            writeInt(data, "DataVersion", dataVersion);
            data.writeByte(8);
            data.writeUTF("Status");
            data.writeUTF(status);
            data.writeByte(9);
            data.writeUTF("sections");
            data.writeByte(0);
            data.writeInt(0);
            data.writeByte(0);
        }
        return output.toByteArray();
    }

    private static void writeInt(DataOutputStream output, String name, int value) throws IOException {
        output.writeByte(3);
        output.writeUTF(name);
        output.writeInt(value);
    }
}
