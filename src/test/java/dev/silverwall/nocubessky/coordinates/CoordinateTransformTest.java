package dev.silverwall.nocubessky.coordinates;

import dev.silverwall.nocubessky.universe.UniversePosition;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CoordinateTransformTest {
    @Test
    void universeAndLocalPositionsRoundTripAcrossDifferentOrigins() {
        CoordinateTransform transform = new CoordinateTransform(
                new UniversePosition(12.5, -3.0, 8.0),
                new LocalSpacePosition(128.0, 64.0, -256.0),
                1_000_000_000_000.0
        );
        UniversePosition original = new UniversePosition(12.5000125, -3.000004, 7.99998);

        LocalSpacePosition local = transform.toLocal(original);
        UniversePosition restored = transform.toUniverse(local);

        assertEquals(original.xLightYears(), restored.xLightYears(), 1.0e-12);
        assertEquals(original.yLightYears(), restored.yLightYears(), 1.0e-12);
        assertEquals(original.zLightYears(), restored.zLightYears(), 1.0e-12);
    }

    @Test
    void oneAstronomicalUnitMapsToTheConfiguredLocalDistance() {
        CoordinateTransform transform = new CoordinateTransform(
                UniversePosition.ORIGIN,
                LocalSpacePosition.ZERO,
                CoordinateTransform.DEFAULT_BLOCKS_PER_LIGHT_YEAR
        );
        UniversePosition oneAu = UniversePosition.fromAstronomicalUnits(1.0, 0.0, 0.0);

        LocalSpacePosition local = transform.toLocal(oneAu);
        assertEquals(
                CoordinateTransform.DEFAULT_BLOCKS_PER_LIGHT_YEAR
                        / UniversePosition.ASTRONOMICAL_UNITS_PER_LIGHT_YEAR,
                local.x(),
                1.0e-6
        );
        assertEquals(0.0, local.y());
        assertEquals(0.0, local.z());
    }

    @Test
    void transformRejectsInvalidScale() {
        assertThrows(IllegalArgumentException.class, () -> new CoordinateTransform(
                UniversePosition.ORIGIN, LocalSpacePosition.ZERO, 0.0
        ));
        assertThrows(IllegalArgumentException.class, () -> new CoordinateTransform(
                UniversePosition.ORIGIN, LocalSpacePosition.ZERO, Double.NaN
        ));
    }
}
