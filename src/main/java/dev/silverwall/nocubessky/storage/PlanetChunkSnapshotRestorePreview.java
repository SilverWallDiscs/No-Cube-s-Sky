package dev.silverwall.nocubessky.storage;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtTagSizeTracker;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.zip.GZIPInputStream;

/**
 * Read-only preflight for a chunk snapshot before any future restoration attempt.
 *
 * <p>It verifies the write-ahead journal and payload envelope, parses the
 * compressed vanilla chunk NBT with a decompressed-size limit, and checks
 * structural identity. It never creates a Minecraft Chunk or mutates a world.</p>
 */
public final class PlanetChunkSnapshotRestorePreview {
    public static final long MAX_DECOMPRESSED_NBT_BYTES = 128L * 1024L * 1024L;

    private PlanetChunkSnapshotRestorePreview() {
    }

    public static PreviewResult inspect(Path archiveRoot, PlanetChunkAddress address) throws IOException {
        Objects.requireNonNull(archiveRoot, "archiveRoot");
        Objects.requireNonNull(address, "address");

        Path normalizedRoot = archiveRoot.toAbsolutePath().normalize();
        PlanetChunkSnapshotJournal journal =
                new PlanetChunkSnapshotJournal(normalizedRoot, address.universeId());
        PlanetChunkSnapshotJournal.SnapshotRecord record = journal.read(address)
                .orElseThrow(() -> new IOException("Snapshot journal record is missing for " + address + "."));
        PlanetChunkPayloadStore store = new PlanetChunkPayloadStore(normalizedRoot, address.universeId());
        PlanetChunkPayloadStore.StoredPayload stored = store.load(address);
        byte[] compressedNbt = stored.compressedNbt();

        if (!stored.address().equals(record.address())
                || stored.sourceChunkX() != record.sourceChunkX()
                || stored.sourceChunkZ() != record.sourceChunkZ()
                || stored.capturedAtMillis() != record.capturedAtMillis()
                || compressedNbt.length != record.payloadBytes()
                || !stored.sha256().equals(record.payloadSha256())
                || !PlanetChunkSnapshotJournal.sha256Hex(compressedNbt).equals(record.payloadSha256())) {
            throw new IOException("Snapshot payload metadata or SHA-256 does not match its journal intent.");
        }

        NbtCompound nbt = readBoundedCompressedNbt(compressedNbt);
        requireType(nbt, "xPos", NbtElement.INT_TYPE);
        requireType(nbt, "zPos", NbtElement.INT_TYPE);
        requireType(nbt, "DataVersion", NbtElement.INT_TYPE);
        requireType(nbt, "Status", NbtElement.STRING_TYPE);
        requireType(nbt, "Sections", NbtElement.LIST_TYPE);

        int sourceChunkX = nbt.getInt("xPos");
        int sourceChunkZ = nbt.getInt("zPos");
        if (sourceChunkX != record.sourceChunkX() || sourceChunkZ != record.sourceChunkZ()) {
            throw new IOException("Chunk NBT coordinates do not match the journal source coordinates.");
        }

        int dataVersion = nbt.getInt("DataVersion");
        if (dataVersion <= 0) {
            throw new IOException("Chunk NBT DataVersion must be a positive integer.");
        }
        String status = nbt.getString("Status");
        if (status.isBlank()) {
            throw new IOException("Chunk NBT Status must not be empty.");
        }

        NbtList sections = nbt.getList("Sections", NbtElement.COMPOUND_TYPE);
        int blockEntityCount = 0;
        if (nbt.contains("block_entities")) {
            requireType(nbt, "block_entities", NbtElement.LIST_TYPE);
            blockEntityCount = nbt.getList("block_entities", NbtElement.COMPOUND_TYPE).size();
        }

        return new PreviewResult(
                address,
                sourceChunkX,
                sourceChunkZ,
                dataVersion,
                status,
                sections.size(),
                blockEntityCount,
                compressedNbt.length,
                stored.fileBytes(),
                stored.sha256()
        );
    }

    private static NbtCompound readBoundedCompressedNbt(byte[] compressedNbt) throws IOException {
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(new ByteArrayInputStream(compressedNbt))))) {
            return NbtIo.read(input, new NbtTagSizeTracker(MAX_DECOMPRESSED_NBT_BYTES));
        } catch (RuntimeException invalidOrOversized) {
            throw new IOException(
                    "Chunk NBT exceeds the supported decompressed size or contains invalid tags.",
                    invalidOrOversized
            );
        }
    }

    private static void requireType(NbtCompound nbt, String key, int expectedType) throws IOException {
        if (!nbt.contains(key, expectedType)) {
            throw new IOException("Chunk NBT is missing required field '" + key + "' or its type is invalid.");
        }
    }

    public record PreviewResult(
            PlanetChunkAddress address,
            int sourceChunkX,
            int sourceChunkZ,
            int dataVersion,
            String status,
            int sections,
            int blockEntities,
            int payloadBytes,
            long fileBytes,
            String sha256
    ) {
        public PreviewResult {
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(sha256, "sha256");
            if (dataVersion <= 0 || status.isBlank() || sections < 0 || blockEntities < 0
                    || payloadBytes <= 0 || fileBytes <= 0L || !sha256.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("Snapshot restore-preview metadata is invalid.");
            }
        }
    }
}
