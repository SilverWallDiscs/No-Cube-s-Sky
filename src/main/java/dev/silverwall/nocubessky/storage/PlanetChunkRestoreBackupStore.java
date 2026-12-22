package dev.silverwall.nocubessky.storage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable, transaction-bound backup of the live chunk immediately before a
 * future restore. This class only persists compressed NBT; it never loads or
 * mutates Minecraft chunks.
 */
public final class PlanetChunkRestoreBackupStore {
    private static final int MAGIC = 0x4E435342; // NCSB
    private static final int FORMAT_VERSION = 1;
    private static final int DIGEST_BYTES = 32;
    private static final int HEADER_BYTES = 4 + 4 + 16 + 16 + 16 + 4 + 4 + 4 + 8 + 4 + DIGEST_BYTES;
    private static final int CHECKSUM_BYTES = DIGEST_BYTES;
    public static final int MAX_BACKUP_PAYLOAD_BYTES = PlanetChunkPayloadStore.MAX_PAYLOAD_BYTES;

    private final Path rootDirectory;
    private final UUID universeId;

    public PlanetChunkRestoreBackupStore(Path archiveRoot, UUID universeId) {
        this.rootDirectory = Objects.requireNonNull(archiveRoot, "archiveRoot")
                .toAbsolutePath().normalize().resolve(".restore-backups");
        this.universeId = Objects.requireNonNull(universeId, "universeId");
    }

    public Path filePathFor(PlanetChunkAddress address, UUID transactionId) {
        requireOwnedAddress(address);
        Objects.requireNonNull(transactionId, "transactionId");
        return rootDirectory.resolve(address.planetId().toString())
                .resolve(address.chunkX() + "_" + address.chunkZ() + "_" + transactionId + ".nbk");
    }

    public Receipt save(BackupRecord record, byte[] compressedNbt) throws IOException {
        Objects.requireNonNull(record, "record");
        Objects.requireNonNull(compressedNbt, "compressedNbt");
        requireOwnedAddress(record.address());
        if (compressedNbt.length == 0 || compressedNbt.length > MAX_BACKUP_PAYLOAD_BYTES
                || compressedNbt.length != record.payloadBytes()) {
            throw new IOException("Restore backup payload length is outside the supported range or mismatches metadata.");
        }

        byte[] payload = compressedNbt.clone();
        byte[] payloadDigest = sha256(payload);
        if (!MessageDigest.isEqual(payloadDigest, HexFormat.of().parseHex(record.payloadSha256()))) {
            throw new IOException("Restore backup payload SHA-256 does not match its metadata.");
        }

        Path destination = filePathFor(record.address(), record.transactionId());
        Files.createDirectories(destination.getParent());
        rejectUnsafePath(destination.getParent());
        if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
            throw new FileAlreadyExistsException(destination.toString(), null,
                    "A rollback backup already exists for this restore transaction; backups are immutable.");
        }

        byte[] header = encodeHeader(record, payloadDigest);
        MessageDigest checksumDigest = newDigest();
        checksumDigest.update(header);
        checksumDigest.update(payload);
        byte[] checksum = checksumDigest.digest();
        Path temporary = destination.resolveSibling(
                destination.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(temporary,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                writeFully(channel, ByteBuffer.wrap(header));
                writeFully(channel, ByteBuffer.wrap(payload));
                writeFully(channel, ByteBuffer.wrap(checksum));
                channel.force(true);
            }
            try {
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, destination);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
        return new Receipt(record, destination, Files.size(destination));
    }

    public StoredBackup load(PlanetChunkAddress address, UUID transactionId) throws IOException {
        requireOwnedAddress(address);
        Path source = filePathFor(address, transactionId);
        rejectUnsafePath(source.getParent());
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Restore rollback backup file is missing or is not a regular file.");
        }

        long fileBytes = Files.size(source);
        long minimumBytes = (long) HEADER_BYTES + CHECKSUM_BYTES + 1L;
        long maximumBytes = (long) HEADER_BYTES + MAX_BACKUP_PAYLOAD_BYTES + CHECKSUM_BYTES;
        if (fileBytes < minimumBytes || fileBytes > maximumBytes) {
            throw new IOException("Restore rollback backup file length is outside the supported range.");
        }
        byte[] encoded = Files.readAllBytes(source);
        if (encoded.length != fileBytes || encoded.length < HEADER_BYTES + CHECKSUM_BYTES) {
            throw new IOException("Restore rollback backup changed while being read.");
        }

