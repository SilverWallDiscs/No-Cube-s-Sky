package dev.silverwall.nocubessky.coordinates;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LocalSpacePositionTest {
    @Test
    void localPositionsSupportContinuousVectorOperations() {
        LocalSpacePosition first = new LocalSpacePosition(1.5, -2.0, 4.25);
        LocalSpacePosition second = new LocalSpacePosition(2.5, 3.0, -0.25);

        assertEquals(new LocalSpacePosition(4.0, 1.0, 4.0), first.add(second));
        assertEquals(new LocalSpacePosition(-1.0, -5.0, 4.5), first.subtract(second));
        assertEquals(new LocalSpacePosition(3.0, -4.0, 8.5), first.multiply(2.0));
        assertEquals(Math.sqrt(24.3125), first.length(), 1.0e-12);
    }

    @Test
    void localCoordinatesRejectNonFiniteValues() {
        assertThrows(IllegalArgumentException.class,
                () -> new LocalSpacePosition(Double.NaN, 0.0, 0.0));
        assertThrows(IllegalArgumentException.class,
                () -> new LocalSpacePosition(0.0, Double.POSITIVE_INFINITY, 0.0));
        assertThrows(IllegalArgumentException.class,
                () -> LocalSpacePosition.ZERO.multiply(Double.NaN));
    }
}
