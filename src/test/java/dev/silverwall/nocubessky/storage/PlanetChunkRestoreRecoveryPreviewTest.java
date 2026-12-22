package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkRestoreRecoveryPreviewTest {
    private static final UUID UNIVERSE =
            UUID.fromString("c0000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("d0000000-0000-0000-0000-000000000001");
    private static final String PREPARED = "1".repeat(64);
    private static final String SOURCE = "2".repeat(64);

    @TempDir
    Path temporaryDirectory;

    @Test
    void reportsMissingTransactionWithoutCreatingFiles() throws IOException {
        PlanetChunkAddress address = address(1, 2);
        var result = PlanetChunkRestoreRecoveryPreview.inspect(temporaryDirectory, address);
        assertEquals(PlanetChunkRestoreRecoveryPreview.RecoveryStatus.NO_TRANSACTION, result.status());
        assertTrue(result.transaction().isEmpty());
        assertFalse(Files.exists(temporaryDirectory.resolve(".restore-transactions")));
    }

    @Test
    void classifiesEveryDurableStateWithoutChangingJournalBytes() throws IOException {
        PlanetChunkAddress address = address(-3, 8);
        PlanetChunkRestoreTransactionJournal journal = journal();
        var created = journal.createPlan(address, 3465, 3465, PREPARED, SOURCE);
        assertStatus(address, PlanetChunkRestoreRecoveryPreview.RecoveryStatus.PLANNED, journal);

        var ready = journal.transition(address, created.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.PLANNED,
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY);
        assertStatus(address, PlanetChunkRestoreRecoveryPreview.RecoveryStatus.READY_TO_APPLY, journal);

        var applying = journal.transition(address, ready.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY,
                PlanetChunkRestoreTransactionJournal.State.APPLYING);
        assertStatus(address, PlanetChunkRestoreRecoveryPreview.RecoveryStatus.APPLYING, journal);

        journal.transition(address, applying.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.APPLYING,
                PlanetChunkRestoreTransactionJournal.State.COMMITTED);
        assertStatus(address, PlanetChunkRestoreRecoveryPreview.RecoveryStatus.COMMITTED, journal);

        PlanetChunkAddress rollbackAddress = address(12, -9);
        var rollbackPlan = journal.createPlan(rollbackAddress, 3465, 3465, PREPARED, SOURCE);
        journal.transition(rollbackAddress, rollbackPlan.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.PLANNED,
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY);
        journal.transition(rollbackAddress, rollbackPlan.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY,
                PlanetChunkRestoreTransactionJournal.State.APPLYING);
        journal.transition(rollbackAddress, rollbackPlan.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.APPLYING,
                PlanetChunkRestoreTransactionJournal.State.ROLLBACK_REQUIRED);
        assertStatus(rollbackAddress, PlanetChunkRestoreRecoveryPreview.RecoveryStatus.ROLLBACK_REQUIRED, journal);
        journal.transition(rollbackAddress, rollbackPlan.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.ROLLBACK_REQUIRED,
                PlanetChunkRestoreTransactionJournal.State.ROLLED_BACK);
        assertStatus(rollbackAddress, PlanetChunkRestoreRecoveryPreview.RecoveryStatus.ROLLED_BACK, journal);
    }

    @Test
    void rejectsCorruptJournalInsteadOfReportingRecoverableState() throws IOException {
        PlanetChunkAddress address = address(4, 5);
        PlanetChunkRestoreTransactionJournal journal = journal();
        journal.createPlan(address, 3465, 3465, PREPARED, SOURCE);
        Path path = journal.filePathFor(address);
        byte[] bytes = Files.readAllBytes(path);
        bytes[bytes.length - 1] ^= 0x01;
        Files.write(path, bytes);

        assertThrows(IOException.class,
                () -> PlanetChunkRestoreRecoveryPreview.inspect(temporaryDirectory, address));
    }

    private void assertStatus(
            PlanetChunkAddress address,
            PlanetChunkRestoreRecoveryPreview.RecoveryStatus expected,
            PlanetChunkRestoreTransactionJournal journal
    ) throws IOException {
        Path path = journal.filePathFor(address);
        byte[] before = Files.readAllBytes(path);
        var result = PlanetChunkRestoreRecoveryPreview.inspect(temporaryDirectory, address);
        byte[] after = Files.readAllBytes(path);
        assertEquals(expected, result.status());
        assertArrayEquals(before, after, "Recovery preview must not rewrite the durable transaction journal.");
    }


    @Test
    void verifiesAllThreeArtifactsForEveryNonTerminalStateWithoutChangingJournal() throws IOException {
        PlanetChunkAddress plannedAddress = address(-4, 7);
        createValidArtifacts(plannedAddress);
        assertRecoveryArtifacts(plannedAddress,
                PlanetChunkRestoreTransactionJournal.State.PLANNED);

        PlanetChunkAddress readyAddress = address(3, -8);
        createValidArtifacts(readyAddress);
        transitionTo(readyAddress, PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY);
        assertRecoveryArtifacts(readyAddress,
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY);

        PlanetChunkAddress applyingAddress = address(9, 2);
        createValidArtifacts(applyingAddress);
        transitionTo(applyingAddress, PlanetChunkRestoreTransactionJournal.State.APPLYING);
        assertRecoveryArtifacts(applyingAddress,
                PlanetChunkRestoreTransactionJournal.State.APPLYING);

        PlanetChunkAddress rollbackAddress = address(-11, -5);
        createValidArtifacts(rollbackAddress);
        transitionTo(rollbackAddress, PlanetChunkRestoreTransactionJournal.State.ROLLBACK_REQUIRED);
        assertRecoveryArtifacts(rollbackAddress,
                PlanetChunkRestoreTransactionJournal.State.ROLLBACK_REQUIRED);
    }

    @Test
    void reportsMissingBackupAsRejectedAndPreservesTransaction() throws IOException {
        PlanetChunkAddress address = address(15, -2);
        createValidArtifacts(address);
        PlanetChunkRestoreBackupStore backups =
                new PlanetChunkRestoreBackupStore(temporaryDirectory, UNIVERSE);
        var transaction = journal().read(address).orElseThrow();
        Files.delete(backups.filePathFor(address, transaction.transactionId()));
        Path journalPath = journal().filePathFor(address);
        byte[] before = Files.readAllBytes(journalPath);

        var result = PlanetChunkRestoreRecoveryPreview.inspect(temporaryDirectory, address);

        assertEquals(PlanetChunkRestoreRecoveryPreview.ArtifactStatus.REJECTED, result.artifactStatus());
        assertTrue(result.artifactFailure().orElseThrow().contains("missing"));
        assertArrayEquals(before, Files.readAllBytes(journalPath));
        assertEquals(PlanetChunkRestoreTransactionJournal.State.PLANNED,
                journal().read(address).orElseThrow().state());
    }

    @Test
    void reportsCorruptPreparedPayloadAsRejectedWithoutMutatingAnyOtherArtifact() throws IOException {
        PlanetChunkAddress address = address(17, 6);
        createValidArtifacts(address);
        Path preparedPath = new PlanetChunkSnapshotPreparedStore(temporaryDirectory, UNIVERSE)
                .filePathFor(address);
        byte[] prepared = Files.readAllBytes(preparedPath);
        prepared[prepared.length - 1] ^= 0x20;
        Files.write(preparedPath, prepared);

        Path journalPath = journal().filePathFor(address);
        byte[] journalBefore = Files.readAllBytes(journalPath);
        byte[] preparedBefore = Files.readAllBytes(preparedPath);
        var result = PlanetChunkRestoreRecoveryPreview.inspect(temporaryDirectory, address);

        assertEquals(PlanetChunkRestoreRecoveryPreview.ArtifactStatus.REJECTED, result.artifactStatus());
        assertTrue(result.artifactFailure().orElseThrow().toLowerCase().contains("sha-256"));
        assertArrayEquals(journalBefore, Files.readAllBytes(journalPath));
        assertArrayEquals(preparedBefore, Files.readAllBytes(preparedPath));
        assertEquals(PlanetChunkRestoreTransactionJournal.State.PLANNED,
                journal().read(address).orElseThrow().state());
    }

    @Test
    void terminalTransactionDoesNotRevalidateObsoleteArtifacts() throws IOException {
        PlanetChunkAddress address = address(19, -7);
        createValidArtifacts(address);
        transitionTo(address, PlanetChunkRestoreTransactionJournal.State.COMMITTED);
        var result = PlanetChunkRestoreRecoveryPreview.inspect(temporaryDirectory, address);
        assertEquals(PlanetChunkRestoreRecoveryPreview.RecoveryStatus.COMMITTED, result.status());
        assertEquals(PlanetChunkRestoreRecoveryPreview.ArtifactStatus.NOT_CHECKED, result.artifactStatus());
    }

    private void assertRecoveryArtifacts(
            PlanetChunkAddress address,
            PlanetChunkRestoreTransactionJournal.State expectedState
    ) throws IOException {
        var transaction = journal().read(address).orElseThrow();
        Path journalPath = journal().filePathFor(address);
        byte[] journalBefore = Files.readAllBytes(journalPath);
        Path sourcePath = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE).filePathFor(address);
        byte[] sourceBefore = Files.readAllBytes(sourcePath);
        Path preparedPath = new PlanetChunkSnapshotPreparedStore(temporaryDirectory, UNIVERSE)
                .filePathFor(address);
        byte[] preparedBefore = Files.readAllBytes(preparedPath);
        Path backupPath = new PlanetChunkRestoreBackupStore(temporaryDirectory, UNIVERSE)
                .filePathFor(address, transaction.transactionId());
        byte[] backupBefore = Files.readAllBytes(backupPath);

        var result = PlanetChunkRestoreRecoveryPreview.inspect(temporaryDirectory, address);

        assertEquals(expectedState, result.transaction().orElseThrow().state());
        assertEquals(PlanetChunkRestoreRecoveryPreview.ArtifactStatus.VERIFIED, result.artifactStatus());
        assertEquals(transaction.transactionId(), result.artifacts().orElseThrow().transactionId());
        assertEquals(3, result.artifacts().orElseThrow().minecraftNativeNbtPayloadsVerified());
        assertArrayEquals(journalBefore, Files.readAllBytes(journalPath));
        assertArrayEquals(sourceBefore, Files.readAllBytes(sourcePath));
        assertArrayEquals(preparedBefore, Files.readAllBytes(preparedPath));
        assertArrayEquals(backupBefore, Files.readAllBytes(backupPath));
    }

    private void createValidArtifacts(PlanetChunkAddress address) throws IOException {
        byte[] nbt = chunkNbt(address.chunkX(), address.chunkZ(), 3465);
        var sourceRecord = new PlanetChunkSnapshotJournal.SnapshotRecord(
                address, address.chunkX(), address.chunkZ(), 100L, nbt.length,
                PlanetChunkSnapshotJournal.sha256Hex(nbt));
        PlanetChunkSnapshotCommitter.commit(temporaryDirectory, UNIVERSE, sourceRecord, nbt);
        var preparedRecord = new PlanetChunkSnapshotPreparedStore.PreparedSnapshotRecord(
                address, 3465, 3465, 200L, PlanetChunkSnapshotJournal.sha256Hex(nbt),
                nbt.length, PlanetChunkSnapshotJournal.sha256Hex(nbt));
        new PlanetChunkSnapshotPreparedStore(temporaryDirectory, UNIVERSE).save(preparedRecord, nbt);
        PlanetChunkRestorePlanner.create(temporaryDirectory, address);
        PlanetChunkRestoreBackupService.capture(temporaryDirectory, address, nbt);
    }

    private void transitionTo(
            PlanetChunkAddress address,
            PlanetChunkRestoreTransactionJournal.State target
    ) throws IOException {
        var transaction = journal().read(address).orElseThrow();
        if (target == PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY
                || target == PlanetChunkRestoreTransactionJournal.State.APPLYING
                || target == PlanetChunkRestoreTransactionJournal.State.ROLLBACK_REQUIRED
                || target == PlanetChunkRestoreTransactionJournal.State.COMMITTED) {
            transaction = journal().transition(address, transaction.transactionId(),
                    PlanetChunkRestoreTransactionJournal.State.PLANNED,
                    PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY);
        }
        if (target == PlanetChunkRestoreTransactionJournal.State.APPLYING
                || target == PlanetChunkRestoreTransactionJournal.State.ROLLBACK_REQUIRED
                || target == PlanetChunkRestoreTransactionJournal.State.COMMITTED) {
            transaction = journal().transition(address, transaction.transactionId(),
                    PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY,
                    PlanetChunkRestoreTransactionJournal.State.APPLYING);
        }
        if (target == PlanetChunkRestoreTransactionJournal.State.ROLLBACK_REQUIRED) {
            journal().transition(address, transaction.transactionId(),
                    PlanetChunkRestoreTransactionJournal.State.APPLYING,
                    PlanetChunkRestoreTransactionJournal.State.ROLLBACK_REQUIRED);
        } else if (target == PlanetChunkRestoreTransactionJournal.State.COMMITTED) {
            journal().transition(address, transaction.transactionId(),
                    PlanetChunkRestoreTransactionJournal.State.APPLYING,
                    PlanetChunkRestoreTransactionJournal.State.COMMITTED);
        }
    }

    private byte[] chunkNbt(int x, int z, int dataVersion) throws IOException {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (java.io.DataOutputStream out = new java.io.DataOutputStream(
                new java.util.zip.GZIPOutputStream(bytes))) {
            out.writeByte(10);
            out.writeUTF("");
            out.writeByte(3);
            out.writeUTF("xPos");
            out.writeInt(x);
            out.writeByte(3);
            out.writeUTF("zPos");
            out.writeInt(z);
            out.writeByte(3);
            out.writeUTF("DataVersion");
            out.writeInt(dataVersion);
            out.writeByte(8);
            out.writeUTF("Status");
            out.writeUTF("minecraft:full");
            out.writeByte(9);
            out.writeUTF("sections");
            out.writeByte(0);
            out.writeInt(0);
            out.writeByte(0);
        }
        return bytes.toByteArray();
    }

    private PlanetChunkRestoreTransactionJournal journal() {
        return new PlanetChunkRestoreTransactionJournal(temporaryDirectory, UNIVERSE);
    }

    private static PlanetChunkAddress address(int x, int z) {
        return new PlanetChunkAddress(UNIVERSE, PLANET, x, z);
    }
}
