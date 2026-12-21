package dev.silverwall.nocubessky.planet;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PeriodicPlanetTerrainTest {
    private static final int SIZE = 256;
    private static final long SEED = 0x4E43535F504C414EL;

    @Test
    void heightRepeatsAtOppositeXAndZBoundaries() {
        for (int position = 0; position <= SIZE; position += 7) {
            assertEquals(
                    PeriodicPlanetTerrain.sampleHeight(0.0, position, SIZE, SEED),
                    PeriodicPlanetTerrain.sampleHeight(SIZE, position, SIZE, SEED)
            );
            assertEquals(
                    PeriodicPlanetTerrain.sampleHeight(position, 0.0, SIZE, SEED),
                    PeriodicPlanetTerrain.sampleHeight(position, SIZE, SIZE, SEED)
            );
        }
    }

    @Test
    void firstAndLastBlockColumnsHaveMatchingSeamHeights() {
        for (int position = 0; position < SIZE; position++) {
            int west = PeriodicPlanetTerrain.sampleHeight(0.5, position + 0.5, SIZE, SEED);
            int east = PeriodicPlanetTerrain.sampleHeight(SIZE - 0.5, position + 0.5, SIZE, SEED);
            int north = PeriodicPlanetTerrain.sampleHeight(position + 0.5, 0.5, SIZE, SEED);
            int south = PeriodicPlanetTerrain.sampleHeight(position + 0.5, SIZE - 0.5, SIZE, SEED);

            assertTrue(Math.abs(west - east) <= 2, "X seam height mismatch at " + position);
            assertTrue(Math.abs(north - south) <= 2, "Z seam height mismatch at " + position);
        }
    }

    @Test
    void samplerRepeatsAcrossMultiplePlanetWidths() {
        for (int position = -512; position <= 512; position += 13) {
            assertEquals(
                    PeriodicPlanetTerrain.sampleHeight(position, position * 0.37, SIZE, SEED),
                    PeriodicPlanetTerrain.sampleHeight(position + SIZE, position * 0.37, SIZE, SEED)
            );
        }
    }

    @Test
    void sameSeedIsDeterministicAndDifferentSeedChangesTerrain() {
        int first = PeriodicPlanetTerrain.sampleHeight(48.5, 92.5, SIZE, SEED);
        assertEquals(first, PeriodicPlanetTerrain.sampleHeight(48.5, 92.5, SIZE, SEED));
        assertNotEquals(first, PeriodicPlanetTerrain.sampleHeight(48.5, 92.5, SIZE, SEED + 1));
    }

    @Test
    void terrainHeightsStayInsideExpectedRange() {
        for (int x = 0; x < SIZE; x += 4) {
            for (int z = 0; z < SIZE; z += 4) {
                int height = PeriodicPlanetTerrain.sampleHeight(x + 0.5, z + 0.5, SIZE, SEED);
                assertTrue(height >= 30 && height <= PeriodicPlanetTerrain.MAX_RELATIVE_HEIGHT);
            }
        }
    }
}
