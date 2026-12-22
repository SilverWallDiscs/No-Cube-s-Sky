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

    private PlanetChunkRestoreTransactionJournal journal() {
        return new PlanetChunkRestoreTransactionJournal(temporaryDirectory, UNIVERSE);
    }

    private static PlanetChunkAddress address(int x, int z) {
        return new PlanetChunkAddress(UNIVERSE, PLANET, x, z);
    }
}
