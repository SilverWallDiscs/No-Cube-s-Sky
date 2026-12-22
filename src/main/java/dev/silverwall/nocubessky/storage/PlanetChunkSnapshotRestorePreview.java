package dev.silverwall.nocubessky.storage;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * Read-only preflight for a chunk snapshot before any future restoration attempt.
 *
 * <p>It verifies the write-ahead journal and payload envelope, then parses the
 * compressed vanilla chunk NBT using a bounded JDK-only reader. It never creates
 * a Minecraft Chunk or mutates a world.</p>
 */
public final class PlanetChunkSnapshotRestorePreview {
    public static final long MAX_DECOMPRESSED_NBT_BYTES = 128L * 1024L * 1024L;
    private static final int MAX_NBT_DEPTH = 64;
    private static final int MAX_COLLECTION_ENTRIES = 1_000_000;
    private static final int TAG_END = 0;
    private static final int TAG_BYTE = 1;
    private static final int TAG_SHORT = 2;
    private static final int TAG_INT = 3;
    private static final int TAG_LONG = 4;
    private static final int TAG_FLOAT = 5;
    private static final int TAG_DOUBLE = 6;
    private static final int TAG_BYTE_ARRAY = 7;
    private static final int TAG_STRING = 8;
    private static final int TAG_LIST = 9;
    private static final int TAG_COMPOUND = 10;
    private static final int TAG_INT_ARRAY = 11;
    private static final int TAG_LONG_ARRAY = 12;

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

        ChunkNbtInfo nbt = inspectCompressedNbt(
                compressedNbt, record.sourceChunkX(), record.sourceChunkZ());

