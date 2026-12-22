package dev.silverwall.nocubessky.storage;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/**
 * Separate, crash-conscious storage for DataFixer-normalized snapshots.
 * The source .ncp payload and its .txn journal are never replaced.
 */
public final class PlanetChunkSnapshotPreparedStore {
    private static final int MAGIC = 0x4E435350; // NCSP
    private static final int FORMAT_VERSION = 1;
    private static final int SHA256_BYTES = 32;
    private static final int HEADER_BYTES = 4 + 4 + 16 + 16 + 4 + 4 + 4 + 4 + 8 + 32 + 4 + 32;
    public static final int MAX_PREPARED_PAYLOAD_BYTES = PlanetChunkPayloadStore.MAX_PAYLOAD_BYTES;

    private final Path rootDirectory;
    private final UUID universeId;

    public PlanetChunkSnapshotPreparedStore(Path archiveRoot, UUID universeId) {
        this.rootDirectory = Objects.requireNonNull(archiveRoot, "archiveRoot")
                .toAbsolutePath().normalize().resolve(".prepared-snapshots");
        this.universeId = Objects.requireNonNull(universeId, "universeId");
    }

    public Path filePathFor(PlanetChunkAddress address) {
        requireOwnedAddress(address);
        return rootDirectory.resolve(address.planetId().toString())
                .resolve(address.chunkX() + "_" + address.chunkZ() + ".ncr");
    }

