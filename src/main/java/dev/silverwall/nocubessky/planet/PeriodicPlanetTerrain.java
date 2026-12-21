package dev.silverwall.nocubessky.planet;

/**
 * Deterministic, tileable height sampler for a square planet.
 *
 * <p>Every noise octave uses a wrapped lattice. Sampling at x=0 and x=size
 * (or z=0 and z=size) therefore produces the same terrain height.</p>
 */
public final class PeriodicPlanetTerrain {
    public static final int SEA_LEVEL = 60;
    public static final int BASE_HEIGHT = 64;
    public static final int MAX_RELATIVE_HEIGHT = 96;

    private static final int[] GRID_CELLS = {4, 8, 16, 32};
    private static final double[] AMPLITUDES = {18.0, 8.0, 3.0, 1.5};

    private PeriodicPlanetTerrain() {
    }

    public static int sampleHeight(double localX, double localZ, int size, long seed) {
        if (size <= 0) {
            throw new IllegalArgumentException("Planet size must be greater than zero.");
        }
        if (!Double.isFinite(localX) || !Double.isFinite(localZ)) {
            throw new IllegalArgumentException("Terrain coordinates must be finite.");
        }

        double height = BASE_HEIGHT;
        for (int octave = 0; octave < GRID_CELLS.length; octave++) {
            height += periodicValueNoise(
                    localX,
                    localZ,
                    size,
                    GRID_CELLS[octave],
                    seed + (octave * 0x9E3779B97F4A7C15L)
            ) * AMPLITUDES[octave];
        }
        return (int) Math.round(height);
    }

    private static double periodicValueNoise(
            double localX,
            double localZ,
            int size,
            int cells,
            long seed
    ) {
        double wrappedX = wrap(localX, size);
        double wrappedZ = wrap(localZ, size);
        double gridX = wrappedX / size * cells;
        double gridZ = wrappedZ / size * cells;

        int x0 = (int) Math.floor(gridX);
        int z0 = (int) Math.floor(gridZ);
        int x1 = (x0 + 1) % cells;
        int z1 = (z0 + 1) % cells;

        double fractionX = smoothStep(gridX - x0);
        double fractionZ = smoothStep(gridZ - z0);

        double north = lerp(
                latticeValue(seed, x0, z0),
                latticeValue(seed, x1, z0),
                fractionX
        );
        double south = lerp(
                latticeValue(seed, x0, z1),
                latticeValue(seed, x1, z1),
                fractionX
        );
        return lerp(north, south, fractionZ);
    }

    private static double latticeValue(long seed, int x, int z) {
        long value = seed ^ 0x9E3779B97F4A7C15L;
        value ^= (long) x * 0xC2B2AE3D27D4EB4FL;
        value = Long.rotateLeft(value, 27);
        value ^= (long) z * 0x165667B19E3779F9L;
        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        value ^= value >>> 31;

        long mantissa = (value >>> 11) & ((1L << 53) - 1);
        return (mantissa / (double) (1L << 53)) * 2.0 - 1.0;
    }

    private static double wrap(double coordinate, int size) {
        return coordinate - Math.floor(coordinate / size) * size;
    }

    private static double smoothStep(double value) {
        return value * value * (3.0 - (2.0 * value));
    }

    private static double lerp(double start, double end, double amount) {
        return start + (end - start) * amount;
    }
}
