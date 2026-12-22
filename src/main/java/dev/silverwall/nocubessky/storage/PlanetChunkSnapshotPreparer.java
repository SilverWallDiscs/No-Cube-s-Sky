package dev.silverwall.nocubessky.storage;

import com.mojang.datafixers.DataFixer;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Produces a DataFixer-normalized copy of an archived chunk snapshot.
 * The source journal/payload remain untouched and no live world is accessed.
 */
public final class PlanetChunkSnapshotPreparer {
    private PlanetChunkSnapshotPreparer() {
    }

    public static PlanetChunkSnapshotPreparedStore.Receipt prepare(
            Path archiveRoot,
            PlanetChunkAddress address,
            DataFixer dataFixer,
            int targetDataVersion
    ) throws IOException {
        Objects.requireNonNull(archiveRoot, "archiveRoot");
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(dataFixer, "dataFixer");
        if (targetDataVersion <= 0) {
            throw new IllegalArgumentException("Target data version must be positive.");
        }

        PlanetChunkSnapshotRestorePreview.PreviewResult sourcePreview =
                PlanetChunkSnapshotRestorePreview.inspect(archiveRoot, address);
        validateDataVersionRange(sourcePreview.dataVersion(), targetDataVersion);

        PlanetChunkPayloadStore sourceStore =
                new PlanetChunkPayloadStore(archiveRoot, address.universeId());
        PlanetChunkPayloadStore.StoredPayload source = sourceStore.load(address);
        if (!source.sha256().equals(sourcePreview.sha256())
                || source.sourceChunkX() != sourcePreview.sourceChunkX()
                || source.sourceChunkZ() != sourcePreview.sourceChunkZ()) {
            throw new IOException("Source snapshot changed after its restore preflight.");
        }

        NbtCompound sourceNbt = NbtIo.readCompressed(new ByteArrayInputStream(source.compressedNbt()));
        if (sourceNbt.getInt("DataVersion") != sourcePreview.dataVersion()) {
            throw new IOException("Source NBT DataVersion changed after its restore preflight.");
        }

        // DataFixer operates on a detached NBT copy; the archived byte array is never mutated.
        NbtCompound fixedNbt = DataFixTypes.CHUNK.update(
                dataFixer, sourceNbt.copy(), sourcePreview.dataVersion(), targetDataVersion);
        if (fixedNbt == null) {
            throw new IOException("Minecraft DataFixer returned no chunk NBT.");
        }
        fixedNbt.putInt("DataVersion", targetDataVersion);

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        NbtIo.writeCompressed(fixedNbt, output);
        byte[] preparedNbt = output.toByteArray();
        if (preparedNbt.length == 0
                || preparedNbt.length > PlanetChunkSnapshotPreparedStore.MAX_PREPARED_PAYLOAD_BYTES) {
            throw new IOException("Prepared chunk NBT exceeds the supported compressed size limit.");
        }

        PlanetChunkSnapshotRestorePreview.ChunkNbtInfo preparedInfo =
                PlanetChunkSnapshotRestorePreview.inspectCompressedNbt(
                        preparedNbt, sourcePreview.sourceChunkX(), sourcePreview.sourceChunkZ());
        if (preparedInfo.dataVersion() != targetDataVersion) {
            throw new IOException("Prepared NBT did not retain the requested target DataVersion.");
        }

        String preparedDigest = PlanetChunkSnapshotJournal.sha256Hex(preparedNbt);
        PlanetChunkSnapshotPreparedStore.PreparedSnapshotRecord record =
                new PlanetChunkSnapshotPreparedStore.PreparedSnapshotRecord(
                        address,
                        sourcePreview.dataVersion(),
                        targetDataVersion,
                        System.currentTimeMillis(),
                        source.sha256(),
                        preparedNbt.length,
                        preparedDigest
                );
        return new PlanetChunkSnapshotPreparedStore(archiveRoot, address.universeId())
                .save(record, preparedNbt);
    }

    public static void validateDataVersionRange(int sourceDataVersion, int targetDataVersion)
            throws IOException {
        if (sourceDataVersion <= 0 || targetDataVersion <= 0) {
            throw new IOException("Source and target DataVersion must be positive.");
        }
        if (sourceDataVersion > targetDataVersion) {
            throw new IOException("Snapshot comes from a newer DataVersion than this server; downgrade is refused.");
        }
    }
}
