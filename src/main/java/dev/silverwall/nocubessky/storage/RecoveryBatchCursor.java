package dev.silverwall.nocubessky.storage;

import java.util.List;
import java.util.Objects;

/**
 * Immutable-input cursor that exposes bounded, ordered slices of recovery work.
 */
final class RecoveryBatchCursor<T> {
    private final List<T> entries;
    private int nextIndex;

    RecoveryBatchCursor(List<T> entries) {
        this.entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
    }

    List<T> nextBatch(int maximumEntries) {
        if (maximumEntries <= 0) {
            throw new IllegalArgumentException("Batch size must be positive.");
        }
        int remaining = entries.size() - nextIndex;
        int count = Math.min(maximumEntries, remaining);
        int endIndex = nextIndex + count;
        List<T> batch = List.copyOf(entries.subList(nextIndex, endIndex));
        nextIndex = endIndex;
        return batch;
    }

    boolean isComplete() {
        return nextIndex >= entries.size();
    }

    int processedCount() {
        return nextIndex;
    }

    int totalCount() {
        return entries.size();
    }
}
