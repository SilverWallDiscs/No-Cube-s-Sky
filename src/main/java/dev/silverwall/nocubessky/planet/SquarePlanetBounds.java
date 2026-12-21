package dev.silverwall.nocubessky.planet;

/**
 * A finite square test surface whose opposite edges are connected.
 * Bounds are half-open: minimums are included and maximums are excluded.
 */
public record SquarePlanetBounds(double minX, double minZ, int size) {
    public static final int DEFAULT_TEST_SIZE = 256;

    public SquarePlanetBounds {
        if (!Double.isFinite(minX) || !Double.isFinite(minZ)) {
            throw new IllegalArgumentException("Planet bounds must use finite coordinates.");
        }
        if (size <= 0) {
            throw new IllegalArgumentException("Planet size must be greater than zero.");
        }
    }

    public static SquarePlanetBounds centeredAt(double centerX, double centerZ, int size) {
        if (!Double.isFinite(centerX) || !Double.isFinite(centerZ)) {
            throw new IllegalArgumentException("Planet center must use finite coordinates.");
        }
        // Align the square to chunk boundaries so the test generator can build whole chunks.
        double alignedCenterX = Math.floor(centerX / 16.0) * 16.0;
        double alignedCenterZ = Math.floor(centerZ / 16.0) * 16.0;
        double halfSize = size / 2.0;
        return new SquarePlanetBounds(alignedCenterX - halfSize, alignedCenterZ - halfSize, size);
    }

    public double maxXExclusive() { return minX + size; }
    public double maxZExclusive() { return minZ + size; }
    public double centerX() { return minX + size / 2.0; }
    public double centerZ() { return minZ + size / 2.0; }

    public boolean contains(double x, double z) {
        return x >= minX && x < maxXExclusive()
                && z >= minZ && z < maxZExclusive();
    }

    /** Wraps a local position through either or both connected edges. */
    public WrappedPosition wrap(double x, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("Planet coordinates must be finite.");
        }
        boolean wrappedX = x < minX || x >= maxXExclusive();
        boolean wrappedZ = z < minZ || z >= maxZExclusive();
        return new WrappedPosition(
                wrappedX ? wrapCoordinate(x, minX) : x,
                wrappedZ ? wrapCoordinate(z, minZ) : z,
                wrappedX,
                wrappedZ
        );
    }

    private double wrapCoordinate(double coordinate, double minimum) {
        double offset = coordinate - minimum;
        double wrappedOffset = offset - Math.floor(offset / size) * size;
        return minimum + wrappedOffset;
    }

    public record WrappedPosition(double x, double z, boolean wrappedX, boolean wrappedZ) {
        public boolean didWrap() { return wrappedX || wrappedZ; }
    }
}
