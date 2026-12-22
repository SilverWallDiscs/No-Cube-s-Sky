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
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Durable write-ahead journal for the latest snapshot transaction of each
 * logical planet chunk.
 *
 * <p>The journal intent is forced to disk before the payload archive is written.
 * A recovery pass verifies the archived payload against this record, then
 * idempotently reconciles the persistent chunk manifest. Records are retained
 * after a successful transaction so the manifest can be rebuilt again if a
 * later save is interrupted.</p>
 */
public final class PlanetChunkSnapshotJournal {
    private static final int MAGIC = 0x4E43534A; // NCSJ
    private static final int FORMAT_VERSION = 1;
    private static final int SHA256_BYTES = 32;
    private static final int RECORD_BODY_BYTES = 100;
    private static final int RECORD_BYTES = RECORD_BODY_BYTES + SHA256_BYTES;

    private final Path rootDirectory;
    private final UUID universeId;

    public PlanetChunkSnapshotJournal(Path rootDirectory, UUID universeId) {
        this.rootDirectory = Objects.requireNonNull(rootDirectory, "rootDirectory")
                .toAbsolutePath().normalize();
        this.universeId = Objects.requireNonNull(universeId, "universeId");
    }

    public UUID universeId() {
        return universeId;
    }

    public Path filePathFor(PlanetChunkAddress address) {
        requireOwnedAddress(address);
        return rootDirectory.resolve(".snapshot-journal")
                .resolve(address.planetId().toString())
                .resolve(address.chunkX() + "_" + address.chunkZ() + ".txn");
    }

