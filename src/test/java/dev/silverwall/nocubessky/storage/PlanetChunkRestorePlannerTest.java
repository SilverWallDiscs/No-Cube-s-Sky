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

class PlanetChunkRestorePlannerTest {
    private static final UUID UNIVERSE =
            UUID.fromString("c0000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("d0000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void createsPlannedTransactionOnlyForPreparedSnapshotMatchingCurrentSource() throws IOException {
        PlanetChunkAddress address = address(-4, 12);
        byte[] sourceNbt = chunkNbt(-4, 12, 3465);
        byte[] preparedNbt = chunkNbt(-4, 12, 3465);
        writeSource(address, sourceNbt);
        writePrepared(address, sourceNbt, preparedNbt);

        PlanetChunkRestorePlanner.PlanResult result = PlanetChunkRestorePlanner.create(
                temporaryDirectory, address);

        assertEquals(PlanetChunkRestoreTransactionJournal.State.PLANNED, result.transaction().state());
        assertTrue(Files.isRegularFile(result.journalFile()));
        assertEquals(3465, result.sourceDataVersion());
        assertEquals(3465, result.preparedDataVersion());
        assertEquals(PlanetChunkRestorePlanner.status(temporaryDirectory, address).orElseThrow(),
                result.transaction());
    }

    @Test
    void refusesPreparedArtifactFromAnOlderSourceSnapshot() throws IOException {
        PlanetChunkAddress address = address(3, 5);
        byte[] sourceNbt = chunkNbt(3, 5, 3465);
        byte[] otherSourceNbt = chunkNbt(3, 5, 3464);
        writeSource(address, sourceNbt);
        writePrepared(address, otherSourceNbt, chunkNbt(3, 5, 3465));

        IOException failure = assertThrows(IOException.class,
                () -> PlanetChunkRestorePlanner.create(temporaryDirectory, address));
        assertTrue(failure.getMessage().contains("provenance"));
        assertTrue(PlanetChunkRestorePlanner.status(temporaryDirectory, address).isEmpty());
    }

    @Test
    void refusesPreparedNbtWithDifferentChunkCoordinates() throws IOException {
        PlanetChunkAddress address = address(8, -2);
        byte[] sourceNbt = chunkNbt(8, -2, 3465);
        writeSource(address, sourceNbt);
        writePrepared(address, sourceNbt, chunkNbt(9, -2, 3465));

        assertThrows(IOException.class, () -> PlanetChunkRestorePlanner.create(temporaryDirectory, address));
        assertTrue(PlanetChunkRestorePlanner.status(temporaryDirectory, address).isEmpty());
    }

    @Test
    void refusesSecondPlanWhileAnExistingTransactionIsNonTerminal() throws IOException {
        PlanetChunkAddress address = address(1, 1);
        byte[] nbt = chunkNbt(1, 1, 3465);
        writeSource(address, nbt);
        writePrepared(address, nbt, nbt);
        PlanetChunkRestorePlanner.create(temporaryDirectory, address);

        IOException failure = assertThrows(IOException.class,
                () -> PlanetChunkRestorePlanner.create(temporaryDirectory, address));
        assertTrue(failure.getMessage().contains("non-terminal"));
    }

    private void writeSource(PlanetChunkAddress address, byte[] nbt) throws IOException {
        PlanetChunkSnapshotJournal.SnapshotRecord record = new PlanetChunkSnapshotJournal.SnapshotRecord(
                address, address.chunkX(), address.chunkZ(), 100L, nbt.length,
                PlanetChunkSnapshotJournal.sha256Hex(nbt));
        PlanetChunkSnapshotCommitter.commit(temporaryDirectory, UNIVERSE, record, nbt);
    }

    private void writePrepared(PlanetChunkAddress address, byte[] sourceNbt, byte[] preparedNbt)
            throws IOException {
        int sourceVersion = 3465;
        String digest = PlanetChunkSnapshotJournal.sha256Hex(preparedNbt);
        PlanetChunkSnapshotPreparedStore.PreparedSnapshotRecord record =
                new PlanetChunkSnapshotPreparedStore.PreparedSnapshotRecord(
                        address, sourceVersion, sourceVersion, 200L,
                        PlanetChunkSnapshotJournal.sha256Hex(sourceNbt), preparedNbt.length, digest);
        new PlanetChunkSnapshotPreparedStore(temporaryDirectory, UNIVERSE).save(record, preparedNbt);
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
            data.writeByte(10);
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
