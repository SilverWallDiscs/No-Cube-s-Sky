package dev.silverwall.nocubessky.storage;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable persistent inventory of logical chunks materialized for a universe.
 *
 * <p>The manifest records identity only. It does not contain chunk payloads or
 * temporary Minecraft slots; those must be managed by separate storage and
 * runtime mapping layers.</p>
 */
public record PlanetChunkManifest(UUID universeId, Set<PlanetChunkAddress> chunks, long revision) {
    public PlanetChunkManifest {
        Objects.requireNonNull(universeId, "universeId");
        Objects.requireNonNull(chunks, "chunks");
        if (revision < 0L) {
            throw new IllegalArgumentException("Manifest revision must not be negative.");
        }
        Set<PlanetChunkAddress> copy = new HashSet<>();
        for (PlanetChunkAddress address : chunks) {
            Objects.requireNonNull(address, "chunk address");
            if (!universeId.equals(address.universeId())) {
                throw new IllegalArgumentException("Chunk address belongs to a different universe.");
            }
            copy.add(address);
        }
        chunks = Set.copyOf(copy);
    }

    public static PlanetChunkManifest empty(UUID universeId) {
        return new PlanetChunkManifest(universeId, Set.of(), 0L);
    }

    public boolean contains(UUID planetId, int chunkX, int chunkZ) {
        return chunks.contains(new PlanetChunkAddress(universeId, planetId, chunkX, chunkZ));
    }

    public long countForPlanet(UUID planetId) {
        Objects.requireNonNull(planetId, "planetId");
        return chunks.stream().filter(address -> address.planetId().equals(planetId)).count();
    }

    public PlanetChunkManifest register(UUID planetId, int chunkX, int chunkZ) {
        PlanetChunkAddress address = new PlanetChunkAddress(universeId, planetId, chunkX, chunkZ);
        if (chunks.contains(address)) {
            return this;
        }
        Set<PlanetChunkAddress> updated = new HashSet<>(chunks);
        updated.add(address);
        return new PlanetChunkManifest(universeId, updated, Math.incrementExact(revision));
    }

    public PlanetChunkManifest unregister(UUID planetId, int chunkX, int chunkZ) {
        PlanetChunkAddress address = new PlanetChunkAddress(universeId, planetId, chunkX, chunkZ);
        if (!chunks.contains(address)) {
            return this;
        }
        Set<PlanetChunkAddress> updated = new HashSet<>(chunks);
        updated.remove(address);
        return new PlanetChunkManifest(universeId, updated, Math.incrementExact(revision));
    }
}
