package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkRestoreNativeNbtValidatorTest {
    private static final UUID UNIVERSE =
            UUID.fromString("c0000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("d0000000-0000-0000-0000-000000000001");

    @Test
    void decodesValidChunkWithMinecraftNativeNbtReader() throws IOException {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, -12, 31);
        var result = PlanetChunkRestoreNativeNbtValidator.validate(
                chunkNbt(-12, 31, 3465), address, 3465);

        assertEquals(address, result.address());
        assertEquals(-12, result.xPos());
        assertEquals(31, result.zPos());
        assertEquals(3465, result.dataVersion());
        assertEquals("minecraft:full", result.status());
        assertEquals(0, result.sections());
        assertEquals(0, result.blockEntities());
        assertTrue(result.rootFields() >= 5);
    }

    @Test
    void rejectsNativeDecodeWhenExpectedCoordinatesDiffer() throws IOException {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 0, 1);
        assertThrows(IOException.class,
                () -> PlanetChunkRestoreNativeNbtValidator.validate(chunkNbt(0, 2, 3465), address, 3465));
    }

    @Test
    void rejectsNativeDecodeWhenExpectedDataVersionDiffers() throws IOException {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 4, -5);
        assertThrows(IOException.class,
                () -> PlanetChunkRestoreNativeNbtValidator.validate(chunkNbt(4, -5, 3465), address, 4000));
    }

    @Test
    void rejectsCorruptGzipPayload() {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 4, 5);
        assertThrows(IOException.class,
                () -> PlanetChunkRestoreNativeNbtValidator.validate(new byte[]{1, 2, 3}, address, 3465));
    }

    private static byte[] chunkNbt(int x, int z, int dataVersion) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeByte(10);
            out.writeUTF("");
            writeInt(out, "xPos", x);
            writeInt(out, "zPos", z);
            writeInt(out, "DataVersion", dataVersion);
            out.writeByte(8);
            out.writeUTF("Status");
            out.writeUTF("minecraft:full");
            out.writeByte(9);
            out.writeUTF("sections");
            out.writeByte(0);
            out.writeInt(0);
            out.writeByte(0);
        }
        return bytes.toByteArray();
    }

    private static void writeInt(DataOutputStream out, String name, int value) throws IOException {
        out.writeByte(3);
        out.writeUTF(name);
        out.writeInt(value);
    }
}
