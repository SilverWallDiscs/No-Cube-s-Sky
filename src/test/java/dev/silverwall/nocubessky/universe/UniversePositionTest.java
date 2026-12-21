package dev.silverwall.nocubessky.universe;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UniversePositionTest {
    @Test
    void positionsAddSubtractAndMeasureDistanceInLightYears() {
        UniversePosition first = new UniversePosition(1.0, 2.0, 3.0);
        UniversePosition second = new UniversePosition(4.0, 6.0, 3.0);

        assertEquals(new UniversePosition(5.0, 8.0, 6.0), first.add(second));
        assertEquals(new UniversePosition(-3.0, -4.0, 0.0), first.subtract(second));
        assertEquals(5.0, first.distanceTo(second), 1.0e-12);
    }

    @Test
    void astronomicalUnitsConvertToLightYears() {
        UniversePosition oneAu = UniversePosition.fromAstronomicalUnits(1.0, 0.0, 0.0);
        assertEquals(1.0 / UniversePosition.ASTRONOMICAL_UNITS_PER_LIGHT_YEAR,
                oneAu.xLightYears(), 1.0e-15);
        assertEquals(0.0, oneAu.yLightYears());
        assertEquals(0.0, oneAu.zLightYears());
    }

    @Test
    void nonFiniteUniversePositionsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new UniversePosition(Double.NaN, 0.0, 0.0));
        assertThrows(IllegalArgumentException.class,
                () -> new UniversePosition(0.0, Double.POSITIVE_INFINITY, 0.0));
    }
}
