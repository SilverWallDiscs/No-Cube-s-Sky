package dev.silverwall.nocubessky.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * Read-only classification of a durable restore transaction after a restart.
 * This intentionally inspects the journal only; it does not validate payloads or change world data.
 */
public final class PlanetChunkRestoreRecoveryPreview {
    private PlanetChunkRestoreRecoveryPreview() {
    }

    public static RecoveryResult inspect(Path archiveRoot, PlanetChunkAddress address) throws IOException {
        Objects.requireNonNull(archiveRoot, "archiveRoot");
        Objects.requireNonNull(address, "address");

        Optional<PlanetChunkRestoreTransactionJournal.TransactionRecord> transaction =
                new PlanetChunkRestoreTransactionJournal(archiveRoot, address.universeId()).read(address);
        RecoveryStatus status = transaction
                .map(record -> RecoveryStatus.forState(record.state()))
                .orElse(RecoveryStatus.NO_TRANSACTION);
        return new RecoveryResult(address, transaction, status);
    }

    public enum RecoveryStatus {
        NO_TRANSACTION("not-found", "No durable restore transaction exists for this chunk."),
        PLANNED("not-started", "Run the existing preflight and authorization steps before any future apply."),
        READY_TO_APPLY("authorized-not-applied",
                "Revalidate all source, prepared and rollback artifacts before any future apply."),
        APPLYING("interrupted-ambiguous",
                "Do not resume automatically; inspect the live chunk and transaction-bound backup manually."),
        ROLLBACK_REQUIRED("rollback-pending",
                "Verify the transaction-bound backup before any explicit rollback operation."),
        COMMITTED("already-committed", "The transaction is terminal; no automatic recovery action is needed."),
        ROLLED_BACK("already-rolled-back", "The rollback is terminal; no automatic recovery action is needed.");

        private final String code;
        private final String nextStep;

        RecoveryStatus(String code, String nextStep) {
            this.code = code;
            this.nextStep = nextStep;
        }

        public String code() {
            return code;
        }

        public String nextStep() {
            return nextStep;
        }

        private static RecoveryStatus forState(PlanetChunkRestoreTransactionJournal.State state) {
            return switch (state) {
                case PLANNED -> PLANNED;
                case READY_TO_APPLY -> READY_TO_APPLY;
                case APPLYING -> APPLYING;
                case ROLLBACK_REQUIRED -> ROLLBACK_REQUIRED;
                case COMMITTED -> COMMITTED;
                case ROLLED_BACK -> ROLLED_BACK;
            };
        }
    }

    public record RecoveryResult(
            PlanetChunkAddress address,
            Optional<PlanetChunkRestoreTransactionJournal.TransactionRecord> transaction,
            RecoveryStatus status
    ) {
        public RecoveryResult {
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(transaction, "transaction");
            Objects.requireNonNull(status, "status");
            if (transaction.isEmpty() != (status == RecoveryStatus.NO_TRANSACTION)
                    || (transaction.isPresent()
                    && (!transaction.orElseThrow().address().equals(address)
                    || RecoveryStatus.forState(transaction.orElseThrow().state()) != status))) {
                throw new IllegalArgumentException("Restore recovery preview does not match its journal record.");
            }
        }
    }
}
