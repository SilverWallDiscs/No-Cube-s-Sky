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

class PlanetChunkRestoreArmerTest {
    private static final UUID UNIVERSE =
            UUID.fromString("c0000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("d0000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void armsOnlyAfterAllFourRestoreArtifactsPassPreflight() throws IOException {
        PlanetChunkAddress address = address(-5, 6);
        byte[] nbt = chunkNbt(-5, 6, 3465);
        prepareTransaction(address, nbt);
        PlanetChunkRestoreBackupService.capture(temporaryDirectory, address, nbt);

        var result = PlanetChunkRestoreArmer.arm(temporaryDirectory, address);

        assertEquals(PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY,
                result.transaction().state());
        assertEquals(result.preflight().transactionId(), result.transaction().transactionId());
        assertEquals(result.preflight().address(), result.transaction().address());
        assertEquals(result.preflight().sourceSha256(), PlanetChunkSnapshotJournal.sha256Hex(nbt));
        assertEquals(PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY,
                new PlanetChunkRestoreTransactionJournal(temporaryDirectory, UNIVERSE)
                        .read(address).orElseThrow().state());
    }

    @Test
    void refusesAuthorizationWhenRollbackBackupIsMissingAndLeavesPlanPlanned() throws IOException {
        PlanetChunkAddress address = address(1, 2);
        byte[] nbt = chunkNbt(1, 2, 3465);
        prepareTransaction(address, nbt);

        assertThrows(IOException.class, () -> PlanetChunkRestoreArmer.arm(temporaryDirectory, address));
        assertEquals(PlanetChunkRestoreTransactionJournal.State.PLANNED,
                PlanetChunkRestorePlanner.status(temporaryDirectory, address).orElseThrow().state());
    }

    @Test
    void refusesAuthorizationWhenPreparedArtifactIsCorruptedAndLeavesPlanPlanned() throws IOException {
        PlanetChunkAddress address = address(3, -1);
        byte[] nbt = chunkNbt(3, -1, 3465);
        prepareTransaction(address, nbt);
        PlanetChunkRestoreBackupService.capture(temporaryDirectory, address, nbt);

        Path prepared = new PlanetChunkSnapshotPreparedStore(temporaryDirectory, UNIVERSE).filePathFor(address);
        byte[] bytes = Files.readAllBytes(prepared);
        bytes[bytes.length - 1] ^= 0x20;
        Files.write(prepared, bytes);

        assertThrows(IOException.class, () -> PlanetChunkRestoreArmer.arm(temporaryDirectory, address));
        assertEquals(PlanetChunkRestoreTransactionJournal.State.PLANNED,
                PlanetChunkRestorePlanner.status(temporaryDirectory, address).orElseThrow().state());
    }

    @Test
    void refusesToArmTheSameTransactionTwice() throws IOException {
        PlanetChunkAddress address = address(7, 4);
        byte[] nbt = chunkNbt(7, 4, 3465);
        prepareTransaction(address, nbt);
        PlanetChunkRestoreBackupService.capture(temporaryDirectory, address, nbt);

        var armed = PlanetChunkRestoreArmer.arm(temporaryDirectory, address);
        assertThrows(IOException.class, () -> PlanetChunkRestoreArmer.arm(temporaryDirectory, address));
        assertEquals(armed.transaction(), PlanetChunkRestorePlanner.status(temporaryDirectory, address).orElseThrow());
    }

    @Test
    void refusesToArmAnAlreadyApplyingTransaction() throws IOException {
        PlanetChunkAddress address = address(9, 9);
        byte[] nbt = chunkNbt(9, 9, 3465);
        prepareTransaction(address, nbt);
        PlanetChunkRestoreBackupService.capture(temporaryDirectory, address, nbt);
        var armed = PlanetChunkRestoreArmer.arm(temporaryDirectory, address);
        var journal = new PlanetChunkRestoreTransactionJournal(temporaryDirectory, UNIVERSE);
        journal.transition(address, armed.transaction().transactionId(),
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY,
                PlanetChunkRestoreTransactionJournal.State.APPLYING);

        assertThrows(IOException.class, () -> PlanetChunkRestoreArmer.arm(temporaryDirectory, address));
    }

    private void prepareTransaction(PlanetChunkAddress address, byte[] nbt) throws IOException {
        var source = new PlanetChunkSnapshotJournal.SnapshotRecord(
                address, address.chunkX(), address.chunkZ(), 100L, nbt.length,
                PlanetChunkSnapshotJournal.sha256Hex(nbt));
        PlanetChunkSnapshotCommitter.commit(temporaryDirectory, UNIVERSE, source, nbt);
        var prepared = new PlanetChunkSnapshotPreparedStore.PreparedSnapshotRecord(
                address, 3465, 3465, 200L, PlanetChunkSnapshotJournal.sha256Hex(nbt),
                nbt.length, PlanetChunkSnapshotJournal.sha256Hex(nbt));
        new PlanetChunkSnapshotPreparedStore(temporaryDirectory, UNIVERSE).save(prepared, nbt);
        PlanetChunkRestorePlanner.create(temporaryDirectory, address);
    }

    private static PlanetChunkAddress address(int x, int z) {
        return new PlanetChunkAddress(UNIVERSE, PLANET, x, z);
    }

    private static byte[] chunkNbt(int x, int z, int dataVersion) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (DataOutputStream data = new DataOutputStream(new GZIPOutputStream(output))) {
            data.writeByte(10);
            data.writeUTF("");
            writeInt(data, "xPos", x);
            writeInt(data, "zPos", z);
            writeInt(data, "DataVersion", dataVersion);
            data.writeByte(8);
            data.writeUTF("Status");
            data.writeUTF("minecraft:full");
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