    public Receipt save(PreparedSnapshotRecord record, byte[] compressedNbt) throws IOException {
        Objects.requireNonNull(record, "record");
        Objects.requireNonNull(compressedNbt, "compressedNbt");
        requireOwnedAddress(record.address());
        if (compressedNbt.length == 0 || compressedNbt.length > MAX_PREPARED_PAYLOAD_BYTES
                || compressedNbt.length != record.payloadBytes()) {
            throw new IOException("Prepared NBT payload length is outside the supported range or mismatches metadata.");
        }
        byte[] payload = compressedNbt.clone();
        byte[] digest = sha256(payload);
        if (!HexFormat.of().formatHex(digest).equals(record.payloadSha256())) {
            throw new IOException("Prepared NBT SHA-256 does not match its metadata.");
        }

        Path destination = filePathFor(record.address());
        Files.createDirectories(destination.getParent());
        rejectSymbolicDirectory(destination.getParent());
        Path temporary = destination.resolveSibling(
                destination.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(temporary,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                DataOutputStream output = new DataOutputStream(Channels.newOutputStream(channel));
                output.writeInt(MAGIC);
                output.writeInt(FORMAT_VERSION);
                writeUuid(output, record.address().universeId());
                writeUuid(output, record.address().planetId());
                output.writeInt(record.address().chunkX());
                output.writeInt(record.address().chunkZ());
                output.writeInt(record.sourceDataVersion());
                output.writeInt(record.targetDataVersion());
                output.writeLong(record.preparedAtMillis());
                output.write(HexFormat.of().parseHex(record.sourceSnapshotSha256()));
                output.writeInt(payload.length);
                output.write(digest);
                output.write(payload);
                output.flush();
                channel.force(true);
            }
            try {
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
        return new Receipt(record, destination, Files.size(destination));
    }

    public StoredPreparedSnapshot load(PlanetChunkAddress address) throws IOException {
        requireOwnedAddress(address);
        Path source = filePathFor(address);
        rejectSymbolicDirectory(source.getParent());
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Prepared snapshot file is missing.");
        }
        long fileBytes = Files.size(source);
        if (fileBytes < HEADER_BYTES || fileBytes > HEADER_BYTES + (long) MAX_PREPARED_PAYLOAD_BYTES) {
            throw new IOException("Prepared snapshot file length is outside the supported range.");
        }

        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(Files.readAllBytes(source)))) {
            if (input.readInt() != MAGIC) {
                throw new IOException("Invalid prepared snapshot magic.");
            }
            int formatVersion = input.readInt();
            if (formatVersion != FORMAT_VERSION) {
                throw new IOException("Unsupported prepared snapshot format version: " + formatVersion);
            }
            PlanetChunkAddress storedAddress = new PlanetChunkAddress(
                    readUuid(input), readUuid(input), input.readInt(), input.readInt());
            int sourceDataVersion = input.readInt();
            int targetDataVersion = input.readInt();
            long preparedAtMillis = input.readLong();
            byte[] sourceDigest = input.readNBytes(SHA256_BYTES);
            int payloadLength = input.readInt();
            byte[] payloadDigest = input.readNBytes(SHA256_BYTES);
            if (!address.equals(storedAddress)) {
                throw new IOException("Prepared snapshot identity does not match its requested address.");
            }
            if (sourceDigest.length != SHA256_BYTES || payloadDigest.length != SHA256_BYTES
                    || payloadLength <= 0 || payloadLength > MAX_PREPARED_PAYLOAD_BYTES) {
                throw new IOException("Prepared snapshot metadata is truncated or invalid.");
            }
            byte[] payload = input.readNBytes(payloadLength);
            if (payload.length != payloadLength || input.read() != -1) {
                throw new IOException("Prepared snapshot payload is truncated or contains trailing bytes.");
            }
            byte[] actualDigest = sha256(payload);
            if (!MessageDigest.isEqual(payloadDigest, actualDigest)) {
                throw new IOException("Prepared snapshot payload SHA-256 mismatch.");
            }
            PreparedSnapshotRecord record;
            try {
                record = new PreparedSnapshotRecord(storedAddress, sourceDataVersion, targetDataVersion,
                        preparedAtMillis, HexFormat.of().formatHex(sourceDigest), payloadLength,
                        HexFormat.of().formatHex(actualDigest));
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Prepared snapshot metadata is invalid.", invalid);
            }
            return new StoredPreparedSnapshot(record, payload, fileBytes);
        } catch (EOFException truncated) {
            throw new IOException("Prepared snapshot file is truncated.", truncated);
        }
    }

    private void rejectSymbolicDirectory(Path directory) throws IOException {
        if (Files.isSymbolicLink(rootDirectory) || Files.isSymbolicLink(directory)
                || (Files.exists(directory, LinkOption.NOFOLLOW_LINKS)
                && !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS))) {
            throw new IOException("Prepared snapshot path contains an unsafe directory entry.");
        }
    }

    private void requireOwnedAddress(PlanetChunkAddress address) {
        Objects.requireNonNull(address, "address");
        if (!universeId.equals(address.universeId())) {
            throw new IllegalArgumentException("Chunk address belongs to a different universe.");
        }
    }

    private static void writeUuid(DataOutputStream output, UUID value) throws IOException {
        output.writeLong(value.getMostSignificantBits());
        output.writeLong(value.getLeastSignificantBits());
    }

    private static UUID readUuid(DataInputStream input) throws IOException {
        return new UUID(input.readLong(), input.readLong());
    }

    private static byte[] sha256(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by Java.", impossible);
        }
    }

    public record PreparedSnapshotRecord(
            PlanetChunkAddress address,
            int sourceDataVersion,
            int targetDataVersion,
            long preparedAtMillis,
            String sourceSnapshotSha256,
            int payloadBytes,
            String payloadSha256
    ) {
        public PreparedSnapshotRecord {
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(sourceSnapshotSha256, "sourceSnapshotSha256");
            Objects.requireNonNull(payloadSha256, "payloadSha256");
            if (sourceDataVersion <= 0 || targetDataVersion <= 0 || targetDataVersion < sourceDataVersion
                    || preparedAtMillis < 0L || payloadBytes <= 0
                    || payloadBytes > MAX_PREPARED_PAYLOAD_BYTES
                    || !sourceSnapshotSha256.matches("[0-9a-f]{64}")
                    || !payloadSha256.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("Prepared snapshot metadata is invalid.");
            }
        }
    }

    public record Receipt(PreparedSnapshotRecord record, Path file, long fileBytes) {
        public Receipt {
            Objects.requireNonNull(record, "record");
            Objects.requireNonNull(file, "file");
            if (fileBytes <= 0L) {
                throw new IllegalArgumentException("Prepared snapshot file size must be positive.");
            }
        }
    }

    public record StoredPreparedSnapshot(PreparedSnapshotRecord record, byte[] compressedNbt, long fileBytes) {
        public StoredPreparedSnapshot {
            Objects.requireNonNull(record, "record");
            compressedNbt = Objects.requireNonNull(compressedNbt, "compressedNbt").clone();
            if (fileBytes <= 0L || compressedNbt.length != record.payloadBytes()) {
                throw new IllegalArgumentException("Stored prepared snapshot is invalid.");
            }
        }

        @Override
        public byte[] compressedNbt() {
            return compressedNbt.clone();
        }
    }
}
