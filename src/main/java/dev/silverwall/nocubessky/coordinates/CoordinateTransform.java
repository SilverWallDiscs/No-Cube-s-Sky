package dev.silverwall.nocubessky.coordinates;

import dev.silverwall.nocubessky.universe.UniversePosition;

import java.util.Objects;

/**
 * Axis-aligned affine transform between logical universe coordinates (light-years)
 * and the active local-space frame (Minecraft block units).
 *
 * <p>The transform stores the universe coordinate represented by the local origin,
 * plus the local-space coordinate to which that universe origin maps. Astronomical
 * coordinates are never converted to integer BlockPos values directly.</p>
 */
public record CoordinateTransform(
        UniversePosition universeOrigin,
        LocalSpacePosition localOrigin,
        double blocksPerLightYear
) {
    /**
     * One light-year spans one trillion local blocks. At this scale, one AU is
     * roughly 15.8 million blocks, large enough to keep planetary orbits distinct.
     */
    public static final double DEFAULT_BLOCKS_PER_LIGHT_YEAR = 1_000_000_000_000.0;

    public CoordinateTransform {
        Objects.requireNonNull(universeOrigin, "universeOrigin");
        Objects.requireNonNull(localOrigin, "localOrigin");
        if (!Double.isFinite(blocksPerLightYear) || blocksPerLightYear <= 0.0) {
            throw new IllegalArgumentException("Blocks per light-year must be finite and positive.");
        }
    }

    public LocalSpacePosition toLocal(UniversePosition universePosition) {
        Objects.requireNonNull(universePosition, "universePosition");
        UniversePosition relative = universePosition.subtract(universeOrigin);
        return new LocalSpacePosition(
                localOrigin.x() + relative.xLightYears() * blocksPerLightYear,
                localOrigin.y() + relative.yLightYears() * blocksPerLightYear,
                localOrigin.z() + relative.zLightYears() * blocksPerLightYear
        );
    }

    public UniversePosition toUniverse(LocalSpacePosition localPosition) {
        Objects.requireNonNull(localPosition, "localPosition");
        LocalSpacePosition relative = localPosition.subtract(localOrigin);
        return new UniversePosition(
                universeOrigin.xLightYears() + relative.x() / blocksPerLightYear,
                universeOrigin.yLightYears() + relative.y() / blocksPerLightYear,
                universeOrigin.zLightYears() + relative.z() / blocksPerLightYear
        );
    }

    /**
     * Returns the same logical mapping after all local-space objects have been
     * translated by {@code localShift}. The universe coordinate frame is unchanged.
     */
    public CoordinateTransform translatedLocalFrame(LocalSpacePosition localShift) {
        Objects.requireNonNull(localShift, "localShift");
        return new CoordinateTransform(
                universeOrigin,
                localOrigin.add(localShift),
                blocksPerLightYear
        );
    }
}
