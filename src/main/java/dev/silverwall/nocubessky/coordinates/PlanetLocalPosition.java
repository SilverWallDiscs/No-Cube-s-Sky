package dev.silverwall.nocubessky.coordinates;

/**
 * Canonical coordinates on a flat square planet.
 *
 * <p>X/Z are wrapped into [0, planetSize); Y remains the Minecraft vertical block
 * coordinate because planet surfaces are flat and use ordinary vertical gravity.</p>
 */
public record PlanetLocalPosition(int x, int y, int z, int planetSize) {
    public PlanetLocalPosition {
        if (planetSize < 64 || planetSize > 4096 || planetSize % 16 != 0) {
            throw new IllegalArgumentException("Planet size must be a multiple of 16 between 64 and 4096.");
        }
        if (x < 0 || x >= planetSize || z < 0 || z >= planetSize) {
            throw new IllegalArgumentException("Planet-local X/Z coordinates must be wrapped into the planet bounds.");
        }
    }
}
