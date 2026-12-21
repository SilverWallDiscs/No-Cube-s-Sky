package dev.silverwall.nocubessky.coordinates;

/**
 * Continuous local-space coordinates measured in Minecraft block units.
 *
 * <p>Unlike {@link PlanetLocalPosition}, these coordinates are not wrapped to
 * a planet surface. They represent the current floating-origin frame and may
 * contain fractional values.</p>
 */
public record LocalSpacePosition(double x, double y, double z) {
    public static final LocalSpacePosition ZERO = new LocalSpacePosition(0.0, 0.0, 0.0);

    public LocalSpacePosition {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("Local-space coordinates must be finite.");
        }
    }

    public LocalSpacePosition add(LocalSpacePosition other) {
        return new LocalSpacePosition(x + other.x, y + other.y, z + other.z);
    }

    public LocalSpacePosition subtract(LocalSpacePosition other) {
        return new LocalSpacePosition(x - other.x, y - other.y, z - other.z);
    }

    public LocalSpacePosition multiply(double scalar) {
        if (!Double.isFinite(scalar)) {
            throw new IllegalArgumentException("Local-space scalar must be finite.");
        }
        return new LocalSpacePosition(x * scalar, y * scalar, z * scalar);
    }

    public double length() {
        return Math.hypot(Math.hypot(x, y), z);
    }

    public double maximumAbsoluteComponent() {
        return Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z)));
    }
}