        return new PreviewResult(
                address,
                nbt.xPos(),
                nbt.zPos(),
                nbt.dataVersion(),
                nbt.status(),
                nbt.sections(),
                nbt.blockEntities(),
                compressedNbt.length,
                stored.fileBytes(),
                stored.sha256()
        );
    }

    /**
     * Validates a detached compressed chunk NBT payload without reading or mutating archive files.
     * The bounded parser is shared by the read-only preview and DataFixer preparation pipeline.
     */
    public static ChunkNbtInfo inspectCompressedNbt(
            byte[] compressedNbt, int expectedChunkX, int expectedChunkZ
    ) throws IOException {
        Objects.requireNonNull(compressedNbt, "compressedNbt");
        ParsedChunkNbt parsed = parseChunkNbt(compressedNbt);
        if (parsed.xPos() != expectedChunkX || parsed.zPos() != expectedChunkZ) {
            throw new IOException("Chunk NBT coordinates do not match the expected source coordinates.");
        }
        if (parsed.dataVersion() <= 0 || parsed.status().isBlank()) {
            throw new IOException("Chunk NBT DataVersion or Status is invalid.");
        }
        return new ChunkNbtInfo(parsed.xPos(), parsed.zPos(), parsed.dataVersion(),
                parsed.status(), parsed.sections(), parsed.blockEntities());
    }

    private static ParsedChunkNbt parseChunkNbt(byte[] compressedNbt) throws IOException {
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(
                new LimitedInputStream(
                        new GZIPInputStream(new ByteArrayInputStream(compressedNbt)),
                        MAX_DECOMPRESSED_NBT_BYTES
                )))) {
            int rootType = input.readUnsignedByte();
            if (rootType != TAG_COMPOUND) {
                throw new IOException("Chunk NBT root must be a compound tag.");
            }
            input.readUTF(); // Root name

            Integer xPos = null;
            Integer zPos = null;
            Integer dataVersion = null;
            String status = null;
            Integer sections = null;
            Integer blockEntities = null;
            Set<String> rootKeys = new HashSet<>();

            while (true) {
                int type = input.readUnsignedByte();
                if (type == TAG_END) {
                    break;
                }
                String name = input.readUTF();
                if (!rootKeys.add(name)) {
                    throw new IOException("Chunk NBT contains duplicate root field '" + name + "'.");
                }

                switch (name) {
                    case "xPos" -> {
                        requireTagType(name, type, TAG_INT);
                        xPos = input.readInt();
                    }
                    case "zPos" -> {
                        requireTagType(name, type, TAG_INT);
                        zPos = input.readInt();
                    }
                    case "DataVersion" -> {
                        requireTagType(name, type, TAG_INT);
                        dataVersion = input.readInt();
                    }
                    case "Status" -> {
                        requireTagType(name, type, TAG_STRING);
                        status = input.readUTF();
                    }
                    case "sections" -> {
                        requireTagType(name, type, TAG_LIST);
                        sections = readCompoundList(input, name, 0);
                    }
                    case "block_entities" -> {
                        requireTagType(name, type, TAG_LIST);
                        blockEntities = readCompoundList(input, name, 0);
                    }
                    default -> skipTagPayload(input, type, 0);
                }
            }

            if (xPos == null || zPos == null || dataVersion == null || status == null || sections == null) {
                throw new IOException("Chunk NBT is missing one or more required fields: "
                        + "xPos, zPos, DataVersion, Status, sections.");
            }
            return new ParsedChunkNbt(
                    xPos, zPos, dataVersion, status, sections, blockEntities == null ? 0 : blockEntities
            );
        } catch (IllegalArgumentException invalidLength) {
            throw new IOException("Chunk NBT contains an invalid collection length.", invalidLength);
        }
    }

    private static int readCompoundList(DataInputStream input, String name, int depth) throws IOException {
        requireDepth(depth);
        int elementType = input.readUnsignedByte();
        int length = readCollectionLength(input, name);
        if (length > 0 && elementType != TAG_COMPOUND) {
            throw new IOException("Chunk NBT list '" + name + "' must contain compound tags.");
        }
        if (length == 0 && elementType != TAG_END && elementType != TAG_COMPOUND) {
            throw new IOException("Chunk NBT empty list '" + name + "' has an invalid element type.");
        }
        for (int index = 0; index < length; index++) {
            skipTagPayload(input, TAG_COMPOUND, depth + 1);
        }
        return length;
    }

    private static void skipTagPayload(DataInputStream input, int type, int depth) throws IOException {
        requireDepth(depth);
        switch (type) {
            case TAG_BYTE -> input.readByte();
            case TAG_SHORT -> input.readShort();
            case TAG_INT -> input.readInt();
            case TAG_LONG -> input.readLong();
            case TAG_FLOAT -> input.readFloat();
            case TAG_DOUBLE -> input.readDouble();
            case TAG_BYTE_ARRAY -> skipBytes(input, readCollectionLength(input, "byte array"));
            case TAG_STRING -> input.readUTF();
            case TAG_LIST -> {
                int elementType = input.readUnsignedByte();
                int length = readCollectionLength(input, "list");
                if (elementType == TAG_END && length > 0) {
                    throw new IOException("NBT list cannot contain TAG_End elements.");
                }
                for (int index = 0; index < length; index++) {
                    skipTagPayload(input, elementType, depth + 1);
                }
            }
            case TAG_COMPOUND -> {
                while (true) {
                    int childType = input.readUnsignedByte();
                    if (childType == TAG_END) {
                        break;
                    }
                    if (childType < TAG_BYTE || childType > TAG_LONG_ARRAY) {
                        throw new IOException("NBT compound contains an unknown tag type: " + childType);
                    }
                    input.readUTF();
                    skipTagPayload(input, childType, depth + 1);
                }
            }
            case TAG_INT_ARRAY -> skipBytes(input, (long) readCollectionLength(input, "int array") * Integer.BYTES);
            case TAG_LONG_ARRAY -> skipBytes(input, (long) readCollectionLength(input, "long array") * Long.BYTES);
            default -> throw new IOException("NBT contains an unsupported tag type: " + type);
        }
    }

    private static int readCollectionLength(DataInputStream input, String name) throws IOException {
        int length = input.readInt();
        if (length < 0 || length > MAX_COLLECTION_ENTRIES) {
            throw new IOException("NBT " + name + " length is outside the supported range.");
        }
        return length;
    }

    private static void requireTagType(String name, int actual, int expected) throws IOException {
        if (actual != expected) {
            throw new IOException("Chunk NBT field '" + name + "' has an invalid tag type.");
        }
    }

    private static void requireDepth(int depth) throws IOException {
        if (depth > MAX_NBT_DEPTH) {
            throw new IOException("Chunk NBT nesting exceeds the supported depth.");
        }
    }

    private static void skipBytes(DataInputStream input, long bytes) throws IOException {
        byte[] buffer = new byte[8192];
        while (bytes > 0L) {
            int read = input.read(buffer, 0, (int) Math.min(buffer.length, bytes));
            if (read < 0) {
                throw new IOException("Chunk NBT ended unexpectedly inside an array.");
            }
            bytes -= read;
        }
    }

    public record ChunkNbtInfo(int xPos, int zPos, int dataVersion, String status,
                                int sections, int blockEntities) {
    }

    private record ParsedChunkNbt(
            int xPos, int zPos, int dataVersion, String status, int sections, int blockEntities
    ) {
    }

    private static final class LimitedInputStream extends FilterInputStream {
        private final long maximumBytes;
        private long bytesRead;

        private LimitedInputStream(InputStream input, long maximumBytes) {
            super(input);
            this.maximumBytes = maximumBytes;
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value >= 0) {
                account(1);
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (length == 0) {
                return 0;
            }
            long remainingWithProbe = maximumBytes - bytesRead + 1L;
            int allowed = (int) Math.min(length, Math.max(1L, remainingWithProbe));
            int read = super.read(buffer, offset, allowed);
            if (read > 0) {
                account(read);
            }
            return read;
        }

        private void account(int count) throws IOException {
            bytesRead += count;
            if (bytesRead > maximumBytes) {
                throw new IOException("Decompressed chunk NBT exceeds "
                        + maximumBytes + " bytes.");
            }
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
