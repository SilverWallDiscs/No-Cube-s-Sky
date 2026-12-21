package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkMappingIndexTest {
    private static final UUID UNIVERSE = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID PLANET_A = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID PLANET_B = UUID.fromString("30000000-0000-0000-0000-000000000001");

    @Test
    void stableIdentityIncludesUniversePlanetAndLogicalChunkCoordinates() {
        PlanetChunkAddress first = new PlanetChunkAddress(UNIVERSE, PLANET_A, 4, -2);
        PlanetChunkAddress otherPlanet = new PlanetChunkAddress(UNIVERSE, PLANET_B, 4, -2);
        PlanetChunkAddress otherUniverse = new PlanetChunkAddress(UUID.randomUUID(), PLANET_A, 4, -2);

        assertNotEquals(first, otherPlanet);
        assertNotEquals(first, otherUniverse);
    }

    @Test
    void bindingIsBijectiveAndIdempotent() {
        PlanetChunkMappingIndex index = new PlanetChunkMappingIndex();
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET_A, 0, 0);
        PlanetChunkSlot slot = new PlanetChunkSlot(12, -8);

        index.bind(address, slot);
        long revision = index.revision();
        index.bind(address, slot);

        assertEquals(1, index.size());
        assertEquals(revision, index.revision());
        assertEquals(slot, index.slotOf(address));
        assertEquals(address, index.addressAt(slot));
        assertThrows(IllegalStateException.class,
                () -> index.bind(new PlanetChunkAddress(UNIVERSE, PLANET_B, 0, 0), slot));
        assertThrows(IllegalStateException.class,
                () -> index.bind(address, new PlanetChunkSlot(13, -8)));
    }

    @Test
    void staleUnloadCannotReleaseAReassignedSlot() {
        PlanetChunkMappingIndex index = new PlanetChunkMappingIndex();
        PlanetChunkAddress oldAddress = new PlanetChunkAddress(UNIVERSE, PLANET_A, 0, 0);
        PlanetChunkAddress newAddress = new PlanetChunkAddress(UNIVERSE, PLANET_B, 0, 0);
        PlanetChunkSlot slot = new PlanetChunkSlot(0, 0);

        index.bind(oldAddress, slot);
        assertTrue(index.unbind(oldAddress, slot));
        index.bind(newAddress, slot);

        assertFalse(index.unbind(oldAddress, slot));
        assertEquals(newAddress, index.addressAt(slot));
    }

    @Test
    void replaceAllValidatesBeforeChangingTheActiveMapping() {
        PlanetChunkMappingIndex index = new PlanetChunkMappingIndex();
        PlanetChunkAddress existing = new PlanetChunkAddress(UNIVERSE, PLANET_A, 0, 0);
        PlanetChunkSlot existingSlot = new PlanetChunkSlot(0, 0);
        index.bind(existing, existingSlot);
        long revision = index.revision();

        Map<PlanetChunkAddress, PlanetChunkSlot> collision = new LinkedHashMap<>();
        collision.put(new PlanetChunkAddress(UNIVERSE, PLANET_A, 1, 0), new PlanetChunkSlot(5, 5));
        collision.put(new PlanetChunkAddress(UNIVERSE, PLANET_B, 1, 0), new PlanetChunkSlot(5, 5));

        assertThrows(IllegalArgumentException.class, () -> index.replaceAll(collision));
        assertEquals(revision, index.revision());
        assertEquals(existingSlot, index.slotOf(existing));
        assertEquals(1, index.size());
    }

    @Test
    void completeReplacementIsAtomicAndSnapshotIsImmutable() {
        PlanetChunkMappingIndex index = new PlanetChunkMappingIndex();
        PlanetChunkAddress a = new PlanetChunkAddress(UNIVERSE, PLANET_A, 0, 0);
        PlanetChunkAddress b = new PlanetChunkAddress(UNIVERSE, PLANET_B, 0, 0);
        Map<PlanetChunkAddress, PlanetChunkSlot> mapping = Map.of(
                a, new PlanetChunkSlot(-2, 4),
                b, new PlanetChunkSlot(2, 4)
        );

        index.replaceAll(mapping);

        assertEquals(1L, index.revision());
        assertEquals(mapping, index.snapshot());
        assertThrows(UnsupportedOperationException.class,
                () -> index.snapshot().put(a, new PlanetChunkSlot(99, 99)));
        assertEquals(a, index.addressAt(new PlanetChunkSlot(-2, 4)));
        assertEquals(b, index.addressAt(new PlanetChunkSlot(2, 4)));
    }

    @Test
    void unbindAndNoOpReplacementDoNotCreateSpuriousRevisions() {
        PlanetChunkMappingIndex index = new PlanetChunkMappingIndex();
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET_A, 0, 0);
        PlanetChunkSlot slot = new PlanetChunkSlot(1, 1);
        index.bind(address, slot);
        long revision = index.revision();

        assertFalse(index.unbind(address, new PlanetChunkSlot(2, 2)));
        index.replaceAll(Map.of(address, slot));
        assertEquals(revision, index.revision());
        assertTrue(index.unbind(address, slot));
        assertEquals(revision + 1, index.revision());
        assertEquals(0, index.size());
    }
}
