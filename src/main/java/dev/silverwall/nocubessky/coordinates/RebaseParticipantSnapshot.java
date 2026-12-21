package dev.silverwall.nocubessky.coordinates;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable server-side state captured for one object participating in a future
 * floating-origin transaction.
 *
 * <p>This is a value object, not a live Minecraft entity. Creating or translating
 * a snapshot never mutates the world.</p>
 */
public record RebaseParticipantSnapshot(
        UUID entityId,
        LocalSpacePosition position,
        float yawDegrees,
        float pitchDegrees,
        LocalSpacePosition velocity,
        boolean onGround,
        float fallDistance,
        boolean fallFlying,
        boolean player,
        boolean flying,
        boolean allowFlying,
        boolean sprinting,
        UUID vehicleId,
        List<UUID> passengerIds
) {
    public RebaseParticipantSnapshot {
        Objects.requireNonNull(entityId, "entityId");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(velocity, "velocity");
        Objects.requireNonNull(passengerIds, "passengerIds");
        if (!Float.isFinite(yawDegrees) || !Float.isFinite(pitchDegrees)) {
            throw new IllegalArgumentException("Participant rotation must be finite.");
        }
        if (!Float.isFinite(fallDistance) || fallDistance < 0.0f) {
            throw new IllegalArgumentException("Participant fall distance must be finite and non-negative.");
        }
        if (flying && !allowFlying) {
            throw new IllegalArgumentException("A participant cannot be flying without flight permission.");
        }
        passengerIds = List.copyOf(passengerIds);
        Set<UUID> uniquePassengers = new HashSet<>();
        for (UUID passengerId : passengerIds) {
            Objects.requireNonNull(passengerId, "passengerId");
            if (entityId.equals(passengerId)) {
                throw new IllegalArgumentException("A participant cannot be its own passenger.");
            }
            if (!uniquePassengers.add(passengerId)) {
                throw new IllegalArgumentException("Passenger identities must be unique.");
            }
        }
        if (entityId.equals(vehicleId)) {
            throw new IllegalArgumentException("A participant cannot ride itself.");
        }
    }

    public RebaseParticipantSnapshot withPosition(LocalSpacePosition nextPosition) {
        return new RebaseParticipantSnapshot(
                entityId,
                nextPosition,
                yawDegrees,
                pitchDegrees,
                velocity,
                onGround,
                fallDistance,
                fallFlying,
                player,
                flying,
                allowFlying,
                sprinting,
                vehicleId,
                passengerIds
        );
    }
}
