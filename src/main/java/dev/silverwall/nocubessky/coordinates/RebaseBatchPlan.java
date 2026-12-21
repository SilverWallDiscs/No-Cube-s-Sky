package dev.silverwall.nocubessky.coordinates;

import dev.silverwall.nocubessky.universe.UniversePosition;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable, validated description of a future all-participant origin rebase.
 *
 * <p>The plan contains before/after snapshots and the logical frame transition.
 * It does not apply that transition to Minecraft chunks, entities, players or
 * network clients.</p>
 */
public record RebaseBatchPlan(
        UUID transactionId,
        long preparedAtMillis,
        UUID referenceParticipantId,
        CoordinateTransform previousTransform,
        CoordinateTransform nextTransform,
        LocalSpacePosition localShift,
        LocalSpacePosition referencePositionBefore,
        LocalSpacePosition referencePositionAfter,
        UniversePosition preservedUniversePosition,
        List<RebaseParticipantSnapshot> participantsBefore,
        List<RebaseParticipantSnapshot> participantsAfter
) {
    private static final double UNIVERSE_POSITION_EPSILON = 1.0e-12;

    public RebaseBatchPlan {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(referenceParticipantId, "referenceParticipantId");
        Objects.requireNonNull(previousTransform, "previousTransform");
        Objects.requireNonNull(nextTransform, "nextTransform");
        Objects.requireNonNull(localShift, "localShift");
        Objects.requireNonNull(referencePositionBefore, "referencePositionBefore");
        Objects.requireNonNull(referencePositionAfter, "referencePositionAfter");
        Objects.requireNonNull(preservedUniversePosition, "preservedUniversePosition");
        Objects.requireNonNull(participantsBefore, "participantsBefore");
        Objects.requireNonNull(participantsAfter, "participantsAfter");
        if (preparedAtMillis < 0L) {
            throw new IllegalArgumentException("Transaction preparation time must not be negative.");
        }

        participantsBefore = List.copyOf(participantsBefore);
        participantsAfter = List.copyOf(participantsAfter);
        if (participantsBefore.isEmpty() || participantsBefore.size() != participantsAfter.size()) {
            throw new IllegalArgumentException("A rebase plan requires matching non-empty participant snapshots.");
        }

        Map<UUID, RebaseParticipantSnapshot> beforeById =
                RebaseCoordinator.indexAndValidateParticipants(participantsBefore);
        Map<UUID, RebaseParticipantSnapshot> afterById =
                RebaseCoordinator.indexAndValidateParticipants(participantsAfter);
        if (!beforeById.keySet().equals(afterById.keySet())) {
            throw new IllegalArgumentException("Before/after snapshots must contain the same participant identities.");
        }

        for (RebaseParticipantSnapshot before : participantsBefore) {
            RebaseParticipantSnapshot after = afterById.get(before.entityId());
            RebaseParticipantSnapshot expected = before.withPosition(before.position().add(localShift));
            if (!expected.equals(after)) {
                throw new IllegalArgumentException(
                        "A participant's rebase snapshot must change position only: " + before.entityId()
                );
            }
        }

        RebaseParticipantSnapshot referenceBefore = beforeById.get(referenceParticipantId);
        RebaseParticipantSnapshot referenceAfter = afterById.get(referenceParticipantId);
        if (referenceBefore == null
                || !referenceBefore.position().equals(referencePositionBefore)
                || !referenceAfter.position().equals(referencePositionAfter)) {
            throw new IllegalArgumentException("Reference participant snapshots do not match the rebase plan.");
        }

        UniversePosition actualBefore = previousTransform.toUniverse(referencePositionBefore);
        UniversePosition actualAfter = nextTransform.toUniverse(referencePositionAfter);
        if (!approximatelyEqual(actualBefore, preservedUniversePosition)
                || !approximatelyEqual(actualAfter, preservedUniversePosition)) {
            throw new IllegalArgumentException("The planned frame transition must preserve the reference universe position.");
        }
    }

    private static boolean approximatelyEqual(UniversePosition left, UniversePosition right) {
        return Math.abs(left.xLightYears() - right.xLightYears()) <= UNIVERSE_POSITION_EPSILON
                && Math.abs(left.yLightYears() - right.yLightYears()) <= UNIVERSE_POSITION_EPSILON
                && Math.abs(left.zLightYears() - right.zLightYears()) <= UNIVERSE_POSITION_EPSILON;
    }
}
