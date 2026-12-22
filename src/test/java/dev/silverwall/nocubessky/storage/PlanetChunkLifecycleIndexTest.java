package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkLifecycleIndexTest {
    private static final UUID UNIVERSE =
            UUID.fromString("80000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("90000000-0000-0000-0000-000000000001");

    @Test
    void loadAndUnloadEventsTrackTheActiveLogicalChunkSlot() {
        PlanetChunkLifecycleIndex lifecycle = new PlanetChunkLifecycleIndex(UNIVERSE, PLANET);

        assertTrue(lifecycle.onChunkLoaded(-4, 7, -4, 7));
        assertEquals(1, lifecycle.activeChunkCount());
        assertEquals(1L, lifecycle.revision());
        assertEquals(new PlanetChunkSlot(-4, 7),
                lifecycle.snapshot().get(new PlanetChunkAddress(UNIVERSE, PLANET, -4, 7)));

        assertTrue(lifecycle.onChunkUnloaded(-4, 7, -4, 7));
        assertEquals(0, lifecycle.activeChunkCount());
        assertEquals(2L, lifecycle.revision());
    }

    @Test
    void repeatedLoadAndUnloadCallbacksAreIdempotent() {
        PlanetChunkLifecycleIndex lifecycle = new PlanetChunkLifecycleIndex(UNIVERSE, PLANET);

        assertTrue(lifecycle.onChunkLoaded(3, 5, 3, 5));
        long loadedRevision = lifecycle.revision();
        assertFalse(lifecycle.onChunkLoaded(3, 5, 3, 5));
        assertEquals(loadedRevision, lifecycle.revision());

        assertTrue(lifecycle.onChunkUnloaded(3, 5, 3, 5));
        long unloadedRevision = lifecycle.revision();
        assertFalse(lifecycle.onChunkUnloaded(3, 5, 3, 5));
        assertEquals(unloadedRevision, lifecycle.revision());
    }

    @Test
    void staleUnloadDoesNotReleaseAReusedMinecraftSlot() {
        PlanetChunkLifecycleIndex lifecycle = new PlanetChunkLifecycleIndex(UNIVERSE, PLANET);
        lifecycle.onChunkLoaded(0, 0, 10, 10);
        assertTrue(lifecycle.onChunkUnloaded(0, 0, 10, 10));
        lifecycle.onChunkLoaded(1, 0, 10, 10);
        long revision = lifecycle.revision();

        assertFalse(lifecycle.onChunkUnloaded(0, 0, 10, 10));
        assertEquals(revision, lifecycle.revision());
        assertEquals(1, lifecycle.activeChunkCount());
        assertEquals(new PlanetChunkSlot(10, 10),
                lifecycle.snapshot().get(new PlanetChunkAddress(UNIVERSE, PLANET, 1, 0)));
    }

    @Test
    void slotCollisionIsRejectedWithoutChangingExistingMappings() {
        PlanetChunkLifecycleIndex lifecycle = new PlanetChunkLifecycleIndex(UNIVERSE, PLANET);
        lifecycle.onChunkLoaded(0, 0, 0, 0);
        long revision = lifecycle.revision();

        assertThrows(IllegalStateException.class, () -> lifecycle.onChunkLoaded(1, 0, 0, 0));
        assertEquals(1, lifecycle.activeChunkCount());
        assertEquals(revision, lifecycle.revision());
        assertEquals(Map.of(
                new PlanetChunkAddress(UNIVERSE, PLANET, 0, 0),
                new PlanetChunkSlot(0, 0)
        ), lifecycle.snapshot());
    }

    @Test
    void snapshotIsImmutableAndCarriesStableUniverseAndPlanetIdentity() {
        PlanetChunkLifecycleIndex lifecycle = new PlanetChunkLifecycleIndex(UNIVERSE, PLANET);
        lifecycle.onChunkLoaded(2, -3, 2, -3);

        assertEquals(UNIVERSE, lifecycle.universeId());
        assertEquals(PLANET, lifecycle.planetId());
        assertThrows(UnsupportedOperationException.class, () -> lifecycle.snapshot().clear());
    }
}