        BackupRecord record;
        byte[] payloadDigest;
        try (DataInputStream input = new DataInputStream(
                new ByteArrayInputStream(Arrays.copyOf(encoded, HEADER_BYTES)))) {
            if (input.readInt() != MAGIC) {
                throw new IOException("Invalid restore rollback backup magic.");
            }
            int version = input.readInt();
            if (version != FORMAT_VERSION) {
                throw new IOException("Unsupported restore rollback backup format version: " + version);
            }
            UUID storedUniverseId = readUuid(input);
            UUID storedPlanetId = readUuid(input);
            UUID storedTransactionId = readUuid(input);
            PlanetChunkAddress storedAddress = new PlanetChunkAddress(
                    storedUniverseId, storedPlanetId, input.readInt(), input.readInt());
            int dataVersion = input.readInt();
            long capturedAtMillis = input.readLong();
            int payloadLength = input.readInt();
            payloadDigest = input.readNBytes(DIGEST_BYTES);
            if (payloadDigest.length != DIGEST_BYTES || input.available() != 0) {
                throw new EOFException("Restore rollback backup header is truncated.");
            }
            if (!address.equals(storedAddress) || !transactionId.equals(storedTransactionId)) {
                throw new IOException("Restore rollback backup belongs to another chunk or transaction.");
            }
            if (payloadLength <= 0 || payloadLength > MAX_BACKUP_PAYLOAD_BYTES
                    || encoded.length != HEADER_BYTES + payloadLength + CHECKSUM_BYTES) {
                throw new IOException("Restore rollback backup payload length is invalid.");
            }
            try {
                record = new BackupRecord(storedAddress, storedTransactionId, dataVersion,
                        capturedAtMillis, payloadLength, HexFormat.of().formatHex(payloadDigest));
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Restore rollback backup metadata is invalid.", invalid);
            }
        } catch (EOFException truncated) {
            throw new IOException("Restore rollback backup header is truncated.", truncated);
        }

        byte[] payload = Arrays.copyOfRange(encoded, HEADER_BYTES, HEADER_BYTES + record.payloadBytes());
        byte[] storedChecksum = Arrays.copyOfRange(encoded, HEADER_BYTES + record.payloadBytes(), encoded.length);
        MessageDigest checksumDigest = newDigest();
        checksumDigest.update(encoded, 0, HEADER_BYTES + record.payloadBytes());
        if (!MessageDigest.isEqual(storedChecksum, checksumDigest.digest())) {
            throw new IOException("Restore rollback backup envelope checksum mismatch.");
        }
        if (!MessageDigest.isEqual(payloadDigest, sha256(payload))) {
            throw new IOException("Restore rollback backup payload SHA-256 mismatch.");
        }
        return new StoredBackup(record, payload, fileBytes);
    }

    private byte[] encodeHeader(BackupRecord record, byte[] payloadDigest) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(HEADER_BYTES);
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(MAGIC);
            output.writeInt(FORMAT_VERSION);
            writeUuid(output, record.address().universeId());
            writeUuid(output, record.address().planetId());
            writeUuid(output, record.transactionId());
            output.writeInt(record.address().chunkX());
            output.writeInt(record.address().chunkZ());
            output.writeInt(record.dataVersion());
            output.writeLong(record.capturedAtMillis());
            output.writeInt(record.payloadBytes());
            output.write(payloadDigest);
        }
        byte[] header = bytes.toByteArray();
        if (header.length != HEADER_BYTES) {
            throw new IOException("Internal restore rollback backup header length mismatch.");
        }
        return header;
    }

    private void rejectUnsafePath(Path planetDirectory) throws IOException {
        if (Files.isSymbolicLink(rootDirectory) || Files.isSymbolicLink(planetDirectory)
                || (Files.exists(rootDirectory, LinkOption.NOFOLLOW_LINKS)
                && !Files.isDirectory(rootDirectory, LinkOption.NOFOLLOW_LINKS))
                || (Files.exists(planetDirectory, LinkOption.NOFOLLOW_LINKS)
                && !Files.isDirectory(planetDirectory, LinkOption.NOFOLLOW_LINKS))) {
            throw new IOException("Restore rollback backup path contains an unsafe directory entry.");
        }
    }

    private void requireOwnedAddress(PlanetChunkAddress address) {
        Objects.requireNonNull(address, "address");
        if (!universeId.equals(address.universeId())) {
            throw new IllegalArgumentException("Chunk address belongs to a different universe.");
        }
    }

    private static void writeFully(FileChannel channel, ByteBuffer buffer) throws IOException {
        while (buffer.hasRemaining()) {
            channel.write(buffer);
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
        return newDigest().digest(value);
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by Java.", impossible);
        }
    }

    public record BackupRecord(
            PlanetChunkAddress address,
            UUID transactionId,
            int dataVersion,
            long capturedAtMillis,
            int payloadBytes,
            String payloadSha256
    ) {
        public BackupRecord {
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(transactionId, "transactionId");
            Objects.requireNonNull(payloadSha256, "payloadSha256");
            if (dataVersion <= 0 || capturedAtMillis < 0L || payloadBytes <= 0
                    || payloadBytes > MAX_BACKUP_PAYLOAD_BYTES || !payloadSha256.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("Restore rollback backup metadata is invalid.");
            }
        }
    }

    public record Receipt(BackupRecord record, Path file, long fileBytes) {
        public Receipt {
            Objects.requireNonNull(record, "record");
            Objects.requireNonNull(file, "file");
            if (fileBytes <= 0L) {
                throw new IllegalArgumentException("Restore rollback backup file size must be positive.");
            }
        }
    }

    public record StoredBackup(BackupRecord record, byte[] compressedNbt, long fileBytes) {
        public StoredBackup {
            Objects.requireNonNull(record, "record");
            compressedNbt = Objects.requireNonNull(compressedNbt, "compressedNbt").clone();
            if (fileBytes <= 0L || compressedNbt.length != record.payloadBytes()) {
                throw new IllegalArgumentException("Stored restore rollback backup is invalid.");
            }
        }

        @Override
        public byte[] compressedNbt() {
            return compressedNbt.clone();
        }
    }
}
