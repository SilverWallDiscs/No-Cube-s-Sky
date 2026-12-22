package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;

import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryBatchCursorTest {
    @Test
    void returnsAtMostConfiguredEntriesPerBatch() {
        RecoveryBatchCursor<Integer> cursor = new RecoveryBatchCursor<>(List.of(1, 2, 3, 4, 5));

        assertEquals(List.of(1, 2), cursor.nextBatch(2));
        assertEquals(2, cursor.processedCount());
        assertFalse(cursor.isComplete());
        assertEquals(List.of(3, 4), cursor.nextBatch(2));
        assertEquals(List.of(5), cursor.nextBatch(2));
        assertTrue(cursor.isComplete());
    }

    @Test
    void batchesPreserveOrderWithoutDuplicatesOrSkippedEntries() {
        List<String> entries = List.of("a", "b", "c", "d", "e", "f", "g");
        RecoveryBatchCursor<String> cursor = new RecoveryBatchCursor<>(entries);
        java.util.ArrayList<String> processed = new java.util.ArrayList<>();

        while (!cursor.isComplete()) {
            processed.addAll(cursor.nextBatch(3));
        }

        assertEquals(entries, processed);
        assertEquals(entries.size(), cursor.processedCount());
    }

    @Test
    void emptyCursorIsAlreadyCompleteAndReturnsEmptyBatches() {
        RecoveryBatchCursor<Integer> cursor = new RecoveryBatchCursor<>(List.of());

        assertTrue(cursor.isComplete());
        assertTrue(cursor.nextBatch(1).isEmpty());
        assertEquals(0, cursor.totalCount());
    }

    @Test
    void rejectsZeroAndNegativeBatchSizes() {
        RecoveryBatchCursor<Integer> cursor = new RecoveryBatchCursor<>(List.of(1));

        assertThrows(IllegalArgumentException.class, () -> cursor.nextBatch(0));
        assertThrows(IllegalArgumentException.class, () -> cursor.nextBatch(-1));
    }

    @Test
    void capturesInputAndReturnedBatchesAsImmutableCopies() {
        java.util.ArrayList<Integer> source = new java.util.ArrayList<>(List.of(1, 2));
        RecoveryBatchCursor<Integer> cursor = new RecoveryBatchCursor<>(source);
        source.add(3);

        List<Integer> batch = cursor.nextBatch(2);
        assertEquals(List.of(1, 2), batch);
        assertThrows(UnsupportedOperationException.class, () -> batch.add(4));
        assertTrue(cursor.isComplete());
    }
}
