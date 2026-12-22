package dev.silverwall.nocubessky.storage;

import net.minecraft.nbt.NbtIo;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.ChunkSerializer;
import net.minecraft.world.chunk.WorldChunk;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Objects;

/**
 * Serializes an already-loaded live chunk to Minecraft's native compressed NBT
 * representation. It never requests a new chunk load and never modifies the
 * source WorldChunk.
 */
public final class ServerWorldChunkPayloadCapture {
    private ServerWorldChunkPayloadCapture() {
    }

    public static byte[] capture(ServerWorld world, int chunkX, int chunkZ) throws IOException {
        Objects.requireNonNull(world, "world");
        if (!world.getServer().isOnThread()) {
            throw new IllegalStateException("Chunk payload capture must run on the server thread.");
        }
        WorldChunk chunk = world.getChunkManager().getWorldChunk(chunkX, chunkZ);
        if (chunk == null) {
            throw new IllegalStateException("The requested chunk is not currently loaded.");
        }
        return capture(world, chunk);
    }

    /** Captures a chunk supplied by an unload callback while it is still attached to the world. */
    public static byte[] capture(ServerWorld world, WorldChunk chunk) throws IOException {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(chunk, "chunk");
        if (!world.getServer().isOnThread()) {
            throw new IllegalStateException("Chunk payload capture must run on the server thread.");
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        NbtIo.writeCompressed(ChunkSerializer.serialize(world, chunk), output);
        byte[] payload = output.toByteArray();
        if (payload.length == 0 || payload.length > PlanetChunkPayloadStore.MAX_PAYLOAD_BYTES) {
            throw new IOException("Serialized chunk payload exceeds the supported size limit.");
        }
        return payload;
    }
}
