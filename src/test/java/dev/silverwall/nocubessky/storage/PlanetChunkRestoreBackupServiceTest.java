package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkRestoreBackupServiceTest {
    private static final UUID UNIVERSE =
            UUID.fromString("c0000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("d0000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void capturesAndReloadsBackupOnlyForTheMatchingPlannedTransaction() throws IOException {
        PlanetChunkAddress address = address(-3, 8);
        byte[] source = chunkNbt(-3, 8, 3465, "minecraft:full");
        preparePlan(address, source, source);

        var captured = PlanetChunkRestoreBackupService.capture(temporaryDirectory, address, source);
        Optional<PlanetChunkRestoreBackupService.BackupResult> inspected =
                PlanetChunkRestoreBackupService.status(temporaryDirectory, address);

        assertTrue(Files.isRegularFile(captured.file()));
        assertTrue(inspected.isPresent());
        assertEquals(captured.record(), inspected.orElseThrow().record());
        assertEquals(captured.record().transactionId(),
                PlanetChunkRestorePlanner.status(temporaryDirectory, address).orElseThrow().transactionId());
        assertEquals(0, captured.sections());
        assertEquals(0, captured.blockEntities());
    }

    @Test
    void refusesCaptureWhenNoDurablePlanExists() throws IOException {
        PlanetChunkAddress address = address(2, 2);
        assertThrows(IOException.class,
                () -> PlanetChunkRestoreBackupService.capture(
                        temporaryDirectory, address, chunkNbt(2, 2, 3465, "minecraft:full")));
        assertTrue(PlanetChunkRestoreBackupService.status(temporaryDirectory, address).isEmpty());
    }

    @Test
    void rejectsLiveChunkDataVersionDifferentFromPlannedTarget() throws IOException {
        PlanetChunkAddress address = address(4, 1);
        byte[] source = chunkNbt(4, 1, 3465, "minecraft:full");
        preparePlan(address, source, source);

        assertThrows(IOException.class, () -> PlanetChunkRestoreBackupService.capture(
                temporaryDirectory, address, chunkNbt(4, 1, 3464, "minecraft:full")));
        assertTrue(PlanetChunkRestoreBackupService.status(temporaryDirectory, address).isEmpty());
    }

    @Test
    void refusesBackupWhenPreparedArtifactChangedAfterPlanCreation() throws IOException {
        PlanetChunkAddress address = address(6, -2);
        byte[] source = chunkNbt(6, -2, 3465, "minecraft:full");
        preparePlan(address, source, source);

        byte[] changedPrepared = chunkNbt(6, -2, 3465, "minecraft:carvers");
        writePrepared(address, source, changedPrepared);

        IOException failure = assertThrows(IOException.class, () ->
                PlanetChunkRestoreBackupService.capture(temporaryDirectory, address, source));
        assertTrue(failure.getMessage().contains("provenance"));
        assertTrue(PlanetChunkRestoreBackupService.status(temporaryDirectory, address).isEmpty());
    }

    @Test
    void rejectsCorruptBackupWhenReadingStatus() throws IOException {
        PlanetChunkAddress address = address(9, 3);
        byte[] source = chunkNbt(9, 3, 3465, "minecraft:full");
        preparePlan(address, source, source);
        var captured = PlanetChunkRestoreBackupService.capture(temporaryDirectory, address, source);

        byte[] bytes = Files.readAllBytes(captured.file());
        bytes[bytes.length - 1] ^= 0x01;
        Files.write(captured.file(), bytes);
        assertThrows(IOException.class, () -> PlanetChunkRestoreBackupService.status(temporaryDirectory, address));
    }

    private void preparePlan(PlanetChunkAddress address, byte[] sourceNbt, byte[] preparedNbt)
            throws IOException {
        PlanetChunkSnapshotJournal.SnapshotRecord snapshot = new PlanetChunkSnapshotJournal.SnapshotRecord(
                address, address.chunkX(), address.chunkZ(), 100L, sourceNbt.length,
                PlanetChunkSnapshotJournal.sha256Hex(sourceNbt));
        PlanetChunkSnapshotCommitter.commit(temporaryDirectory, UNIVERSE, snapshot, sourceNbt);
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
