package dev.silverwall.nocubessky.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;

/**
 * End-to-end read-only validation of the source, prepared NBT, durable plan
 * and transaction-bound rollback backup required before a later apply phase.
 * This validates the chunk-NBT inputs only; it does not include POI or entity data.
 */
public final class PlanetChunkRestorePreflight {
    private PlanetChunkRestorePreflight() {
    }

    public static PreflightResult inspect(Path archiveRoot, PlanetChunkAddress address) throws IOException {
        return inspect(archiveRoot, address, false);
    }

    /**
     * Revalidates all restore inputs for a non-terminal transaction during a recovery preview.
     * Unlike the arming preflight, this permits later durable states but never changes them.
     */
    public static PreflightResult inspectForRecovery(Path archiveRoot, PlanetChunkAddress address)
            throws IOException {
        return inspect(archiveRoot, address, true);
    }

    private static PreflightResult inspect(
            Path archiveRoot, PlanetChunkAddress address, boolean recoveryInspection
    ) throws IOException {
        Objects.requireNonNull(archiveRoot, "archiveRoot");
        Objects.requireNonNull(address, "address");

        PlanetChunkRestoreTransactionJournal journal =
                new PlanetChunkRestoreTransactionJournal(archiveRoot, address.universeId());
        PlanetChunkRestoreTransactionJournal.TransactionRecord transaction = journal.read(address)
                .orElseThrow(() -> new IOException("Durable restore transaction is missing."));
        if (recoveryInspection) {
            if (!isRecoveryInspectable(transaction.state())) {
                throw new IOException("Recovery artifact preflight requires a non-terminal transaction state.");
            }
        } else if (transaction.state() != PlanetChunkRestoreTransactionJournal.State.PLANNED) {
            throw new IOException("Restore preflight requires a transaction in PLANNED state.");
        }

        PlanetChunkSnapshotRestorePreview.PreviewResult sourcePreview =
                PlanetChunkSnapshotRestorePreview.inspect(archiveRoot, address);
        PlanetChunkPayloadStore.StoredPayload source =
                new PlanetChunkPayloadStore(archiveRoot, address.universeId()).load(address);
        int minecraftNativeNbtPayloadsVerified = 0;
        if (recoveryInspection) {
            validateNativeNbt("source snapshot", source.compressedNbt(), address,
                    transaction.sourceDataVersion());
            minecraftNativeNbtPayloadsVerified++;
        }
        if (!source.address().equals(address)
                || !source.sha256().equals(transaction.sourceSnapshotSha256())
                || !source.sha256().equals(sourcePreview.sha256())
                || sourcePreview.dataVersion() != transaction.sourceDataVersion()) {
            throw new IOException("Source snapshot no longer matches the durable restore plan.");
        }

        PlanetChunkSnapshotPreparedStore.StoredPreparedSnapshot prepared =
                new PlanetChunkSnapshotPreparedStore(archiveRoot, address.universeId()).load(address);
        if (!prepared.record().address().equals(address)
                || !prepared.record().sourceSnapshotSha256().equals(transaction.sourceSnapshotSha256())
                || !prepared.record().payloadSha256().equals(transaction.preparedSha256())
                || prepared.record().sourceDataVersion() != transaction.sourceDataVersion()
                || prepared.record().targetDataVersion() != transaction.targetDataVersion()) {
            throw new IOException("Prepared snapshot no longer matches the durable restore plan.");
        }
        PlanetChunkSnapshotRestorePreview.ChunkNbtInfo preparedInfo =
                PlanetChunkSnapshotRestorePreview.inspectCompressedNbt(
                        prepared.compressedNbt(), address.chunkX(), address.chunkZ());
        if (preparedInfo.dataVersion() != transaction.targetDataVersion()) {
            throw new IOException("Prepared snapshot NBT DataVersion does not match its transaction.");
        }
        if (recoveryInspection) {
            validateNativeNbt("prepared snapshot", prepared.compressedNbt(), address,
                    transaction.targetDataVersion());
            minecraftNativeNbtPayloadsVerified++;
        }

        PlanetChunkRestoreBackupStore.StoredBackup backup =
                new PlanetChunkRestoreBackupStore(archiveRoot, address.universeId())
                        .load(address, transaction.transactionId());
        if (!backup.record().address().equals(address)
                || !backup.record().transactionId().equals(transaction.transactionId())
                || backup.record().dataVersion() != transaction.targetDataVersion()) {
            throw new IOException("Rollback backup identity or DataVersion does not match its transaction.");
        }
        PlanetChunkSnapshotRestorePreview.ChunkNbtInfo backupInfo =
                PlanetChunkSnapshotRestorePreview.inspectCompressedNbt(
                        backup.compressedNbt(), address.chunkX(), address.chunkZ());
        if (backupInfo.dataVersion() != transaction.targetDataVersion()
                || backupInfo.dataVersion() != backup.record().dataVersion()) {
            throw new IOException("Rollback backup NBT DataVersion does not match its envelope or transaction.");
        }
        if (recoveryInspection) {
            validateNativeNbt("rollback backup", backup.compressedNbt(), address,
                    transaction.targetDataVersion());
            minecraftNativeNbtPayloadsVerified++;
        }

        PlanetChunkRestoreTransactionJournal.TransactionRecord confirmed = journal.read(address)
                .orElseThrow(() -> new IOException("Restore transaction disappeared during artifact preflight."));
        if (!confirmed.equals(transaction)) {
            throw new IOException("Restore transaction changed while its artifacts were being validated.");
        }

        return new PreflightResult(
                transaction.transactionId(),
                transaction.state(),
                address,
                transaction.sourceDataVersion(),
                transaction.targetDataVersion(),
                source.compressedNbt().length,
                source.fileBytes(),
                source.sha256(),
                prepared.compressedNbt().length,
                prepared.fileBytes(),
                prepared.record().payloadSha256(),
                backup.compressedNbt().length,
                backup.fileBytes(),
                backup.record().payloadSha256(),
                preparedInfo.sections(),
                preparedInfo.blockEntities(),
                backupInfo.sections(),
                backupInfo.blockEntities(),
                minecraftNativeNbtPayloadsVerified
        );
    }


