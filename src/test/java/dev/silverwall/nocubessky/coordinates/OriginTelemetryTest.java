package dev.silverwall.nocubessky.coordinates;

import dev.silverwall.nocubessky.universe.UniversePosition;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OriginTelemetryTest {
    private static final CoordinateTransform TRANSFORM = new CoordinateTransform(
            new UniversePosition(1.0, -2.0, 3.0),
            LocalSpacePosition.ZERO,
            CoordinateTransform.DEFAULT_BLOCKS_PER_LIGHT_YEAR
    );

    @Test
    void previewWithoutRecenteringIsRecordedAndPrecisionIsMeasured() {
        UUID player = UUID.randomUUID();
        LocalSpacePosition reference = new LocalSpacePosition(1200.25, 90.0, -256.5);
        OriginTelemetry telemetry = OriginTelemetry.empty().recordPreview(
                player, 1000L, reference, Optional.empty(), TRANSFORM
        );

        assertEquals(1L, telemetry.previewCount());
        assertEquals(1000L, telemetry.lastPreviewAtMillis());
        assertEquals(player, telemetry.lastPreviewPlayer());
        assertEquals(reference, telemetry.lastReferencePosition());
        assertEquals(LocalSpacePosition.ZERO, telemetry.lastPlannedShift());
        assertEquals(reference, telemetry.lastReferenceAfter());
        assertEquals(reference.maximumAbsoluteComponent(), telemetry.maximumAxisOffsetBlocks());
        assertEquals(0.0, telemetry.maximumRoundTripErrorBlocks(), 0.01);
    }

    @Test
    void plannedRecenteringRecordsTranslationAndPreservesMaximumObservedOffset() {
        UUID player = UUID.randomUUID();
        LocalSpacePosition reference = new LocalSpacePosition(20_001.5, 128.0, -17_601.25);
        OriginManager manager = OriginManager.createDefault(TRANSFORM);
        var plan = manager.previewRecenter(reference);

        OriginTelemetry first = OriginTelemetry.empty().recordPreview(
                player, 1000L, reference, plan, TRANSFORM
        );
        OriginTelemetry next = first.recordPreview(
                player, 2000L, new LocalSpacePosition(500.0, 80.0, 600.0),
                Optional.empty(), TRANSFORM
        );

        assertEquals(2L, next.previewCount());
        assertEquals(2000L, next.lastPreviewAtMillis());
        assertEquals(plan.orElseThrow().localShift(), first.lastPlannedShift());
        assertEquals(plan.orElseThrow().referenceAfter(), first.lastReferenceAfter());
        assertEquals(reference.maximumAbsoluteComponent(), next.maximumAxisOffsetBlocks());
        assertEquals(first.maximumAxisOffsetBlocks(), next.maximumAxisOffsetBlocks());
    }

    @Test
    void invalidCountersTimestampsAndPrecisionMetricsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new OriginTelemetry(
                -1L, 0L, null, LocalSpacePosition.ZERO, LocalSpacePosition.ZERO,
                LocalSpacePosition.ZERO, 0.0, 0.0
        ));
        assertThrows(IllegalArgumentException.class, () -> new OriginTelemetry(
                1L, 0L, null, LocalSpacePosition.ZERO, LocalSpacePosition.ZERO,
                LocalSpacePosition.ZERO, 0.0, 0.0
        ));
        assertThrows(IllegalArgumentException.class, () -> OriginTelemetry.empty().recordPreview(
                UUID.randomUUID(), -1L, LocalSpacePosition.ZERO, Optional.empty(), TRANSFORM
        ));
    }

    @Test
    void previewPlanMustBelongToTheRecordedFrameAndPosition() {
        OriginManager manager = OriginManager.createDefault(TRANSFORM);
        LocalSpacePosition requested = new LocalSpacePosition(20_000.0, 0.0, 0.0);
        var stalePlan = manager.previewRecenter(requested);
        assertThrows(IllegalArgumentException.class, () -> OriginTelemetry.empty().recordPreview(
                UUID.randomUUID(), 1L, new LocalSpacePosition(20_001.0, 0.0, 0.0),
                stalePlan, TRANSFORM
        ));
    }
}
