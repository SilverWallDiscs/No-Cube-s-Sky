package dev.silverwall.nocubessky.planet;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SquarePlanetBoundsTest {
    private static final SquarePlanetBounds BOUNDS = new SquarePlanetBounds(-256.0, -256.0, 512);

    @Test
    void keepsPositionsInsideHalfOpenSquareUnchanged() {
        SquarePlanetBounds.WrappedPosition result = BOUNDS.wrap(-256.0, 255.999);
        assertEquals(-256.0, result.x(), 0.000001);
        assertEquals(255.999, result.z(), 0.000001);
        assertFalse(result.didWrap());
        assertTrue(BOUNDS.contains(result.x(), result.z()));
    }

    @Test
    void wrapsAllFourCardinalEdges() {
        assertEquals(-255.75, BOUNDS.wrap(256.25, 0.0).x(), 0.000001);
        assertEquals(255.75, BOUNDS.wrap(-256.25, 0.0).x(), 0.000001);
        assertEquals(255.75, BOUNDS.wrap(0.0, -256.25).z(), 0.000001);
        assertEquals(-255.75, BOUNDS.wrap(0.0, 256.25).z(), 0.000001);
    }

    @Test
    void wrapsBothAxesAtCorners() {
        SquarePlanetBounds.WrappedPosition result = BOUNDS.wrap(256.25, -256.25);
        assertEquals(-255.75, result.x(), 0.000001);
        assertEquals(255.75, result.z(), 0.000001);
        assertTrue(result.wrappedX());
        assertTrue(result.wrappedZ());
        assertTrue(BOUNDS.contains(result.x(), result.z()));
    }

    @Test
    void wrapsCoordinatesAcrossMultiplePlanetWidths() {
        SquarePlanetBounds.WrappedPosition result = BOUNDS.wrap(768.25, -768.25);
        assertEquals(-255.75, result.x(), 0.000001);
        assertEquals(255.75, result.z(), 0.000001);
        assertTrue(BOUNDS.contains(result.x(), result.z()));
    }

    @Test
    void rejectsInvalidBoundsAndNonFiniteCoordinates() {
        assertThrows(IllegalArgumentException.class, () -> new SquarePlanetBounds(0.0, 0.0, 0));
        assertThrows(IllegalArgumentException.class, () -> new SquarePlanetBounds(Double.NaN, 0.0, 512));
        assertThrows(IllegalArgumentException.class, () -> BOUNDS.wrap(Double.POSITIVE_INFINITY, 0.0));
    }
}
