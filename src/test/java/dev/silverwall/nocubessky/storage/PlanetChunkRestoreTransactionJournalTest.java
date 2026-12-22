package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkRestoreTransactionJournalTest {
    private static final UUID UNIVERSE =
            UUID.fromString("c0000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("d0000000-0000-0000-0000-000000000001");
    private static final String PREPARED = "1".repeat(64);
    private static final String SOURCE = "2".repeat(64);

    @TempDir
    Path temporaryDirectory;

    @Test
    void persistsPlannedAndAllAllowedTransactionTransitions() throws IOException {
        PlanetChunkAddress address = address(-1, 7);
        PlanetChunkRestoreTransactionJournal journal = journal();
        var created = journal.createPlan(address, 3465, 3465, PREPARED, SOURCE);
        assertEquals(PlanetChunkRestoreTransactionJournal.State.PLANNED, journal.read(address).orElseThrow().state());

        var ready = journal.transition(address, created.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.PLANNED,
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY);
        assertTrue(ready.updatedAtMillis() > created.updatedAtMillis());

        var applying = journal.transition(address, created.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY,
                PlanetChunkRestoreTransactionJournal.State.APPLYING);
        assertTrue(applying.updatedAtMillis() > ready.updatedAtMillis());

        var rollbackRequired = journal.transition(address, created.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.APPLYING,
                PlanetChunkRestoreTransactionJournal.State.ROLLBACK_REQUIRED);
        var rolledBack = journal.transition(address, created.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.ROLLBACK_REQUIRED,
                PlanetChunkRestoreTransactionJournal.State.ROLLED_BACK);

        assertEquals(PlanetChunkRestoreTransactionJournal.State.ROLLED_BACK, rolledBack.state());
        assertTrue(rolledBack.updatedAtMillis() > rollbackRequired.updatedAtMillis());
    }

    @Test
    void refusesInvalidTransitionsAndStaleExpectedStates() throws IOException {
        PlanetChunkAddress address = address(2, 3);
        var created = journal().createPlan(address, 3465, 3465, PREPARED, SOURCE);
        assertThrows(IOException.class, () -> journal().transition(address, created.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.PLANNED,
                PlanetChunkRestoreTransactionJournal.State.COMMITTED));
        assertThrows(IOException.class, () -> journal().transition(address, created.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.PLANNED,
                PlanetChunkRestoreTransactionJournal.State.APPLYING));

        var ready = journal().transition(address, created.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.PLANNED,
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY);
        assertThrows(IOException.class, () -> journal().transition(address, created.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY,
                PlanetChunkRestoreTransactionJournal.State.COMMITTED));
        assertThrows(IOException.class, () -> journal().transition(address, created.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.PLANNED,
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY));
        assertEquals(PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY, ready.state());
    }

    @Test
    void refusesStaleTransactionIdAndDuplicateNonTerminalPlan() throws IOException {
        PlanetChunkAddress address = address(4, 4);
        var created = journal().createPlan(address, 3465, 3465, PREPARED, SOURCE);
        assertThrows(IOException.class, () -> journal().transition(address, UUID.randomUUID(),
                PlanetChunkRestoreTransactionJournal.State.PLANNED,
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY));
        assertThrows(IOException.class,
                () -> journal().createPlan(address, 3465, 3465, PREPARED, SOURCE));
        assertEquals(created.transactionId(), journal().read(address).orElseThrow().transactionId());
    }

    @Test
    void allowsNewPlanOnlyAfterPreviousTransactionIsTerminal() throws IOException {
        PlanetChunkAddress address = address(5, 6);
        var first = journal().createPlan(address, 3465, 3465, PREPARED, SOURCE);
        journal().transition(address, first.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.PLANNED,
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY);
        journal().transition(address, first.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY,
                PlanetChunkRestoreTransactionJournal.State.APPLYING);
        journal().transition(address, first.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.APPLYING,
                PlanetChunkRestoreTransactionJournal.State.COMMITTED);

        var second = journal().createPlan(address, 3465, 3465, PREPARED, SOURCE);
        assertNotEquals(first.transactionId(), second.transactionId());
        assertEquals(PlanetChunkRestoreTransactionJournal.State.PLANNED, second.state());
    }

    @Test
    void rejectsCorruptOrTruncatedJournal() throws IOException {
        PlanetChunkAddress address = address(9, 9);
        var record = journal().createPlan(address, 3465, 3465, PREPARED, SOURCE);
        Path path = journal().filePathFor(address);
        byte[] bytes = Files.readAllBytes(path);
        bytes[bytes.length - 1] ^= 0x20;
        Files.write(path, bytes);
        assertThrows(IOException.class, () -> journal().read(address));

        Files.write(path, new byte[]{1, 2, 3});
        assertThrows(IOException.class, () -> journal().read(address));
    }

    @Test
    void isolatesTransactionRecordsByUniverseAndPlanet() throws IOException {
        PlanetChunkRestoreTransactionJournal journal = journal();
        PlanetChunkAddress owned = address(0, 0);
        PlanetChunkAddress foreign = new PlanetChunkAddress(
                UUID.fromString("e0000000-0000-0000-0000-000000000001"), PLANET, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> journal.filePathFor(foreign));
        assertTrue(journal.read(owned).isEmpty());
    }

    private PlanetChunkRestoreTransactionJournal journal() {
        return new PlanetChunkRestoreTransactionJournal(temporaryDirectory, UNIVERSE);
    }

    private static PlanetChunkAddress address(int x, int z) {
        return new PlanetChunkAddress(UNIVERSE, PLANET, x, z);
    }
}
