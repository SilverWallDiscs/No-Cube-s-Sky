package dev.silverwall.nocubessky.coordinates;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlanetCoordinateMapperTest {
    @Test
    void negativeAndPositiveMinecraftCoordinatesWrapIntoTheSquarePlanet() {
        PlanetLocalPosition negative = PlanetCoordinateMapper.fromMinecraftBlock(-1, 70, -257, 256);
        PlanetLocalPosition positive = PlanetCoordinateMapper.fromMinecraftBlock(257, 70, 511, 256);

        assertEquals(255, negative.x());
        assertEquals(255, negative.z());
        assertEquals(1, positive.x());
        assertEquals(255, positive.z());
        assertEquals(70, negative.y());
    }

    @Test
    void periodicCopiesMapBackToTheClosestMinecraftPosition() {
        PlanetLocalPosition local = new PlanetLocalPosition(3, 72, 250, 256);

        assertEquals(
                new MinecraftBlockPosition(259, 72, 250),
                PlanetCoordinateMapper.toNearestMinecraftBlock(local, 260, 72, 252)
        );
        assertEquals(
                new MinecraftBlockPosition(-253, 72, -262),
                PlanetCoordinateMapper.toNearestMinecraftBlock(local, -250, 72, -260)
        );
    }

    @Test
    void surfacePointsResolveToSectorAndRegionAddresses() {
        PlanetLocalPosition local = new PlanetLocalPosition(130, 80, 195, 512);
        PlanetGridAddress address = PlanetCoordinateMapper.addressOf(local);

        assertEquals(0, address.sectorX());
        assertEquals(0, address.sectorZ());
        assertEquals(2, address.regionX());
        assertEquals(3, address.regionZ());

        PlanetLocalPosition nextSector = new PlanetLocalPosition(260, 80, 5, 512);
        PlanetGridAddress nextAddress = PlanetCoordinateMapper.addressOf(nextSector);
        assertEquals(1, nextAddress.sectorX());
        assertEquals(0, nextAddress.regionX());
    }

    @Test
    void coordinateTypesRejectInvalidPlanetBoundsAndPeriods() {
        assertThrows(IllegalArgumentException.class, () -> new PlanetLocalPosition(256, 70, 0, 256));
        assertThrows(IllegalArgumentException.class, () -> new PlanetLocalPosition(0, 70, 0, 255));
        assertThrows(IllegalArgumentException.class,
                () -> PlanetCoordinateMapper.fromMinecraftBlock(0, 70, 0, 48));
    }
}
