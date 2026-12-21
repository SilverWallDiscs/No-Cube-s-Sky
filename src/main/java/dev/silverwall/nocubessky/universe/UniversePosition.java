package dev.silverwall.nocubessky.universe;

/**
 * Logical position in the universe coordinate frame.
 *
 * <p>All components are measured in light-years. These values are logical
 * simulation coordinates and must never be copied directly into Minecraft BlockPos.</p>
 */
public record UniversePosition(double xLightYears, double yLightYears, double zLightYears) {
    public static final UniversePosition ORIGIN = new UniversePosition(0.0, 0.0, 0.0);
    public static final double ASTRONOMICAL_UNITS_PER_LIGHT_YEAR = 63_241.07708426628;

    public UniversePosition {
        if (!Double.isFinite(xLightYears) || !Double.isFinite(yLightYears)
                || !Double.isFinite(zLightYears)) {
            throw new IllegalArgumentException("Universe coordinates must be finite.");
        }
    }

    public UniversePosition add(UniversePosition other) {
        return new UniversePosition(
                xLightYears + other.xLightYears,
                yLightYears + other.yLightYears,
                zLightYears + other.zLightYears
        );
    }

    public UniversePosition subtract(UniversePosition other) {
        return new UniversePosition(
                xLightYears - other.xLightYears,
                yLightYears - other.yLightYears,
                zLightYears - other.zLightYears
        );
    }

    public double distanceTo(UniversePosition other) {
        return Math.sqrt(
                square(xLightYears - other.xLightYears)
                        + square(yLightYears - other.yLightYears)
                        + square(zLightYears - other.zLightYears)
        );
    }

    public static UniversePosition fromAstronomicalUnits(double xAu, double yAu, double zAu) {
        return new UniversePosition(
                xAu / ASTRONOMICAL_UNITS_PER_LIGHT_YEAR,
                yAu / ASTRONOMICAL_UNITS_PER_LIGHT_YEAR,
                zAu / ASTRONOMICAL_UNITS_PER_LIGHT_YEAR
        );
    }

    private static double square(double value) {
        return value * value;
    }
}
