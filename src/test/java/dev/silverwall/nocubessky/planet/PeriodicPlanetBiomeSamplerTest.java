package dev.silverwall.nocubessky.planet;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PeriodicPlanetBiomeSamplerTest {
    private static final int SIZE = 256;
    private static final long SEED = 0x4E43535F504C414E45L;

    @Test
    void climateAndProfileRepeatAtOppositeEdges() {
        for (int position = 0; position <= SIZE; position += 5) {
            PeriodicPlanetBiomeSampler.Sample west = PeriodicPlanetBiomeSampler.sample(
                    0.0, position, SIZE, SEED
            );
            PeriodicPlanetBiomeSampler.Sample east = PeriodicPlanetBiomeSampler.sample(
                    SIZE, position, SIZE, SEED
            );
            assertEquals(west.profile(), east.profile());
            assertEquals(west.surfaceHeight(), east.surfaceHeight());
            assertEquals(west.temperature(), east.temperature(), 1.0E-9);
            assertEquals(west.moisture(), east.moisture(), 1.0E-9);

            PeriodicPlanetBiomeSampler.Sample north = PeriodicPlanetBiomeSampler.sample(
                    position, 0.0, SIZE, SEED
            );
            PeriodicPlanetBiomeSampler.Sample south = PeriodicPlanetBiomeSampler.sample(
                    position, SIZE, SIZE, SEED
            );
            assertEquals(north.profile(), south.profile());
            assertEquals(north.temperature(), south.temperature(), 1.0E-9);
            assertEquals(north.moisture(), south.moisture(), 1.0E-9);
        }
    }

    @Test
    void fixedSeedProducesSeveralDistinctPlanetProfiles() {
        Set<PlanetBiomeProfile> profiles = EnumSet.noneOf(PlanetBiomeProfile.class);
        for (int x = 0; x < SIZE; x += 4) {
            for (int z = 0; z < SIZE; z += 4) {
                profiles.add(PeriodicPlanetBiomeSampler.sample(
                        x + 0.5, z + 0.5, SIZE, SEED
                ).profile());
            }
        }
        assertTrue(profiles.size() >= 4, "A test planet should contain several terrain profiles.");
        assertTrue(profiles.contains(PlanetBiomeProfile.OCEAN));
        assertTrue(profiles.contains(PlanetBiomeProfile.GRASSLAND));
    }

    @Test
    void sameSeedIsDeterministicAndDifferentSeedCanChangeProfile() {
        PeriodicPlanetBiomeSampler.Sample first = PeriodicPlanetBiomeSampler.sample(
                78.5, 146.5, SIZE, SEED
        );
        assertEquals(first, PeriodicPlanetBiomeSampler.sample(78.5, 146.5, SIZE, SEED));
        assertNotEquals(
                PeriodicPlanetBiomeSampler.sample(78.5, 146.5, SIZE, SEED + 1),
                first
        );
    }

    @Test
    void climateValuesStayWithinNormalizedRange() {
        for (int x = 0; x < SIZE; x += 8) {
            for (int z = 0; z < SIZE; z += 8) {
                PeriodicPlanetBiomeSampler.Sample sample = PeriodicPlanetBiomeSampler.sample(
                        x + 0.5, z + 0.5, SIZE, SEED
                );
                assertTrue(sample.temperature() >= -1.0 && sample.temperature() <= 1.0);
                assertTrue(sample.moisture() >= -1.0 && sample.moisture() <= 1.0);
            }
        }
    }
}
