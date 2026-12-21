package dev.silverwall.nocubessky.coordinates;

/**
 * Logical address of a surface point inside a planet's sector/region grid.
 */
public record PlanetGridAddress(int sectorX, int sectorZ, int regionX, int regionZ) {
}
