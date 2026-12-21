package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkPayloadStoreTest {
    private static final UUID UNIVERSE = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID PLANET = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_PLANET = UUID.fromString("30000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void saveAndLoadRoundTripsPayloadAndMetadata() throws IOException {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, -12, 37);
        byte[] payload = new byte[]{0, 1, 2, 3, 4, -1, 42};

        PlanetChunkPayloadStore.Receipt receipt = store.save(address, -12, 37, 123456L, payload);
        PlanetChunkPayloadStore.StoredPayload stored = store.load(address);

        assertTrue(store.exists(address));
        assertEquals(address, receipt.address());
        assertEquals(payload.length, receipt.payloadBytes());
        assertEquals(-12, stored.sourceChunkX());
        assertEquals(37, stored.sourceChunkZ());
        assertEquals(123456L, stored.capturedAtMillis());
        assertArrayEquals(payload, stored.compressedNbt());
        assertEquals(receipt.sha256(), stored.sha256());
        assertEquals(receipt.file(), store.filePathFor(address));
    }

    @Test
    void payloadFilesAreSeparatedByPlanetAndLogicalCoordinates() throws IOException {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress first = new PlanetChunkAddress(UNIVERSE, PLANET, 0, 0);
        PlanetChunkAddress otherPlanet = new PlanetChunkAddress(UNIVERSE, OTHER_PLANET, 0, 0);
        PlanetChunkAddress otherChunk = new PlanetChunkAddress(UNIVERSE, PLANET, 1, 0);

        store.save(first, 0, 0, 10L, new byte[]{1});
        store.save(otherPlanet, 0, 0, 10L, new byte[]{2});
        store.save(otherChunk, 1, 0, 10L, new byte[]{3});

        assertNotEquals(store.filePathFor(first), store.filePathFor(otherPlanet));
        assertNotEquals(store.filePathFor(first), store.filePathFor(otherChunk));
        assertArrayEquals(new byte[]{1}, store.load(first).compressedNbt());
        assertArrayEquals(new byte[]{2}, store.load(otherPlanet).compressedNbt());
        assertArrayEquals(new byte[]{3}, store.load(otherChunk).compressedNbt());
    }

    @Test
    void repeatedSaveAtomicallyReplacesThePreviousSnapshot() throws IOException {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 5, 6);
        store.save(address, 5, 6, 10L, new byte[]{1, 2});
        PlanetChunkPayloadStore.Receipt second = store.save(address, 5, 6, 20L, new byte[]{7, 8, 9});

        PlanetChunkPayloadStore.StoredPayload loaded = store.load(address);
        assertArrayEquals(new byte[]{7, 8, 9}, loaded.compressedNbt());
        assertEquals(20L, loaded.capturedAtMillis());
        assertEquals(second.sha256(), loaded.sha256());
        try (var files = Files.list(second.file().getParent())) {
            var storedFiles = files.toList();
            assertEquals(1, storedFiles.size());
            assertTrue(storedFiles.get(0).getFileName().toString().endsWith(".ncp"));
        }
    }

    @Test
    void corruptedPayloadIsRejectedByChecksumValidation() throws IOException {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 2, 3);
        var receipt = store.save(address, 2, 3, 100L, new byte[]{10, 20, 30});

        byte[] bytes = Files.readAllBytes(receipt.file());
        bytes[bytes.length - 1] ^= 0x7F;
        Files.write(receipt.file(), bytes);

        IOException failure = assertThrows(IOException.class, () -> store.load(address));
        assertTrue(failure.getMessage().contains("checksum"));
    }

    @Test
    void truncatedFilesAndWrongAddressesAreRejected() throws IOException {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 7, 8);
        var receipt = store.save(address, 7, 8, 100L, new byte[]{1, 2, 3, 4});
        PlanetChunkAddress wrong = new PlanetChunkAddress(UNIVERSE, PLANET, 7, 9);

        assertThrows(IOException.class, () -> store.load(wrong));
        Files.write(receipt.file(), new byte[]{1, 2, 3});
        assertThrows(IOException.class, () -> store.load(address));
    }

    @Test
    void rejectsForeignUniverseAndInvalidPayloadArguments() {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress foreign = new PlanetChunkAddress(UUID.randomUUID(), PLANET, 0, 0);
        PlanetChunkAddress local = new PlanetChunkAddress(UNIVERSE, PLANET, 0, 0);

        assertThrows(IllegalArgumentException.class, () -> store.filePathFor(foreign));
        assertThrows(IllegalArgumentException.class,
                () -> store.save(local, 0, 0, -1L, new byte[]{1}));
        assertThrows(IllegalArgumentException.class,
                () -> store.save(local, 0, 0, 0L, new byte[0]));
        assertThrows(IllegalArgumentException.class,
                () -> store.save(local, 0, 0, 0L,
                        new byte[PlanetChunkPayloadStore.MAX_PAYLOAD_BYTES + 1]));
    }

    @Test
    void deleteRemovesOnlyTheRequestedPlanetChunkPayload() throws IOException {
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress first = new PlanetChunkAddress(UNIVERSE, PLANET, 0, 0);
        PlanetChunkAddress second = new PlanetChunkAddress(UNIVERSE, OTHER_PLANET, 0, 0);
        store.save(first, 0, 0, 1L, new byte[]{1});
        store.save(second, 0, 0, 1L, new byte[]{2});

        assertTrue(store.delete(first));
        assertFalse(store.delete(first));
        assertFalse(store.exists(first));
        assertTrue(store.exists(second));
    }
}