    private static void validateNativeNbt(
            String artifactName, byte[] compressedNbt, PlanetChunkAddress address, int expectedDataVersion
    ) throws IOException {
        try {
            PlanetChunkRestoreNativeNbtValidator.validate(compressedNbt, address, expectedDataVersion);
        } catch (IOException | RuntimeException rejected) {
            String reason = rejected.getMessage() == null
                    ? rejected.getClass().getSimpleName() : rejected.getMessage();
            throw new IOException("Minecraft native NBT validation rejected " + artifactName + ": " + reason,
                    rejected);
        }
    }

    private static boolean isRecoveryInspectable(PlanetChunkRestoreTransactionJournal.State state) {
        return switch (state) {
            case PLANNED, READY_TO_APPLY, APPLYING, ROLLBACK_REQUIRED -> true;
            case COMMITTED, ROLLED_BACK -> false;
        };
    }

    public record PreflightResult(
            java.util.UUID transactionId,
            PlanetChunkRestoreTransactionJournal.State state,
            PlanetChunkAddress address,
            int sourceDataVersion,
            int targetDataVersion,
            int sourcePayloadBytes,
            long sourceFileBytes,
            String sourceSha256,
            int preparedPayloadBytes,
            long preparedFileBytes,
            String preparedSha256,
            int backupPayloadBytes,
            long backupFileBytes,
            String backupSha256,
            int preparedSections,
            int preparedBlockEntities,
            int backupSections,
            int backupBlockEntities,
            int minecraftNativeNbtPayloadsVerified
    ) {
        public PreflightResult {
            Objects.requireNonNull(transactionId, "transactionId");
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(sourceSha256, "sourceSha256");
            Objects.requireNonNull(preparedSha256, "preparedSha256");
            Objects.requireNonNull(backupSha256, "backupSha256");
            if (!isRecoveryInspectable(state)
                    || sourceDataVersion <= 0 || targetDataVersion < sourceDataVersion
                    || sourcePayloadBytes <= 0 || sourceFileBytes <= 0L
                    || preparedPayloadBytes <= 0 || preparedFileBytes <= 0L
                    || backupPayloadBytes <= 0 || backupFileBytes <= 0L
                    || preparedSections < 0 || preparedBlockEntities < 0
                    || backupSections < 0 || backupBlockEntities < 0
                    || (minecraftNativeNbtPayloadsVerified != 0 && minecraftNativeNbtPayloadsVerified != 3)
                    || !sourceSha256.matches("[0-9a-f]{64}")
                    || !preparedSha256.matches("[0-9a-f]{64}")
                    || !backupSha256.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("Restore preflight result is invalid.");
            }
        }
    }
}
