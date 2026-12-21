package dev.silverwall.nocubessky.universe;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExplorationProgressTest {
    @Test
    void firstContactAndRegionVisitAreRecordedWithTheirOriginalTimestamps() {
        UUID player = UUID.randomUUID();
        UUID universe = UUID.randomUUID();
        UUID planet = UUID.randomUUID();
        UUID region = UUID.randomUUID();

        ExplorationProgress empty = ExplorationProgress.empty(player, universe);
        ExplorationProgress discovered = empty.discoverBody(planet, 1_000L);
        ExplorationProgress explored = discovered.exploreRegion(region, 2_000L);

        assertTrue(explored.hasDiscoveredBody(planet));
        assertTrue(explored.hasExploredRegion(region));
        assertEquals(1_000L, explored.discoveredBodies().get(planet));
        assertEquals(2_000L, explored.exploredRegions().get(region));
        assertEquals(1, explored.discoveredBodies().size());
        assertEquals(1, explored.exploredRegions().size());
    }

    @Test
    void revisitingDoesNotReplaceTheFirstDiscoveryTimestampOrCreateDuplicates() {
        UUID player = UUID.randomUUID();
        UUID universe = UUID.randomUUID();
        UUID planet = UUID.randomUUID();
        UUID region = UUID.randomUUID();

        ExplorationProgress first = ExplorationProgress.empty(player, universe)
                .discoverBody(planet, 100L)
                .exploreRegion(region, 200L);

        assertSame(first, first.discoverBody(planet, 900L));
        assertSame(first, first.exploreRegion(region, 1_000L));
        assertEquals(100L, first.discoveredBodies().get(planet));
        assertEquals(200L, first.exploredRegions().get(region));
    }

    @Test
    void playerAndUniverseIdentifiersRemainPartOfTheProgressIdentity() {
        UUID firstPlayer = UUID.randomUUID();
        UUID secondPlayer = UUID.randomUUID();
        UUID firstUniverse = UUID.randomUUID();
        UUID secondUniverse = UUID.randomUUID();

        ExplorationProgress first = ExplorationProgress.empty(firstPlayer, firstUniverse);
        ExplorationProgress second = ExplorationProgress.empty(secondPlayer, firstUniverse);
        ExplorationProgress otherUniverse = ExplorationProgress.empty(firstPlayer, secondUniverse);

        assertFalse(first.equals(second));
        assertFalse(first.equals(otherUniverse));
        assertTrue(first.discoveredBodies().isEmpty());
        assertTrue(second.exploredRegions().isEmpty());
    }

    @Test
    void timestampsMustBeNonNegativeAndCollectionsAreImmutable() {
        UUID player = UUID.randomUUID();
        UUID universe = UUID.randomUUID();
        UUID planet = UUID.randomUUID();
        ExplorationProgress empty = ExplorationProgress.empty(player, universe);

        assertThrows(IllegalArgumentException.class, () -> empty.discoverBody(planet, -1L));
        ExplorationProgress discovered = empty.discoverBody(planet, 10L);
        assertThrows(UnsupportedOperationException.class, () -> discovered.discoveredBodies().clear());
        assertThrows(UnsupportedOperationException.class, () -> discovered.exploredRegions().clear());
    }
}
