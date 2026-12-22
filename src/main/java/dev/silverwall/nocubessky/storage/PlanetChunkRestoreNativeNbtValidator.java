package dev.silverwall.nocubessky.storage;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Objects;

/**
 * Runs Minecraft 1.20.1's native NBT decoder against a bounded, detached chunk payload.
 * This parses NBT only; it does not deserialize a ProtoChunk, access POI storage or touch a world.
 */
public final class PlanetChunkRestoreNativeNbtValidator {
    private PlanetChunkRestoreNativeNbtValidator() {
    }

    public static ValidationResult validate(
            byte[] compressedNbt, PlanetChunkAddress address, int expectedDataVersion
    ) throws IOException {
        Objects.requireNonNull(compressedNbt, "compressedNbt");
        Objects.requireNonNull(address, "address");
        if (expectedDataVersion <= 0) {
            throw new IllegalArgumentException("Expected chunk DataVersion must be positive.");
        }

        // Run the strict bounded parser first so the native decoder only sees payloads
        // already proven to fit the archive's 128 MiB decompressed-NBT limit.
        PlanetChunkSnapshotRestorePreview.ChunkNbtInfo bounded =
                PlanetChunkSnapshotRestorePreview.inspectCompressedNbt(
                        compressedNbt, address.chunkX(), address.chunkZ());
        if (bounded.dataVersion() != expectedDataVersion) {
            throw new IOException("Chunk NBT DataVersion does not match the expected native-decoder target.");
        }

        final NbtCompound root;
        try {
            root = NbtIo.readCompressed(new ByteArrayInputStream(compressedNbt));
        } catch (IOException | RuntimeException invalid) {
            throw new IOException("Minecraft's native NBT decoder rejected the compressed chunk payload.", invalid);
        }

        if (root.getType("xPos") != NbtElement.INT_TYPE
                || root.getType("zPos") != NbtElement.INT_TYPE
                || root.getType("DataVersion") != NbtElement.INT_TYPE
                || root.getType("Status") != NbtElement.STRING_TYPE
                || root.getType("sections") != NbtElement.LIST_TYPE) {
            throw new IOException("Minecraft-decoded chunk NBT is missing required typed root fields.");
        }
        if (root.getInt("xPos") != address.chunkX() || root.getInt("zPos") != address.chunkZ()) {
            throw new IOException("Minecraft-decoded chunk NBT coordinates do not match the transaction address.");
        }
        if (root.getInt("DataVersion") != expectedDataVersion || root.getString("Status").isBlank()) {
            throw new IOException("Minecraft-decoded chunk NBT DataVersion or Status is invalid.");
        }

        NbtList sections = root.getList("sections", NbtElement.COMPOUND_TYPE);
        if (sections.size() != bounded.sections()) {
            throw new IOException("Minecraft-decoded section count does not match the bounded NBT inspection.");
        }

        int blockEntityCount = 0;
        if (root.contains("block_entities")) {
            if (root.getType("block_entities") != NbtElement.LIST_TYPE) {
                throw new IOException("Minecraft-decoded block_entities field is not an NBT list.");
            }
            NbtList blockEntities = root.getList("block_entities", NbtElement.COMPOUND_TYPE);
            if (blockEntities.size() != bounded.blockEntities()) {
                throw new IOException("Minecraft-decoded block entity count does not match the bounded NBT inspection.");
            }
            blockEntityCount = blockEntities.size();
        } else if (bounded.blockEntities() != 0) {
            throw new IOException("Minecraft-decoded chunk NBT lost its block_entities list.");
        }

        return new ValidationResult(
                address,
                root.getInt("xPos"),
                root.getInt("zPos"),
                root.getInt("DataVersion"),
                root.getString("Status"),
                sections.size(),
                blockEntityCount,
                root.getSize()
        );
    }

    public record ValidationResult(
            PlanetChunkAddress address,
            int xPos,
            int zPos,
            int dataVersion,
            String status,
            int sections,
            int blockEntities,
            int rootFields
    ) {
        public ValidationResult {
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(status, "status");
            if (dataVersion <= 0 || status.isBlank() || sections < 0 || blockEntities < 0 || rootFields < 5
                    || xPos != address.chunkX() || zPos != address.chunkZ()) {
                throw new IllegalArgumentException("Minecraft native chunk NBT validation result is invalid.");
            }
        }
    }
}
