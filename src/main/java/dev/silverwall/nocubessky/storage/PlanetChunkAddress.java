package dev.silverwall.nocubessky.storage;

import java.util.Objects;
import java.util.UUID;

/**
 * Stable logical identity of a chunk, independent of its current Minecraft
 * coordinates. Both universe and planet identity are required to prevent
 * collisions when local chunk coordinates are reused.
 */
public record PlanetChunkAddress(UUID universeId, UUID planetId, int chunkX, int chunkZ) {
    public PlanetChunkAddress {
        Objects.requireNonNull(universeId, "universeId");
        Objects.requireNonNull(planetId, "planetId");
    }
}
