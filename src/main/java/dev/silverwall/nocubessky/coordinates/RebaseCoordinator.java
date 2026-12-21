package dev.silverwall.nocubessky.coordinates;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Builds and validates immutable rebase batches without mutating Minecraft.
 *
 * <p>The second validation pass is intended to run immediately before a future
 * world mutation. It rejects a plan if the active frame, participant set,
 * participant state or mounted-entity graph changed after preparation.</p>
 */
public final class RebaseCoordinator {
    private RebaseCoordinator() {
    }

    public static RebaseBatchPlan prepare(
            UUID transactionId,
            long preparedAtMillis,
            CoordinateTransform activeTransform,
            OriginManager.RecenterPlan framePlan,
            UUID referenceParticipantId,
            List<RebaseParticipantSnapshot> participants
    ) {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(activeTransform, "activeTransform");
        Objects.requireNonNull(framePlan, "framePlan");
        Objects.requireNonNull(referenceParticipantId, "referenceParticipantId");
        Objects.requireNonNull(participants, "participants");

        if (!activeTransform.equals(framePlan.previousTransform())) {
            throw new IllegalArgumentException("Recenter plan was created for a different active origin frame.");
        }

        List<RebaseParticipantSnapshot> ordered = orderedCopy(participants);
        Map<UUID, RebaseParticipantSnapshot> byId = indexAndValidateParticipants(ordered);
        RebaseParticipantSnapshot reference = byId.get(referenceParticipantId);
        if (reference == null || !reference.position().equals(framePlan.referenceBefore())) {
            throw new IllegalArgumentException("Reference participant must match the recenter plan's source position.");
        }

        List<RebaseParticipantSnapshot> translated = new ArrayList<>(ordered.size());
        for (RebaseParticipantSnapshot participant : ordered) {
            translated.add(participant.withPosition(participant.position().add(framePlan.localShift())));
        }

        return new RebaseBatchPlan(
                transactionId,
                preparedAtMillis,
                referenceParticipantId,
                framePlan.previousTransform(),
                framePlan.nextTransform(),
                framePlan.localShift(),
                framePlan.referenceBefore(),
                framePlan.referenceAfter(),
                framePlan.preservedUniversePosition(),
                ordered,
                translated
        );
    }

    /**
     * Rechecks the complete captured state before a future transaction commits.
     *
     * @throws IllegalStateException when the frame or any participant changed
     *                               after the plan was prepared
     */
    public static void validateBeforeCommit(
            RebaseBatchPlan plan,
            CoordinateTransform activeTransform,
            List<RebaseParticipantSnapshot> liveParticipants
    ) {
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(activeTransform, "activeTransform");
        Objects.requireNonNull(liveParticipants, "liveParticipants");

        if (!plan.previousTransform().equals(activeTransform)) {
            throw new IllegalStateException("Origin frame changed after the rebase transaction was prepared.");
        }

        List<RebaseParticipantSnapshot> orderedLive = orderedCopy(liveParticipants);
        Map<UUID, RebaseParticipantSnapshot> liveById;
        try {
            liveById = indexAndValidateParticipants(orderedLive);
        } catch (IllegalArgumentException invalidLiveGraph) {
            throw new IllegalStateException(
                    "Participant or mounted-entity graph changed after the rebase transaction was prepared.",
                    invalidLiveGraph
            );
        }
        Map<UUID, RebaseParticipantSnapshot> expectedById =
                indexAndValidateParticipants(plan.participantsBefore());
        if (!expectedById.keySet().equals(liveById.keySet())) {
            throw new IllegalStateException("Participant identities changed after the rebase transaction was prepared.");
        }

        for (Map.Entry<UUID, RebaseParticipantSnapshot> expected : expectedById.entrySet()) {
            if (!expected.getValue().equals(liveById.get(expected.getKey()))) {
                throw new IllegalStateException(
                        "Participant state changed after the rebase transaction was prepared: " + expected.getKey()
                );
            }
        }
    }

    private static List<RebaseParticipantSnapshot> orderedCopy(
            List<RebaseParticipantSnapshot> participants
    ) {
        List<RebaseParticipantSnapshot> ordered = new ArrayList<>(participants);
        ordered.sort(Comparator.comparing(snapshot -> snapshot.entityId().toString()));
        return List.copyOf(ordered);
    }

    static Map<UUID, RebaseParticipantSnapshot> indexAndValidateParticipants(
            List<RebaseParticipantSnapshot> participants
    ) {
        Objects.requireNonNull(participants, "participants");
        Map<UUID, RebaseParticipantSnapshot> byId = new HashMap<>();
        for (RebaseParticipantSnapshot participant : participants) {
            Objects.requireNonNull(participant, "participant");
            if (byId.putIfAbsent(participant.entityId(), participant) != null) {
                throw new IllegalArgumentException("Duplicate rebase participant identity: " + participant.entityId());
            }
        }

        for (RebaseParticipantSnapshot participant : byId.values()) {
            if (participant.vehicleId() != null) {
                RebaseParticipantSnapshot vehicle = byId.get(participant.vehicleId());
                if (vehicle == null || !vehicle.passengerIds().contains(participant.entityId())) {
                    throw new IllegalArgumentException("Incomplete vehicle/passenger relation for " + participant.entityId());
                }
            }
            for (UUID passengerId : participant.passengerIds()) {
                RebaseParticipantSnapshot passenger = byId.get(passengerId);
                if (passenger == null || !participant.entityId().equals(passenger.vehicleId())) {
                    throw new IllegalArgumentException("Incomplete passenger/vehicle relation for " + passengerId);
                }
            }
        }

        for (RebaseParticipantSnapshot participant : byId.values()) {
            Set<UUID> ancestry = new HashSet<>();
            RebaseParticipantSnapshot current = participant;
            while (current != null) {
                if (!ancestry.add(current.entityId())) {
                    throw new IllegalArgumentException("Vehicle/passenger graph contains a cycle.");
                }
                current = current.vehicleId() == null ? null : byId.get(current.vehicleId());
            }
        }
        return Map.copyOf(byId);
    }
}
