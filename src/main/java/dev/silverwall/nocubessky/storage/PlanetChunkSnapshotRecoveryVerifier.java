package dev.silverwall.nocubessky.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * Performs the filesystem-only verification needed by manual snapshot recovery.
 *
 * <p>The caller may execute this operation on the dedicated storage worker.
 * It returns compact metadata only; compressed NBT bytes are not retained in
 * the result. An absent journal is reported separately from an invalid pair.</p>
 */
public final class PlanetChunkSnapshotRecoveryVerifier {
    private PlanetChunkSnapshotRecoveryVerifier() {
    }

    public static Optional<SnapshotPayloadVerifier.VerificationResult> verify(
            Path archiveRoot,
            PlanetChunkAddress address
    ) throws IOException {
        Objects.requireNonNull(archiveRoot, "archiveRoot");
        Objects.requireNonNull(address, "address");

        Path normalizedRoot = archiveRoot.toAbsolutePath().normalize();
        PlanetChunkSnapshotJournal journal =
                new PlanetChunkSnapshotJournal(normalizedRoot, address.universeId());
        Optional<PlanetChunkSnapshotJournal.SnapshotRecord> record = journal.read(address);
        if (record.isEmpty()) {
            return Optional.empty();
        }

        PlanetChunkPayloadStore payloadStore =
                new PlanetChunkPayloadStore(normalizedRoot, address.universeId());
        return Optional.of(SnapshotPayloadVerifier.verify(payloadStore, record.orElseThrow()));
    }
}
