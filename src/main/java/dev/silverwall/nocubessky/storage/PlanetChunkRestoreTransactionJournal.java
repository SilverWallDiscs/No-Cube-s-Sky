package dev.silverwall.nocubessky.storage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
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
import java.util.Optional;
import java.util.UUID;

/**
 * Durable state machine for a future chunk-restore transaction.
 * READY_TO_APPLY is a durable authorization gate; no journal transition itself applies world data.
 */
public final class PlanetChunkRestoreTransactionJournal {
    private static final int MAGIC = 0x4E435352; // NCSR
    private static final int FORMAT_VERSION = 1;
    private static final int DIGEST_BYTES = 32;
    private static final int BODY_BYTES = 4 + 4 + 16 + 16 + 16 + 4 + 4 + 1 + 4 + 4 + 8 + 8
            + DIGEST_BYTES + DIGEST_BYTES;
    private static final int RECORD_BYTES = BODY_BYTES + DIGEST_BYTES;

    private final Path rootDirectory;
    private final UUID universeId;

    public PlanetChunkRestoreTransactionJournal(Path archiveRoot, UUID universeId) {
        this.rootDirectory = Objects.requireNonNull(archiveRoot, "archiveRoot")
                .toAbsolutePath().normalize().resolve(".restore-transactions");
        this.universeId = Objects.requireNonNull(universeId, "universeId");
    }

    public Path filePathFor(PlanetChunkAddress address) {
        requireOwnedAddress(address);
        return rootDirectory.resolve(address.planetId().toString())
                .resolve(address.chunkX() + "_" + address.chunkZ() + ".rtx");
    }

    public TransactionRecord createPlan(
            PlanetChunkAddress address,
            int sourceDataVersion,
            int targetDataVersion,
            String preparedSha256,
            String sourceSnapshotSha256
    ) throws IOException {
        requireOwnedAddress(address);
        validateMetadata(sourceDataVersion, targetDataVersion, preparedSha256, sourceSnapshotSha256);

        Optional<TransactionRecord> existing = read(address);
        if (existing.isPresent() && !existing.orElseThrow().state().terminal()) {
            throw new IOException("A non-terminal restore transaction already exists for this chunk.");
        }

        long now = System.currentTimeMillis();
        TransactionRecord record = new TransactionRecord(
                UUID.randomUUID(), address, State.PLANNED, sourceDataVersion, targetDataVersion,
                now, now, preparedSha256, sourceSnapshotSha256
        );
        write(record);
        return record;
    }

