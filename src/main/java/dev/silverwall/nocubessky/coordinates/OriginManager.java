package dev.silverwall.nocubessky.coordinates;

import dev.silverwall.nocubessky.universe.UniversePosition;

import java.util.Objects;
import java.util.Optional;

/**
 * Mathematical floating-origin manager.
 *
 * <p>This class plans and applies coordinate-frame changes without mutating
 * Minecraft worlds. A later server integration must apply the returned local
 * translation consistently to entities, chunks, passengers, projectiles and
 * clients before the new frame is made active.</p>
 */
public final class OriginManager {
    public static final double DEFAULT_RECENTER_THRESHOLD_BLOCKS = 16_384.0;
    public static final double DEFAULT_ALIGNMENT_GRID_BLOCKS = 1_024.0;

    private final CoordinateTransform transform;
    private final double recenterThresholdBlocks;
    private final double alignmentGridBlocks;
    private final long recenterCount;

    public OriginManager(
            CoordinateTransform transform,
            double recenterThresholdBlocks,
            double alignmentGridBlocks
    ) {
        this(transform, recenterThresholdBlocks, alignmentGridBlocks, 0L);
    }

    private OriginManager(
            CoordinateTransform transform,
            double recenterThresholdBlocks,
            double alignmentGridBlocks,
            long recenterCount
    ) {
        this.transform = Objects.requireNonNull(transform, "transform");
        if (!Double.isFinite(recenterThresholdBlocks) || recenterThresholdBlocks <= 0.0) {
            throw new IllegalArgumentException("Recenter threshold must be finite and positive.");
        }
        if (!Double.isFinite(alignmentGridBlocks) || alignmentGridBlocks <= 0.0) {
            throw new IllegalArgumentException("Alignment grid must be finite and positive.");
        }
        if (recenterCount < 0L) {
            throw new IllegalArgumentException("Recenter count must not be negative.");
        }
        this.recenterThresholdBlocks = recenterThresholdBlocks;
        this.alignmentGridBlocks = alignmentGridBlocks;
        this.recenterCount = recenterCount;
    }

    public static OriginManager createDefault(CoordinateTransform transform) {
        return new OriginManager(
                transform,
                DEFAULT_RECENTER_THRESHOLD_BLOCKS,
                DEFAULT_ALIGNMENT_GRID_BLOCKS
        );
    }

    public CoordinateTransform transform() {
        return transform;
    }

    public double recenterThresholdBlocks() {
        return recenterThresholdBlocks;
    }

    public double alignmentGridBlocks() {
        return alignmentGridBlocks;
    }

    public long recenterCount() {
        return recenterCount;
    }

    /**
     * Recenter when any local axis exceeds the configured safe range.
     */
    public boolean shouldRecenter(LocalSpacePosition referencePosition) {
        Objects.requireNonNull(referencePosition, "referencePosition");
        return referencePosition.maximumAbsoluteComponent() > recenterThresholdBlocks;
    }

    /**
     * Builds a chunk-grid-aligned translation plan. The returned shift is the
     * delta that must be applied to every local-space object by a future world hook.
     */
    public Optional<RecenterPlan> previewRecenter(LocalSpacePosition referencePosition) {
        Objects.requireNonNull(referencePosition, "referencePosition");
        if (!shouldRecenter(referencePosition)) {
            return Optional.empty();
        }

        LocalSpacePosition shift = new LocalSpacePosition(
                -snapToGrid(referencePosition.x()),
                -snapToGrid(referencePosition.y()),
                -snapToGrid(referencePosition.z())
        );
        LocalSpacePosition referenceAfter = referencePosition.add(shift);
        UniversePosition preservedUniversePosition = transform.toUniverse(referencePosition);
        CoordinateTransform nextTransform = transform.translatedLocalFrame(shift);

        return Optional.of(new RecenterPlan(
                transform,
                nextTransform,
                referencePosition,
                shift,
                referenceAfter,
                preservedUniversePosition,
                recenterThresholdBlocks,
                alignmentGridBlocks
        ));
    }

    /**
     * Activates a previously previewed frame in this pure-Java manager.
     * The Minecraft world itself is deliberately not modified here.
     */
    public OriginManager apply(RecenterPlan plan) {
        Objects.requireNonNull(plan, "plan");
        if (!transform.equals(plan.previousTransform())
                || Double.compare(recenterThresholdBlocks, plan.recenterThresholdBlocks()) != 0
                || Double.compare(alignmentGridBlocks, plan.alignmentGridBlocks()) != 0) {
            throw new IllegalArgumentException("Recenter plan does not belong to this origin manager state.");
        }
        return new OriginManager(
                plan.nextTransform(),
                recenterThresholdBlocks,
                alignmentGridBlocks,
                Math.addExact(recenterCount, 1L)
        );
    }

    private double snapToGrid(double coordinate) {
        double gridIndex = Math.rint(coordinate / alignmentGridBlocks);
        double snapped = gridIndex * alignmentGridBlocks;
        if (!Double.isFinite(snapped)) {
            throw new IllegalArgumentException("Local coordinate is too large to align to the origin grid.");
        }
        return snapped;
    }

    public record RecenterPlan(
            CoordinateTransform previousTransform,
            CoordinateTransform nextTransform,
            LocalSpacePosition referenceBefore,
            LocalSpacePosition localShift,
            LocalSpacePosition referenceAfter,
            UniversePosition preservedUniversePosition,
            double recenterThresholdBlocks,
            double alignmentGridBlocks
    ) {
        public RecenterPlan {
            Objects.requireNonNull(previousTransform, "previousTransform");
            Objects.requireNonNull(nextTransform, "nextTransform");
            Objects.requireNonNull(referenceBefore, "referenceBefore");
            Objects.requireNonNull(localShift, "localShift");
            Objects.requireNonNull(referenceAfter, "referenceAfter");
            Objects.requireNonNull(preservedUniversePosition, "preservedUniversePosition");
            if (!Double.isFinite(recenterThresholdBlocks) || recenterThresholdBlocks <= 0.0
                    || !Double.isFinite(alignmentGridBlocks) || alignmentGridBlocks <= 0.0) {
                throw new IllegalArgumentException("Recenter plan thresholds must be finite and positive.");
            }
        }
    }
}
