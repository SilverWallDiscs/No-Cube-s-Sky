package dev.silverwall.nocubessky.planet;

/**
 * Tileable temperature/moisture fields and deterministic surface-profile selection.
 *
 * <p>This is a planet terrain profile system, not yet a registered Minecraft
 * BiomeSource. Both climate fields use wrapped lattices so their values repeat
 * exactly at opposite edges of a square planet.</p>
 */
public final class PeriodicPlanetBiomeSampler {
    private static final long TEMPERATURE_SALT = 0x54454D5045524154L;
    private static final long TEMPERATURE_DETAIL_SALT = 0x54454D505345434FL;
    private static final long MOISTURE_SALT = 0x4D4F495354555245L;
    private static final long MOISTURE_DETAIL_SALT = 0x4D4F495354534543L;

    private PeriodicPlanetBiomeSampler() {
    }

    public static Sample sample(double localX, double localZ, int size, long seed) {
        if (size <= 0) {
            throw new IllegalArgumentException("Planet size must be greater than zero.");
        }
        if (!Double.isFinite(localX) || !Double.isFinite(localZ)) {
            throw new IllegalArgumentException("Climate coordinates must be finite.");
        }

        int surfaceHeight = PeriodicPlanetTerrain.sampleHeight(localX, localZ, size, seed);
        double temperature = 0.65 * PeriodicPlanetTerrain.samplePeriodicNoise(
                localX, localZ, size, 5, seed ^ TEMPERATURE_SALT
        ) + 0.35 * PeriodicPlanetTerrain.samplePeriodicNoise(
                localX, localZ, size, 11, seed ^ TEMPERATURE_DETAIL_SALT
        );
        double moisture = 0.65 * PeriodicPlanetTerrain.samplePeriodicNoise(
                localX, localZ, size, 7, seed ^ MOISTURE_SALT
        ) + 0.35 * PeriodicPlanetTerrain.samplePeriodicNoise(
                localX, localZ, size, 13, seed ^ MOISTURE_DETAIL_SALT
        );

        PlanetBiomeProfile profile = classify(surfaceHeight, temperature, moisture);
        return new Sample(profile, surfaceHeight, temperature, moisture);
    }

    static PlanetBiomeProfile classify(int surfaceHeight, double temperature, double moisture) {
        if (surfaceHeight < PeriodicPlanetTerrain.SEA_LEVEL) {
            return PlanetBiomeProfile.OCEAN;
        }
        if (surfaceHeight >= 82) {
            return PlanetBiomeProfile.HIGHLANDS;
        }
        if (temperature < -0.18) {
            return PlanetBiomeProfile.TUNDRA;
        }
        if (temperature > 0.22 && moisture < 0.08) {
            return PlanetBiomeProfile.DESERT;
        }
        if (moisture > 0.38) {
            return PlanetBiomeProfile.WETLAND;
        }
        return PlanetBiomeProfile.GRASSLAND;
    }

    public record Sample(
            PlanetBiomeProfile profile,
            int surfaceHeight,
            double temperature,
            double moisture
    ) {
    }
}
