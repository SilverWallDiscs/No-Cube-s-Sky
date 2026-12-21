package dev.silverwall.nocubessky.storage;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import java.util.UUID;

/**
 * Crash-conscious archive for compressed vanilla chunk-NBT snapshots.
 *
 * <p>Files are stored outside Minecraft's region directories and are keyed by
 * stable universe/planet/chunk identity. Writes go to a unique temporary file,
 * are forced to disk, and are atomically moved into place where supported.
 * This store does not load archived payloads into Minecraft's live chunk map.</p>
 */
public final class PlanetChunkPayloadStore {
    private static final int MAGIC = 0x4E435350; // NCSP
    private static final int FORMAT_VERSION = 1;
    private static final int SHA256_BYTES = 32;
    public static final int MAX_PAYLOAD_BYTES = 64 * 1024 * 1024;

    private final Path rootDirectory;
    private final UUID universeId;

    public PlanetChunkPayloadStore(Path rootDirectory, UUID universeId) {
        this.rootDirectory = Objects.requireNonNull(rootDirectory, "rootDirectory")
                .toAbsolutePath().normalize();
        this.universeId = Objects.requireNonNull(universeId, "universeId");
    }

    public UUID universeId() {
        return universeId;
    }

    public Path filePathFor(PlanetChunkAddress address) {
        requireOwnedAddress(address);
        return rootDirectory.resolve(address.planetId().toString())
                .resolve(address.chunkX() + "_" + address.chunkZ() + ".ncp");
    }

    public Receipt save(
            PlanetChunkAddress address,
            int sourceChunkX,
            int sourceChunkZ,
            long capturedAtMillis,
            byte[] compressedNbt
    ) throws IOException {
        requireOwnedAddress(address);
        Objects.requireNonNull(compressedNbt, "compressedNbt");
        if (capturedAtMillis < 0L) {
            throw new IllegalArgumentException("Capture timestamp must not be negative.");
        }
        if (compressedNbt.length == 0 || compressedNbt.length > MAX_PAYLOAD_BYTES) {
            throw new IllegalArgumentException("Compressed chunk payload must be between 1 byte and "
                    + MAX_PAYLOAD_BYTES + " bytes.");
        }

        byte[] payload = compressedNbt.clone();
        byte[] checksum = sha256(payload);
        Path destination = filePathFor(address);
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
                DataOutputStream output = new DataOutputStream(
                        new BufferedOutputStream(Channels.newOutputStream(channel))
                );
                output.writeInt(MAGIC);
                output.writeInt(FORMAT_VERSION);
                writeUuid(output, address.universeId());
                writeUuid(output, address.planetId());
                output.writeInt(address.chunkX());
                output.writeInt(address.chunkZ());
                output.writeInt(sourceChunkX);
                output.writeInt(sourceChunkZ);
                output.writeLong(capturedAtMillis);
                output.writeInt(payload.length);
                output.write(checksum);
                output.write(payload);
                output.flush();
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

        return new Receipt(
                address,
                sourceChunkX,
                sourceChunkZ,
                capturedAtMillis,
                payload.length,
                toHex(checksum),
                destination
        );
    }

    public StoredPayload load(PlanetChunkAddress expectedAddress) throws IOException {
        requireOwnedAddress(expectedAddress);
        Path source = filePathFor(expectedAddress);
        if (!Files.isRegularFile(source)) {
            throw new IOException("No saved chunk payload exists for " + expectedAddress + ".");
        }

        try (DataInputStream input = new DataInputStream(
                new BufferedInputStream(Files.newInputStream(source, StandardOpenOption.READ))
        )) {
            if (input.readInt() != MAGIC) {
                throw new IOException("Invalid planet chunk payload magic.");
            }
            int version = input.readInt();
            if (version != FORMAT_VERSION) {
                throw new IOException("Unsupported planet chunk payload format version: " + version);
            }

            UUID storedUniverse = readUuid(input);
            UUID storedPlanet = readUuid(input);
            int chunkX = input.readInt();
            int chunkZ = input.readInt();
            int sourceChunkX = input.readInt();
            int sourceChunkZ = input.readInt();
            long capturedAtMillis = input.readLong();
            int payloadLength = input.readInt();

            PlanetChunkAddress storedAddress = new PlanetChunkAddress(
                    storedUniverse, storedPlanet, chunkX, chunkZ
            );
            if (!expectedAddress.equals(storedAddress)) {
                throw new IOException("Stored chunk identity does not match the requested address.");
            }
            if (capturedAtMillis < 0L) {
                throw new IOException("Stored chunk capture timestamp is invalid.");
            }
            if (payloadLength <= 0 || payloadLength > MAX_PAYLOAD_BYTES) {
                throw new IOException("Stored chunk payload length is outside the supported range.");
            }

            byte[] expectedChecksum = input.readNBytes(SHA256_BYTES);
            if (expectedChecksum.length != SHA256_BYTES) {
                throw new EOFException("Truncated planet chunk payload checksum.");
            }
            byte[] payload = input.readNBytes(payloadLength);
            if (payload.length != payloadLength) {
                throw new EOFException("Truncated planet chunk payload body.");
            }
            if (input.read() != -1) {
                throw new IOException("Unexpected trailing bytes in planet chunk payload.");
            }

            byte[] actualChecksum = sha256(payload);
            if (!MessageDigest.isEqual(expectedChecksum, actualChecksum)) {
                throw new IOException("Planet chunk payload SHA-256 checksum mismatch.");
            }

            return new StoredPayload(
                    storedAddress,
                    sourceChunkX,
                    sourceChunkZ,
                    capturedAtMillis,
                    payload,
                    toHex(actualChecksum),
                    Files.size(source)
            );
        } catch (EOFException truncated) {
            throw new IOException("Planet chunk payload file is truncated.", truncated);
        }
    }

    public boolean exists(PlanetChunkAddress address) {
        requireOwnedAddress(address);
        return Files.isRegularFile(filePathFor(address));
    }

    public boolean delete(PlanetChunkAddress address) throws IOException {
        requireOwnedAddress(address);
        return Files.deleteIfExists(filePathFor(address));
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

    private static byte[] sha256(byte[] payload) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(payload);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime.", impossible);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            result.append(Character.forDigit((value >>> 4) & 0xF, 16));
            result.append(Character.forDigit(value & 0xF, 16));
        }
        return result.toString();
    }

    public record Receipt(
            PlanetChunkAddress address,
            int sourceChunkX,
            int sourceChunkZ,
            long capturedAtMillis,
            int payloadBytes,
            String sha256,
            Path file
    ) {
        public Receipt {
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(sha256, "sha256");
            Objects.requireNonNull(file, "file");
        }
    }

    public record StoredPayload(
            PlanetChunkAddress address,
            int sourceChunkX,
            int sourceChunkZ,
            long capturedAtMillis,
            byte[] compressedNbt,
            String sha256,
            long fileBytes
    ) {
        public StoredPayload {
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(compressedNbt, "compressedNbt");
            Objects.requireNonNull(sha256, "sha256");
            if (capturedAtMillis < 0L || fileBytes <= 0L) {
                throw new IllegalArgumentException("Stored payload metadata is invalid.");
            }
            compressedNbt = compressedNbt.clone();
        }

        @Override
        public byte[] compressedNbt() {
            return compressedNbt.clone();
        }
    }
}
