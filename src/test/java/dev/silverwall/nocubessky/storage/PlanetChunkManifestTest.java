package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkManifestTest {
    private static final UUID UNIVERSE = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID PLANET_A = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID PLANET_B = UUID.fromString("30000000-0000-0000-0000-000000000001");

    @Test
    void emptyManifestStartsAtRevisionZero() {
        PlanetChunkManifest manifest = PlanetChunkManifest.empty(UNIVERSE);

        assertEquals(0L, manifest.revision());
        assertTrue(manifest.chunks().isEmpty());
        assertEquals(0L, manifest.countForPlanet(PLANET_A));
    }

    @Test
    void registerIsImmutableAndIdempotent() {
        PlanetChunkManifest empty = PlanetChunkManifest.empty(UNIVERSE);
        PlanetChunkManifest registered = empty.register(PLANET_A, -3, 7);
        PlanetChunkManifest repeated = registered.register(PLANET_A, -3, 7);

        assertTrue(empty.chunks().isEmpty());
        assertEquals(1, registered.chunks().size());
        assertEquals(1L, registered.revision());
        assertSame(registered, repeated);
        assertTrue(registered.contains(PLANET_A, -3, 7));
    }

    @Test
    void sameChunkCoordinatesRemainIsolatedBetweenPlanets() {
        PlanetChunkManifest manifest = PlanetChunkManifest.empty(UNIVERSE)
                .register(PLANET_A, 4, -5)
                .register(PLANET_B, 4, -5);

        assertEquals(2, manifest.chunks().size());
        assertEquals(1L, manifest.countForPlanet(PLANET_A));
        assertEquals(1L, manifest.countForPlanet(PLANET_B));
    }

    @Test
    void unregisterOnlyChangesAnExistingEntry() {
        PlanetChunkManifest manifest = PlanetChunkManifest.empty(UNIVERSE)
                .register(PLANET_A, 1, 2);
        PlanetChunkManifest removed = manifest.unregister(PLANET_A, 1, 2);
        PlanetChunkManifest noOp = removed.unregister(PLANET_A, 1, 2);

        assertEquals(0, removed.chunks().size());
        assertEquals(2L, removed.revision());
        assertSame(removed, noOp);
    }

    @Test
    void addressesFromAnotherUniverseAreRejected() {
        PlanetChunkAddress foreign = new PlanetChunkAddress(UUID.randomUUID(), PLANET_A, 0, 0);
        assertThrows(IllegalArgumentException.class,
                () -> new PlanetChunkManifest(UNIVERSE, Set.of(foreign), 0L));
    }

    @Test
    void manifestCopiesAndExposesAnImmutableSet() {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET_A, 0, 0);
        PlanetChunkManifest manifest = new PlanetChunkManifest(UNIVERSE, Set.of(address), 3L);

        assertEquals(Set.of(address), manifest.chunks());
        assertThrows(UnsupportedOperationException.class,
                () -> manifest.chunks().add(new PlanetChunkAddress(UNIVERSE, PLANET_B, 1, 1)));
    }

    @Test
    void revisionsCannotBeNegative() {
        assertThrows(IllegalArgumentException.class,
                () -> new PlanetChunkManifest(UNIVERSE, Set.of(), -1L));
    }
}
