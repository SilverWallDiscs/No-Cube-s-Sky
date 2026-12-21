package dev.silverwall.nocubessky.coordinates;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable precision and recenter-preview telemetry for one persisted origin frame.
 *
 * <p>This records diagnostic previews only. It never claims that a Minecraft
 * world rebase was applied.</p>
 */
public record OriginTelemetry(
        long previewCount,
        long lastPreviewAtMillis,
        UUID lastPreviewPlayer,
        LocalSpacePosition lastReferencePosition,
        LocalSpacePosition lastPlannedShift,
        LocalSpacePosition lastReferenceAfter,
        double maximumAxisOffsetBlocks,
        double maximumRoundTripErrorBlocks
) {
    public OriginTelemetry {
        if (previewCount < 0L || lastPreviewAtMillis < 0L) {
            throw new IllegalArgumentException("Origin telemetry counters and timestamps must not be negative.");
        }
        Objects.requireNonNull(lastReferencePosition, "lastReferencePosition");
        Objects.requireNonNull(lastPlannedShift, "lastPlannedShift");
        Objects.requireNonNull(lastReferenceAfter, "lastReferenceAfter");
        requireFiniteNonNegative(maximumAxisOffsetBlocks, "maximumAxisOffsetBlocks");
        requireFiniteNonNegative(maximumRoundTripErrorBlocks, "maximumRoundTripErrorBlocks");
        if (previewCount == 0L && lastPreviewPlayer != null) {
            throw new IllegalArgumentException("An empty origin telemetry record cannot have a preview player.");
        }
        if (previewCount > 0L && lastPreviewPlayer == null) {
            throw new IllegalArgumentException("A recorded origin preview must identify its player.");
        }
    }

    public static OriginTelemetry empty() {
        return new OriginTelemetry(
                0L,
                0L,
                null,
                LocalSpacePosition.ZERO,
                LocalSpacePosition.ZERO,
                LocalSpacePosition.ZERO,
                0.0,
                0.0
        );
    }

    public OriginTelemetry recordPreview(
            UUID playerId,
            long previewAtMillis,
            LocalSpacePosition referencePosition,
            Optional<OriginManager.RecenterPlan> plan,
            CoordinateTransform transform
    ) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(referencePosition, "referencePosition");
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(transform, "transform");
        if (previewAtMillis < 0L) {
            throw new IllegalArgumentException("Preview timestamp must not be negative.");
        }

        LocalSpacePosition roundTrip = transform.toLocal(transform.toUniverse(referencePosition));
        double roundTripError = referencePosition.subtract(roundTrip).maximumAbsoluteComponent();

        LocalSpacePosition shift = LocalSpacePosition.ZERO;
        LocalSpacePosition after = referencePosition;
        if (plan.isPresent()) {
            OriginManager.RecenterPlan recenterPlan = plan.orElseThrow();
            if (!transform.equals(recenterPlan.previousTransform())
                    || !referencePosition.equals(recenterPlan.referenceBefore())) {
                throw new IllegalArgumentException("Preview plan does not match the recorded transform and position.");
            }
            shift = recenterPlan.localShift();
            after = recenterPlan.referenceAfter();
        }

        return new OriginTelemetry(
                Math.addExact(previewCount, 1L),
                previewAtMillis,
                playerId,
                referencePosition,
                shift,
                after,
                Math.max(maximumAxisOffsetBlocks, referencePosition.maximumAbsoluteComponent()),
                Math.max(maximumRoundTripErrorBlocks, roundTripError)
        );
    }

    private static void requireFiniteNonNegative(double value, String field) {
        if (!Double.isFinite(value) || value < 0.0) {
            throw new IllegalArgumentException(field + " must be finite and non-negative.");
        }
    }
}