    /**
     * Writes the intent for a snapshot transaction before its payload is committed.
     * Replacing the same logical chunk's record is atomic where supported.
     */
    public void writeIntent(SnapshotRecord record) throws IOException {
        Objects.requireNonNull(record, "record");
        requireOwnedAddress(record.address());

        byte[] encoded = encode(record);
        Path destination = filePathFor(record.address());
        Files.createDirectories(destination.getParent());
        Path temporary = destination.resolveSibling(
                destination.getFileName() + "." + UUID.randomUUID() + ".tmp"
        );

        try {
            try (FileChannel channel = FileChannel.open(
                    temporary,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE
            )) {
                ByteBuffer buffer = ByteBuffer.wrap(encoded);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(true);
            }

            try {
                Files.move(
                        temporary,
                        destination,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING
                );
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /**
     * Reads and validates the latest transaction record for the requested chunk.
     */
    public Optional<SnapshotRecord> read(PlanetChunkAddress address) throws IOException {
        requireOwnedAddress(address);
        Path source = filePathFor(address);
        if (!Files.isRegularFile(source)) {
            return Optional.empty();
        }

        if (Files.size(source) != RECORD_BYTES) {
            throw new IOException("Snapshot journal record has an invalid length.");
        }
        byte[] encoded = Files.readAllBytes(source);
        if (encoded.length != RECORD_BYTES) {
            throw new IOException("Snapshot journal record changed while being read.");
        }

        byte[] body = Arrays.copyOf(encoded, RECORD_BODY_BYTES);
        byte[] expectedRecordChecksum = Arrays.copyOfRange(
                encoded, RECORD_BODY_BYTES, RECORD_BYTES
        );
        byte[] actualRecordChecksum = sha256(body);
        if (!MessageDigest.isEqual(expectedRecordChecksum, actualRecordChecksum)) {
            throw new IOException("Snapshot journal record checksum mismatch.");
        }

        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(body))) {
            if (input.readInt() != MAGIC) {
                throw new IOException("Invalid snapshot journal magic.");
            }
            int version = input.readInt();
            if (version != FORMAT_VERSION) {
                throw new IOException("Unsupported snapshot journal version: " + version);
            }

            PlanetChunkAddress storedAddress = new PlanetChunkAddress(
                    readUuid(input),
                    readUuid(input),
                    input.readInt(),
                    input.readInt()
            );
            int sourceChunkX = input.readInt();
            int sourceChunkZ = input.readInt();
            long capturedAtMillis = input.readLong();
            int payloadBytes = input.readInt();
            byte[] payloadChecksum = input.readNBytes(SHA256_BYTES);
            if (payloadChecksum.length != SHA256_BYTES || input.available() != 0) {
                throw new EOFException("Snapshot journal record is truncated or contains trailing data.");
            }

            if (!address.equals(storedAddress)) {
                throw new IOException("Snapshot journal identity does not match the requested chunk.");
            }

            try {
                return Optional.of(new SnapshotRecord(
                        storedAddress,
                        sourceChunkX,
                        sourceChunkZ,
                        capturedAtMillis,
                        payloadBytes,
                        HexFormat.of().formatHex(payloadChecksum)
                ));
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Snapshot journal metadata is invalid.", invalid);
            }
        } catch (EOFException truncated) {
            throw new IOException("Snapshot journal record is truncated.", truncated);
        }
    }

    /**
     * Compatibility collector for callers that need an immutable scan result.
     * Startup recovery uses scanStreaming to avoid materializing the complete journal tree.
     */
    public ScanResult scan() throws IOException {
        List<SnapshotRecord> records = new ArrayList<>();
        List<ScanIssue> issues = new ArrayList<>();
        try {
            scanStreaming(new ScanListener() {
                @Override
                public void onRecord(SnapshotRecord record) {
                    records.add(record);
                }

                @Override
                public void onIssue(ScanIssue issue) {
                    issues.add(issue);
                }
            });
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Snapshot journal scan was interrupted.", interrupted);
        }
        records.sort(Comparator
                .comparing((SnapshotRecord record) -> record.address().planetId().toString())
                .thenComparingInt(record -> record.address().chunkX())
                .thenComparingInt(record -> record.address().chunkZ()));
        return new ScanResult(records, issues);
    }

    /**
     * Streams validated records and scan issues without retaining a collection.
     * The listener can block the scanning worker to apply back-pressure.
     */
    public ScanSummary scanStreaming(ScanListener listener) throws IOException, InterruptedException {
        Objects.requireNonNull(listener, "listener");
        Path journalDirectory = rootDirectory.resolve(".snapshot-journal");
        if (!Files.exists(journalDirectory, LinkOption.NOFOLLOW_LINKS)) {
            return new ScanSummary(0, 0);
        }
        if (!Files.isDirectory(journalDirectory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Snapshot journal root is not a directory.");
        }
        int recordCount = 0;
        int issueCount = 0;
        try (DirectoryStream<Path> planetDirectories = Files.newDirectoryStream(journalDirectory)) {
            for (Path planetDirectory : planetDirectories) {
                if (!Files.isDirectory(planetDirectory, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                UUID planetId;
                String planetDirectoryName = planetDirectory.getFileName().toString();
                try {
                    planetId = UUID.fromString(planetDirectoryName);
                    if (!planetId.toString().equals(planetDirectoryName)) {
                        throw new IllegalArgumentException("Planet directory UUID is not canonical.");
                    }
                } catch (IllegalArgumentException invalidDirectory) {
                    listener.onIssue(new ScanIssue(planetDirectory.toString(),
                            String.valueOf(invalidDirectory.getMessage())));
                    issueCount++;
                    continue;
                }
                try (DirectoryStream<Path> journalFiles = Files.newDirectoryStream(planetDirectory)) {
                    for (Path journalFile : journalFiles) {
                        if (!Files.isRegularFile(journalFile, LinkOption.NOFOLLOW_LINKS)) {
                            continue;
                        }
                        String fileName = journalFile.getFileName().toString();
                        if (!fileName.endsWith(".txn")) {
                            continue;
                        }
                        try {
                            String coordinates = fileName.substring(0, fileName.length() - 4);
                            int separator = coordinates.indexOf('_');
                            if (separator <= 0 || separator != coordinates.lastIndexOf('_')
                                    || separator == coordinates.length() - 1) {
                                throw new IllegalArgumentException(
                                        "Journal filename must be <chunkX>_<chunkZ>.txn.");
                            }
                            String chunkXText = coordinates.substring(0, separator);
                            String chunkZText = coordinates.substring(separator + 1);
                            int chunkX = Integer.parseInt(chunkXText);
                            int chunkZ = Integer.parseInt(chunkZText);
                            if (!Integer.toString(chunkX).equals(chunkXText)
                                    || !Integer.toString(chunkZ).equals(chunkZText)) {
                                throw new IllegalArgumentException(
                                        "Journal chunk coordinates are not canonical integers.");
                            }
                            PlanetChunkAddress address = new PlanetChunkAddress(
                                    universeId, planetId, chunkX, chunkZ);
                            Optional<SnapshotRecord> record = read(address);
                            if (record.isPresent()) {
                                listener.onRecord(record.orElseThrow());
                                recordCount++;
                            } else {
                                listener.onIssue(new ScanIssue(journalFile.toString(),
                                        "Journal file disappeared before it could be read."));
                                issueCount++;
                            }
                        } catch (IOException | IllegalArgumentException invalidRecord) {
                            listener.onIssue(new ScanIssue(journalFile.toString(),
                                    String.valueOf(invalidRecord.getMessage())));
                            issueCount++;
                        }
                    }
                } catch (IOException directoryFailure) {
                    listener.onIssue(new ScanIssue(planetDirectory.toString(),
                            "Unable to enumerate planet journal directory: " + directoryFailure.getMessage()));
                    issueCount++;
                }
            }
        } catch (IOException scanFailure) {
            throw new IOException("Unable to enumerate snapshot journal root.", scanFailure);
        }
        return new ScanSummary(recordCount, issueCount);
    }

    @FunctionalInterface
    public interface ScanListener {
        void onRecord(SnapshotRecord record) throws InterruptedException;
        default void onIssue(ScanIssue issue) throws InterruptedException {
        }
    }

    public record ScanSummary(int recordCount, int issueCount) {
        public ScanSummary {
            if (recordCount < 0 || issueCount < 0) {
                throw new IllegalArgumentException("Journal scan counters must not be negative.");
            }
        }
    }

    public boolean hasRecord(PlanetChunkAddress address) {
        requireOwnedAddress(address);
        return Files.isRegularFile(filePathFor(address));
    }

    private byte[] encode(SnapshotRecord record) throws IOException {
        ByteArrayOutputStream bodyBytes = new ByteArrayOutputStream(RECORD_BODY_BYTES);
        try (DataOutputStream output = new DataOutputStream(bodyBytes)) {
            output.writeInt(MAGIC);
            output.writeInt(FORMAT_VERSION);
            writeUuid(output, record.address().universeId());
            writeUuid(output, record.address().planetId());
            output.writeInt(record.address().chunkX());
            output.writeInt(record.address().chunkZ());
            output.writeInt(record.sourceChunkX());
            output.writeInt(record.sourceChunkZ());
            output.writeLong(record.capturedAtMillis());
            output.writeInt(record.payloadBytes());
            output.write(HexFormat.of().parseHex(record.payloadSha256()));
        }

        byte[] body = bodyBytes.toByteArray();
        if (body.length != RECORD_BODY_BYTES) {
            throw new IOException("Internal snapshot journal record length is invalid.");
        }
        ByteArrayOutputStream encoded = new ByteArrayOutputStream(RECORD_BYTES);
        encoded.write(body);
        encoded.write(sha256(body));
        return encoded.toByteArray();
    }

    private void requireOwnedAddress(PlanetChunkAddress address) {
        Objects.requireNonNull(address, "address");
        if (!universeId.equals(address.universeId())) {
            throw new IllegalArgumentException("Chunk address belongs to a different universe.");
        }
    }

    private static void writeUuid(DataOutputStream output, UUID uuid) throws IOException {
        output.writeLong(uuid.getMostSignificantBits());
        output.writeLong(uuid.getLeastSignificantBits());
    }

    private static UUID readUuid(DataInputStream input) throws IOException {
        return new UUID(input.readLong(), input.readLong());
    }

    private static byte[] sha256(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime.", impossible);
        }
    }

    public static String sha256Hex(byte[] value) {
        Objects.requireNonNull(value, "value");
        return HexFormat.of().formatHex(sha256(value));
    }

    public record ScanIssue(String file, String reason) {
        public ScanIssue {
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(reason, "reason");
        }
    }

    public record ScanResult(List<SnapshotRecord> records, List<ScanIssue> issues) {
        public ScanResult {
            records = List.copyOf(records);
            issues = List.copyOf(issues);
        }
    }

    public record SnapshotRecord(
            PlanetChunkAddress address,
            int sourceChunkX,
            int sourceChunkZ,
            long capturedAtMillis,
            int payloadBytes,
            String payloadSha256
    ) {
        public SnapshotRecord {
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(payloadSha256, "payloadSha256");
            if (capturedAtMillis < 0L) {
                throw new IllegalArgumentException("Capture timestamp must not be negative.");
            }
            if (payloadBytes <= 0 || payloadBytes > PlanetChunkPayloadStore.MAX_PAYLOAD_BYTES) {
                throw new IllegalArgumentException("Snapshot payload length is outside the supported range.");
            }
            if (!payloadSha256.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("Snapshot payload SHA-256 must be 64 lowercase hex characters.");
            }
        }
    }
}
