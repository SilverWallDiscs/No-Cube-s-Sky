package dev.silverwall.nocubessky.universe;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable exploration journal for one player in one universe.
 *
 * <p>Discovery timestamps are first-seen timestamps. Revisiting an object does
 * not replace the original value, making progress stable across repeated ticks.</p>
 */
public record ExplorationProgress(
        UUID playerId,
        UUID universeId,
        Map<UUID, Long> discoveredBodies,
        Map<UUID, Long> exploredRegions
) {
    public ExplorationProgress {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(universeId, "universeId");
        discoveredBodies = immutableTimestamps(discoveredBodies, "discoveredBodies");
        exploredRegions = immutableTimestamps(exploredRegions, "exploredRegions");
    }

    public static ExplorationProgress empty(UUID playerId, UUID universeId) {
        return new ExplorationProgress(playerId, universeId, Map.of(), Map.of());
    }

    public boolean hasDiscoveredBody(UUID bodyId) {
        return discoveredBodies.containsKey(Objects.requireNonNull(bodyId, "bodyId"));
    }

    public boolean hasExploredRegion(UUID regionId) {
        return exploredRegions.containsKey(Objects.requireNonNull(regionId, "regionId"));
    }

    public ExplorationProgress discoverBody(UUID bodyId, long firstDiscoveredAtMillis) {
        Objects.requireNonNull(bodyId, "bodyId");
        validateTimestamp(firstDiscoveredAtMillis);
        if (discoveredBodies.containsKey(bodyId)) {
            return this;
        }
        Map<UUID, Long> updated = new HashMap<>(discoveredBodies);
        updated.put(bodyId, firstDiscoveredAtMillis);
        return new ExplorationProgress(playerId, universeId, updated, exploredRegions);
    }

    public ExplorationProgress exploreRegion(UUID regionId, long firstExploredAtMillis) {
        Objects.requireNonNull(regionId, "regionId");
        validateTimestamp(firstExploredAtMillis);
        if (exploredRegions.containsKey(regionId)) {
            return this;
        }
        Map<UUID, Long> updated = new HashMap<>(exploredRegions);
        updated.put(regionId, firstExploredAtMillis);
        return new ExplorationProgress(playerId, universeId, discoveredBodies, updated);
    }

    private static Map<UUID, Long> immutableTimestamps(Map<UUID, Long> source, String field) {
        Objects.requireNonNull(source, field);
        Map<UUID, Long> copy = new HashMap<>();
        source.forEach((id, timestamp) -> {
            Objects.requireNonNull(id, field + " key");
            Objects.requireNonNull(timestamp, field + " timestamp");
            validateTimestamp(timestamp);
            copy.put(id, timestamp);
        });
        return Map.copyOf(copy);
    }

    private static void validateTimestamp(long timestamp) {
        if (timestamp < 0L) {
            throw new IllegalArgumentException("Discovery timestamps must not be negative.");
        }
    }
}
