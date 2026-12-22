package dev.silverwall.nocubessky.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * Validates and stores a rollback image for a durable PLANNED transaction.
 * Live chunk serialization is supplied by the server thread; all archive
 * validation and disk operations are safe to run on the storage worker.
 */
public final class PlanetChunkRestoreBackupService {
    private PlanetChunkRestoreBackupService() {
    }

    public static BackupResult capture(
            Path archiveRoot,
            PlanetChunkAddress address,
            byte[] liveCompressedNbt
    ) throws IOException {
        Objects.requireNonNull(archiveRoot, "archiveRoot");
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(liveCompressedNbt, "liveCompressedNbt");

        PlanetChunkRestoreTransactionJournal journal =
                new PlanetChunkRestoreTransactionJournal(archiveRoot, address.universeId());
        PlanetChunkRestoreTransactionJournal.TransactionRecord transaction = journal.read(address)
                .orElseThrow(() -> new IOException("A durable restore plan must exist before capturing its rollback backup."));
        if (transaction.state() != PlanetChunkRestoreTransactionJournal.State.PLANNED) {
            throw new IOException("Rollback backup capture requires a transaction in PLANNED state.");
        }

        PlanetChunkSnapshotRestorePreview.PreviewResult sourcePreview =
                PlanetChunkSnapshotRestorePreview.inspect(archiveRoot, address);
        PlanetChunkPayloadStore.StoredPayload source =
                new PlanetChunkPayloadStore(archiveRoot, address.universeId()).load(address);
        PlanetChunkSnapshotPreparedStore.StoredPreparedSnapshot prepared =
                new PlanetChunkSnapshotPreparedStore(archiveRoot, address.universeId()).load(address);
        if (!source.sha256().equals(transaction.sourceSnapshotSha256())
                || !source.sha256().equals(sourcePreview.sha256())
                || sourcePreview.dataVersion() != transaction.sourceDataVersion()
                || !prepared.record().address().equals(address)
                || !prepared.record().sourceSnapshotSha256().equals(transaction.sourceSnapshotSha256())
                || !prepared.record().payloadSha256().equals(transaction.preparedSha256())
                || prepared.record().sourceDataVersion() != transaction.sourceDataVersion()
                || prepared.record().targetDataVersion() != transaction.targetDataVersion()) {
            throw new IOException("Restore plan provenance changed; rollback backup was not written.");
        }
        PlanetChunkSnapshotRestorePreview.ChunkNbtInfo preparedInfo =
                PlanetChunkSnapshotRestorePreview.inspectCompressedNbt(
                        prepared.compressedNbt(), address.chunkX(), address.chunkZ());
        if (preparedInfo.dataVersion() != transaction.targetDataVersion()) {
            throw new IOException("Prepared snapshot no longer matches the restore plan DataVersion.");
        }

        PlanetChunkSnapshotRestorePreview.ChunkNbtInfo liveInfo =
                PlanetChunkSnapshotRestorePreview.inspectCompressedNbt(
                        liveCompressedNbt, address.chunkX(), address.chunkZ());
        if (liveInfo.dataVersion() != transaction.targetDataVersion()) {
            throw new IOException("Live chunk DataVersion does not match the planned restore target.");
        }

        PlanetChunkRestoreBackupStore.BackupRecord backupRecord =
                new PlanetChunkRestoreBackupStore.BackupRecord(
                        address,
                        transaction.transactionId(),
                        liveInfo.dataVersion(),
                        System.currentTimeMillis(),
                        liveCompressedNbt.length,
                        PlanetChunkSnapshotJournal.sha256Hex(liveCompressedNbt)
                );
        PlanetChunkRestoreBackupStore.Receipt receipt =
                new PlanetChunkRestoreBackupStore(archiveRoot, address.universeId())
                        .save(backupRecord, liveCompressedNbt);
        return new BackupResult(backupRecord, receipt.file(), receipt.fileBytes(),
                liveInfo.sections(), liveInfo.blockEntities());
    }

    public static Optional<BackupResult> status(Path archiveRoot, PlanetChunkAddress address) throws IOException {
        Objects.requireNonNull(archiveRoot, "archiveRoot");
        Objects.requireNonNull(address, "address");
        PlanetChunkRestoreTransactionJournal journal =
                new PlanetChunkRestoreTransactionJournal(archiveRoot, address.universeId());
        Optional<PlanetChunkRestoreTransactionJournal.TransactionRecord> transaction = journal.read(address);
        if (transaction.isEmpty()) {
            return Optional.empty();
        }

        var transactionRecord = transaction.orElseThrow();
        PlanetChunkRestoreBackupStore store =
                new PlanetChunkRestoreBackupStore(archiveRoot, address.universeId());
        Path backupPath = store.filePathFor(address, transactionRecord.transactionId());
        if (!Files.exists(backupPath, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        PlanetChunkRestoreBackupStore.StoredBackup stored =
                store.load(address, transactionRecord.transactionId());
        if (stored.record().dataVersion() != transactionRecord.targetDataVersion()) {
            throw new IOException("Rollback backup DataVersion does not match its restore transaction.");
        }
        PlanetChunkSnapshotRestorePreview.ChunkNbtInfo info =
                PlanetChunkSnapshotRestorePreview.inspectCompressedNbt(
                        stored.compressedNbt(), address.chunkX(), address.chunkZ());
        if (info.dataVersion() != stored.record().dataVersion()) {
            throw new IOException("Rollback backup NBT DataVersion does not match its envelope.");
        }
        return Optional.of(new BackupResult(stored.record(), backupPath, stored.fileBytes(),
                info.sections(), info.blockEntities()));
    }

    public record BackupResult(
            PlanetChunkRestoreBackupStore.BackupRecord record,
            Path file,
            long fileBytes,
            int sections,
            int blockEntities
    ) {
        public BackupResult {
            Objects.requireNonNull(record, "record");
            Objects.requireNonNull(file, "file");
            if (fileBytes <= 0L || sections < 0 || blockEntities < 0) {
                throw new IllegalArgumentException("Restore rollback backup result is invalid.");
            }
        }
    }
}