    public Optional<TransactionRecord> read(PlanetChunkAddress address) throws IOException {
        requireOwnedAddress(address);
        Path source = filePathFor(address);
        rejectUnsafePath(source.getParent());
        if (!Files.exists(source, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS) || Files.size(source) != RECORD_BYTES) {
            throw new IOException("Restore transaction journal is not a valid regular record.");
        }

        byte[] encoded = Files.readAllBytes(source);
        if (encoded.length != RECORD_BYTES) {
            throw new IOException("Restore transaction journal changed while being read.");
        }
        byte[] body = java.util.Arrays.copyOf(encoded, BODY_BYTES);
        byte[] expectedChecksum = java.util.Arrays.copyOfRange(encoded, BODY_BYTES, RECORD_BYTES);
        if (!MessageDigest.isEqual(expectedChecksum, sha256(body))) {
            throw new IOException("Restore transaction journal checksum mismatch.");
        }

        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(body))) {
            if (input.readInt() != MAGIC) {
                throw new IOException("Invalid restore transaction journal magic.");
            }
            int version = input.readInt();
            if (version != FORMAT_VERSION) {
                throw new IOException("Unsupported restore transaction journal version: " + version);
            }
            UUID storedUniverse = readUuid(input);
            UUID storedPlanet = readUuid(input);
            UUID transactionId = readUuid(input);
            int chunkX = input.readInt();
            int chunkZ = input.readInt();
            int stateCode = input.readUnsignedByte();
            int sourceVersion = input.readInt();
            int targetVersion = input.readInt();
            long createdAt = input.readLong();
            long updatedAt = input.readLong();
            byte[] preparedDigest = input.readNBytes(DIGEST_BYTES);
            byte[] sourceDigest = input.readNBytes(DIGEST_BYTES);
            if (input.available() != 0 || preparedDigest.length != DIGEST_BYTES
                    || sourceDigest.length != DIGEST_BYTES) {
                throw new EOFException("Restore transaction journal body is malformed.");
            }
            PlanetChunkAddress storedAddress = new PlanetChunkAddress(storedUniverse, storedPlanet, chunkX, chunkZ);
            if (!address.equals(storedAddress)) {
                throw new IOException("Restore transaction journal belongs to another chunk address.");
            }
            State state = State.fromCode(stateCode);
            try {
                return Optional.of(new TransactionRecord(
                        transactionId, storedAddress, state, sourceVersion, targetVersion, createdAt, updatedAt,
                        HexFormat.of().formatHex(preparedDigest), HexFormat.of().formatHex(sourceDigest)
                ));
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Restore transaction journal metadata is invalid.", invalid);
            }
        } catch (EOFException truncated) {
            throw new IOException("Restore transaction journal is truncated.", truncated);
        }
    }

    public TransactionRecord transition(
            PlanetChunkAddress address,
            UUID transactionId,
            State expectedState,
            State nextState
    ) throws IOException {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(expectedState, "expectedState");
        Objects.requireNonNull(nextState, "nextState");
        TransactionRecord current = read(address)
                .orElseThrow(() -> new IOException("Restore transaction journal does not exist."));
        if (!current.transactionId().equals(transactionId)) {
            throw new IOException("Restore transaction ID does not match the current journal.");
        }
        if (current.state() != expectedState) {
            throw new IOException("Restore transaction state changed; expected " + expectedState
                    + " but found " + current.state() + ".");
        }
        if (!expectedState.allows(nextState)) {
            throw new IOException("Invalid restore transaction transition: " + expectedState + " -> " + nextState);
        }
        long updatedAt = Math.max(System.currentTimeMillis(), current.updatedAtMillis() + 1L);
        TransactionRecord updated = new TransactionRecord(
                current.transactionId(), current.address(), nextState, current.sourceDataVersion(),
                current.targetDataVersion(), current.createdAtMillis(), updatedAt,
                current.preparedSha256(), current.sourceSnapshotSha256()
        );
        write(updated);
        return updated;
    }

    private void write(TransactionRecord record) throws IOException {
        requireOwnedAddress(record.address());
        rejectUnsafePath(filePathFor(record.address()).getParent());
        ByteArrayOutputStream bodyBytes = new ByteArrayOutputStream(BODY_BYTES);
        try (DataOutputStream output = new DataOutputStream(bodyBytes)) {
            output.writeInt(MAGIC);
            output.writeInt(FORMAT_VERSION);
            writeUuid(output, record.address().universeId());
            writeUuid(output, record.address().planetId());
            writeUuid(output, record.transactionId());
            output.writeInt(record.address().chunkX());
            output.writeInt(record.address().chunkZ());
            output.writeByte(record.state().code());
            output.writeInt(record.sourceDataVersion());
            output.writeInt(record.targetDataVersion());
            output.writeLong(record.createdAtMillis());
            output.writeLong(record.updatedAtMillis());
            output.write(HexFormat.of().parseHex(record.preparedSha256()));
            output.write(HexFormat.of().parseHex(record.sourceSnapshotSha256()));
        }
        byte[] body = bodyBytes.toByteArray();
        if (body.length != BODY_BYTES) {
            throw new IOException("Internal restore transaction journal length mismatch.");
        }
        byte[] checksum = sha256(body);
        Path destination = filePathFor(record.address());
        Files.createDirectories(destination.getParent());
        rejectUnsafePath(destination.getParent());
        Path temporary = destination.resolveSibling(
                destination.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(temporary,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                var output = Channels.newOutputStream(channel);
                output.write(body);
                output.write(checksum);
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
    }

    private void rejectUnsafePath(Path planetDirectory) throws IOException {
        if (Files.isSymbolicLink(rootDirectory) || Files.isSymbolicLink(planetDirectory)
                || (Files.exists(rootDirectory, LinkOption.NOFOLLOW_LINKS)
                && !Files.isDirectory(rootDirectory, LinkOption.NOFOLLOW_LINKS))
                || (Files.exists(planetDirectory, LinkOption.NOFOLLOW_LINKS)
                && !Files.isDirectory(planetDirectory, LinkOption.NOFOLLOW_LINKS))) {
            throw new IOException("Restore transaction path contains an unsafe directory entry.");
        }
    }

    private void requireOwnedAddress(PlanetChunkAddress address) {
        Objects.requireNonNull(address, "address");
        if (!universeId.equals(address.universeId())) {
            throw new IllegalArgumentException("Chunk address belongs to a different universe.");
        }
    }

    private static void validateMetadata(
            int sourceVersion, int targetVersion, String preparedDigest, String sourceDigest
    ) {
        Objects.requireNonNull(preparedDigest, "preparedDigest");
        Objects.requireNonNull(sourceDigest, "sourceDigest");
        if (sourceVersion <= 0 || targetVersion <= 0 || targetVersion < sourceVersion
                || !preparedDigest.matches("[0-9a-f]{64}") || !sourceDigest.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Restore transaction metadata is invalid.");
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
            throw new IllegalStateException("SHA-256 is required by Java.", impossible);
        }
    }

    public enum State {
        PLANNED(0, false),
        APPLYING(1, false),
        COMMITTED(2, true),
        ROLLBACK_REQUIRED(3, false),
        ROLLED_BACK(4, true),
        READY_TO_APPLY(5, false);

        private final int code;
        private final boolean terminal;

        State(int code, boolean terminal) {
            this.code = code;
            this.terminal = terminal;
        }

        public boolean terminal() {
            return terminal;
        }

        private int code() {
            return code;
        }

        private boolean allows(State next) {
            return switch (this) {
                case PLANNED -> next == READY_TO_APPLY;
                case READY_TO_APPLY -> next == APPLYING;
                case APPLYING -> next == COMMITTED || next == ROLLBACK_REQUIRED;
                case ROLLBACK_REQUIRED -> next == ROLLED_BACK;
                case COMMITTED, ROLLED_BACK -> false;
            };
        }

        private static State fromCode(int code) throws IOException {
            for (State value : values()) {
                if (value.code == code) {
                    return value;
                }
            }
            throw new IOException("Unknown restore transaction state: " + code);
        }
    }

    public record TransactionRecord(
            UUID transactionId,
            PlanetChunkAddress address,
            State state,
            int sourceDataVersion,
            int targetDataVersion,
            long createdAtMillis,
            long updatedAtMillis,
            String preparedSha256,
            String sourceSnapshotSha256
    ) {
        public TransactionRecord {
            Objects.requireNonNull(transactionId, "transactionId");
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(state, "state");
            validateMetadata(sourceDataVersion, targetDataVersion, preparedSha256, sourceSnapshotSha256);
            if (createdAtMillis < 0L || updatedAtMillis < createdAtMillis) {
                throw new IllegalArgumentException("Restore transaction timestamps are invalid.");
            }
        }
    }
}
