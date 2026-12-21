package dev.silverwall.nocubessky.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SemanticVersionTest {
    @Test
    void parsesMajorMinorPatch() {
        assertEquals(new SemanticVersion(0, 1, 0), SemanticVersion.parse("0.1.0"));
        assertEquals("0.1.0", SemanticVersion.parse("0.1.0").toString());
    }

    @Test
    void rejectsMissingComponentsAndSuffixes() {
        assertThrows(IllegalArgumentException.class, () -> SemanticVersion.parse("0.1"));
        assertThrows(IllegalArgumentException.class, () -> SemanticVersion.parse("0.1.0-beta"));
        assertThrows(IllegalArgumentException.class, () -> SemanticVersion.parse("1.2.3+build.4"));
    }

    @Test
    void rejectsLeadingZeroes() {
        assertThrows(IllegalArgumentException.class, () -> SemanticVersion.parse("01.2.3"));
        assertThrows(IllegalArgumentException.class, () -> SemanticVersion.parse("1.02.3"));
    }

    @Test
    void comparesComponentsNumerically() {
        assertEquals(-1, new SemanticVersion(0, 9, 9).compareTo(new SemanticVersion(0, 10, 0)));
        assertEquals(1, new SemanticVersion(1, 0, 0).compareTo(new SemanticVersion(0, 99, 99)));
    }
}
