package dev.silverwall.nocubessky.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * Builds a durable restore plan only after proving that the prepared snapshot
 * still derives from the current journal/payload pair. It never mutates chunks.
 */
public final class PlanetChunkRestorePlanner {
    private PlanetChunkRestorePlanner() {
    }

    public static PlanResult create(Path archiveRoot, PlanetChunkAddress address) throws IOException {
        Objects.requireNonNull(archiveRoot, "archiveRoot");
        Objects.requireNonNull(address, "address");

        PlanetChunkSnapshotRestorePreview.PreviewResult sourcePreview =
                PlanetChunkSnapshotRestorePreview.inspect(archiveRoot, address);
        PlanetChunkPayloadStore sourceStore =
                new PlanetChunkPayloadStore(archiveRoot, address.universeId());
        PlanetChunkPayloadStore.StoredPayload source = sourceStore.load(address);
        PlanetChunkSnapshotPreparedStore preparedStore =
                new PlanetChunkSnapshotPreparedStore(archiveRoot, address.universeId());
        PlanetChunkSnapshotPreparedStore.StoredPreparedSnapshot prepared = preparedStore.load(address);

        if (!source.sha256().equals(sourcePreview.sha256())
                || !prepared.record().address().equals(address)
                || !prepared.record().sourceSnapshotSha256().equals(source.sha256())
                || prepared.record().sourceDataVersion() != sourcePreview.dataVersion()
                || prepared.record().targetDataVersion() < prepared.record().sourceDataVersion()) {
            throw new IOException("Prepared snapshot provenance does not match the current source snapshot.");
        }

        PlanetChunkSnapshotRestorePreview.ChunkNbtInfo preparedInfo =
                PlanetChunkSnapshotRestorePreview.inspectCompressedNbt(
                        prepared.compressedNbt(), address.chunkX(), address.chunkZ());
        if (preparedInfo.dataVersion() != prepared.record().targetDataVersion()) {
            throw new IOException("Prepared snapshot DataVersion does not match its transaction metadata.");
        }

        PlanetChunkRestoreTransactionJournal journal =
                new PlanetChunkRestoreTransactionJournal(archiveRoot, address.universeId());
        PlanetChunkRestoreTransactionJournal.TransactionRecord transaction = journal.createPlan(
                address,
                prepared.record().sourceDataVersion(),
                prepared.record().targetDataVersion(),
                prepared.record().payloadSha256(),
                prepared.record().sourceSnapshotSha256()
        );
        return new PlanResult(transaction, journal.filePathFor(address), source.fileBytes(),
                prepared.fileBytes(), sourcePreview.dataVersion(), preparedInfo.dataVersion());
    }

    public static Optional<PlanetChunkRestoreTransactionJournal.TransactionRecord> status(
            Path archiveRoot, PlanetChunkAddress address
    ) throws IOException {
        return new PlanetChunkRestoreTransactionJournal(archiveRoot, address.universeId()).read(address);
    }

    public record PlanResult(
            PlanetChunkRestoreTransactionJournal.TransactionRecord transaction,
            Path journalFile,
            long sourceFileBytes,
            long preparedFileBytes,
            int sourceDataVersion,
            int preparedDataVersion
    ) {
        public PlanResult {
            Objects.requireNonNull(transaction, "transaction");
            Objects.requireNonNull(journalFile, "journalFile");
            if (sourceFileBytes <= 0L || preparedFileBytes <= 0L || sourceDataVersion <= 0
                    || preparedDataVersion < sourceDataVersion) {
                throw new IllegalArgumentException("Restore plan result is invalid.");
            }
        }
    }
}
