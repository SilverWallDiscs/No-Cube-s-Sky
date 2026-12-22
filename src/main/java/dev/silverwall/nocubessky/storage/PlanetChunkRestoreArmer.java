package dev.silverwall.nocubessky.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Grants a durable READY_TO_APPLY authorization only after the complete
 * source/prepared/plan/rollback artifact preflight succeeds.
 * This service does not mutate a Minecraft world.
 */
public final class PlanetChunkRestoreArmer {
    private PlanetChunkRestoreArmer() {
    }

    public static ArmResult arm(Path archiveRoot, PlanetChunkAddress address) throws IOException {
        Objects.requireNonNull(archiveRoot, "archiveRoot");
        Objects.requireNonNull(address, "address");

        PlanetChunkRestorePreflight.PreflightResult preflight =
                PlanetChunkRestorePreflight.inspect(archiveRoot, address);
        PlanetChunkRestoreTransactionJournal journal =
                new PlanetChunkRestoreTransactionJournal(archiveRoot, address.universeId());
        PlanetChunkRestoreTransactionJournal.TransactionRecord authorized = journal.transition(
                address,
                preflight.transactionId(),
                PlanetChunkRestoreTransactionJournal.State.PLANNED,
                PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY
        );
        return new ArmResult(authorized, preflight);
    }

    public record ArmResult(
            PlanetChunkRestoreTransactionJournal.TransactionRecord transaction,
            PlanetChunkRestorePreflight.PreflightResult preflight
    ) {
        public ArmResult {
            Objects.requireNonNull(transaction, "transaction");
            Objects.requireNonNull(preflight, "preflight");
            if (transaction.state() != PlanetChunkRestoreTransactionJournal.State.READY_TO_APPLY
                    || !transaction.transactionId().equals(preflight.transactionId())
                    || !transaction.address().equals(preflight.address())) {
                throw new IllegalArgumentException("Restore authorization result does not match its preflight.");
            }
        }
    }
}
