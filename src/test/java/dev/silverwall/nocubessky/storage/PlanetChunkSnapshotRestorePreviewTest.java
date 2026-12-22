package dev.silverwall.nocubessky.storage;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkSnapshotRestorePreviewTest {
    private static final UUID UNIVERSE =
            UUID.fromString("c0000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("d0000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void previewsVerifiedChunkNbtWithoutChangingJournalOrPayload() throws IOException {
        PlanetChunkAddress address = address(-8, 14);
        byte[] payload = compressedChunkNbt(-8, 14, true);
        writeSnapshot(address, payload);
        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        byte[] journalBefore = Files.readAllBytes(journal.filePathFor(address));
        byte[] payloadBefore = Files.readAllBytes(store.filePathFor(address));

        PlanetChunkSnapshotRestorePreview.PreviewResult result =
                PlanetChunkSnapshotRestorePreview.inspect(temporaryDirectory, address);

        assertEquals(address, result.address());
        assertEquals(-8, result.sourceChunkX());
        assertEquals(14, result.sourceChunkZ());
        assertEquals(3465, result.dataVersion());
        assertEquals("minecraft:full", result.status());
        assertEquals(0, result.sections());
        assertEquals(1, result.blockEntities());
        assertEquals(payload.length, result.payloadBytes());
        assertEquals(PlanetChunkSnapshotJournal.sha256Hex(payload), result.sha256());
        assertArrayEquals(journalBefore, Files.readAllBytes(journal.filePathFor(address)));
        assertArrayEquals(payloadBefore, Files.readAllBytes(store.filePathFor(address)));
    }

    @Test
    void rejectsNbtWhoseEmbeddedChunkCoordinatesDoNotMatchTheJournal() throws IOException {
        PlanetChunkAddress address = address(3, 7);
        writeSnapshot(address, compressedChunkNbt(4, 7, true));

        IOException failure = assertThrows(IOException.class,
                () -> PlanetChunkSnapshotRestorePreview.inspect(temporaryDirectory, address));

        assertTrue(failure.getMessage().contains("coordinates"));
    }

    @Test
    void rejectsNbtWithMissingRequiredChunkFields() throws IOException {
        PlanetChunkAddress address = address(2, -5);
        writeSnapshot(address, compressedChunkNbt(2, -5, false));

        IOException failure = assertThrows(IOException.class,
                () -> PlanetChunkSnapshotRestorePreview.inspect(temporaryDirectory, address));

        assertTrue(failure.getMessage().contains("Sections"));
    }

    @Test
    void rejectsInvalidCompressedNbtEvenWhenJournalAndPayloadHashesMatch() throws IOException {
        PlanetChunkAddress address = address(5, 6);
        writeSnapshot(address, new byte[]{1, 2, 3, 4, 5, 6});

        assertThrows(IOException.class,
                () -> PlanetChunkSnapshotRestorePreview.inspect(temporaryDirectory, address));
    }

    @Test
    void rejectsPayloadThatDoesNotMatchItsWriteAheadJournal() throws IOException {
        PlanetChunkAddress address = address(9, 10);
        byte[] stored = compressedChunkNbt(9, 10, true);
        byte[] journalExpected = compressedChunkNbt(9, 11, true);
        new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE)
                .save(address, 9, 10, 123L, stored);
        new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE)
                .writeIntent(record(address, journalExpected));

        assertThrows(IOException.class,
                () -> PlanetChunkSnapshotRestorePreview.inspect(temporaryDirectory, address));
    }

    private void writeSnapshot(PlanetChunkAddress address, byte[] payload) throws IOException {
        PlanetChunkSnapshotCommitter.commit(temporaryDirectory, UNIVERSE, record(address, payload), payload);
    }

    private static PlanetChunkSnapshotJournal.SnapshotRecord record(
            PlanetChunkAddress address, byte[] payload
    ) {
        return new PlanetChunkSnapshotJournal.SnapshotRecord(
                address, address.chunkX(), address.chunkZ(), 123L,
                payload.length, PlanetChunkSnapshotJournal.sha256Hex(payload)
        );
    }

    private static PlanetChunkAddress address(int x, int z) {
        return new PlanetChunkAddress(UNIVERSE, PLANET, x, z);
    }

    private static byte[] compressedChunkNbt(int x, int z, boolean includeSections) throws IOException {
        NbtCompound nbt = new NbtCompound();
        nbt.putInt("xPos", x);
        nbt.putInt("zPos", z);
        nbt.putInt("DataVersion", 3465);
        nbt.putString("Status", "minecraft:full");
        if (includeSections) {
            nbt.put("Sections", new NbtList());
            NbtList blockEntities = new NbtList();
            NbtCompound blockEntity = new NbtCompound();
            blockEntity.putString("id", "minecraft:chest");
            blockEntities.add(blockEntity);
            nbt.put("block_entities", blockEntities);
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        NbtIo.writeCompressed(nbt, output);
        return output.toByteArray();
    }
}
