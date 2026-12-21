package dev.silverwall.nocubessky.universe;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UniverseTest {
    @Test
    void prototypeUniverseIsDeterministicForTheSameWorldSeed() {
        Universe first = Universe.createPrototype(123456789L);
        Universe second = Universe.createPrototype(123456789L);

        assertEquals(first, second);
        assertEquals(first.primaryGalaxy().id(), second.primaryGalaxy().id());
        assertEquals(first.primarySystem().id(), second.primarySystem().id());
        assertEquals(first.primaryPlanet().seed(), second.primaryPlanet().seed());
    }

    @Test
    void differentWorldSeedsProduceDifferentUniverseAndPlanetIdentities() {
        Universe first = Universe.createPrototype(123456789L);
        Universe second = Universe.createPrototype(987654321L);

        assertNotEquals(first.id(), second.id());
        assertNotEquals(first.primaryPlanet().id(), second.primaryPlanet().id());
        assertNotEquals(first.primaryPlanet().seed(), second.primaryPlanet().seed());
    }

    @Test
    void explicitWorldgenSeedIsThePersistentPrimaryPlanetSeed() {
        long worldSeed = 123456789L;
        long configuredWorldgenSeed = 0x4E43535F504C414EL;

        Universe universe = Universe.createPrototype(worldSeed, configuredWorldgenSeed);

        assertEquals(configuredWorldgenSeed, universe.primaryPlanet().seed());
        assertEquals(Universe.deriveSeed(worldSeed, "universe"), universe.seed());
        assertEquals(Universe.stableId(worldSeed, "universe"), universe.id());
    }

    @Test
    void rebindingPlanetSeedPreservesStableIdentityAndUniverseSeed() {
        Universe original = Universe.createPrototype(123456789L);
        long configuredWorldgenSeed = 987654321L;

        Universe rebound = original.withPrimaryPlanetSeed(configuredWorldgenSeed);

        assertEquals(original.id(), rebound.id());
        assertEquals(original.seed(), rebound.seed());
        assertEquals(original.primaryPlanet().id(), rebound.primaryPlanet().id());
        assertEquals(configuredWorldgenSeed, rebound.primaryPlanet().seed());
        assertEquals(Universe.CURRENT_SCHEMA_VERSION, rebound.schemaVersion());
        assertNotEquals(original.primaryPlanet().seed(), rebound.primaryPlanet().seed());
    }

    @Test
    void primaryPlanetAndMoonResolveIntoLightYearCoordinates() {
        Universe universe = Universe.createPrototype(42L);
        UniversePosition planetPosition = universe.primaryPlanetUniversePosition();
        UniversePosition moonPosition = universe.primaryMoonUniversePosition();

        assertTrue(planetPosition.xLightYears() > 0.0);
        assertTrue(moonPosition.distanceTo(planetPosition) > 0.0);
        assertTrue(moonPosition.distanceTo(planetPosition) < 0.001);
    }

    @Test
    void galaxyAndSystemOffsetsComposeWithoutMinecraftBlockCoordinates() {
        Universe prototype = Universe.createPrototype(42L);
        Universe.StarSystem originalSystem = prototype.primarySystem();
        Universe.Galaxy originalGalaxy = prototype.primaryGalaxy();
        UniversePosition galaxyOffset = new UniversePosition(12.5, -2.0, 4.0);
        UniversePosition systemOffset = new UniversePosition(0.25, 0.5, -0.75);

        Universe.StarSystem placedSystem = new Universe.StarSystem(
                originalSystem.id(),
                originalSystem.name(),
                systemOffset,
                originalSystem.primaryStar(),
                originalSystem.planets()
        );
        Universe.Galaxy placedGalaxy = new Universe.Galaxy(
                originalGalaxy.id(),
                originalGalaxy.name(),
                galaxyOffset,
                java.util.List.of(placedSystem)
        );
        Universe placed = new Universe(
                prototype.id(),
                prototype.name(),
                prototype.seed(),
                prototype.schemaVersion(),
                java.util.List.of(placedGalaxy)
        );

        UniversePosition global = placed.primaryPlanetUniversePosition();
        assertEquals(galaxyOffset.add(systemOffset).add(placed.primaryPlanet().orbit().offsetFromFocus()), global);
    }

    @Test
    void prototypeContainsTheExpectedLogicalHierarchy() {
        Universe universe = Universe.createPrototype(42L);
        Universe.Galaxy galaxy = universe.primaryGalaxy();
        Universe.StarSystem system = universe.primarySystem();
        Universe.Planet planet = universe.primaryPlanet();

        assertEquals(1, universe.galaxies().size());
        assertEquals(1, galaxy.starSystems().size());
        assertEquals(1, system.planets().size());
        assertEquals(1, planet.moons().size());
        assertEquals(1, planet.sectors().size());
        assertEquals(16, planet.sectors().get(0).regions().size());
        assertEquals("periodic_surface", planet.generatorProfile());
        assertEquals(256, planet.size());

        Set<java.util.UUID> identities = new HashSet<>();
        identities.add(universe.id());
        identities.add(galaxy.id());
        identities.add(system.id());
        identities.add(system.primaryStar().id());
        identities.add(planet.id());
        identities.add(planet.moons().get(0).id());
        identities.add(planet.sectors().get(0).id());
        for (Universe.Region region : planet.sectors().get(0).regions()) {
            identities.add(region.id());
        }
        assertEquals(23, identities.size(), "Every prototype object and all 16 regions must have a stable unique identity.");
    }

    @Test
    void primaryPlanetResolvesRegionsBySectorAndLocalRegionCoordinates() {
        Universe universe = Universe.createPrototype(42L);
        var firstRegion = universe.primaryPlanet().regionAt(
                new dev.silverwall.nocubessky.coordinates.PlanetGridAddress(0, 0, 0, 0)
        );
        var lastRegion = universe.primaryPlanet().regionAt(
                new dev.silverwall.nocubessky.coordinates.PlanetGridAddress(0, 0, 3, 3)
        );
        var missingSector = universe.primaryPlanet().regionAt(
                new dev.silverwall.nocubessky.coordinates.PlanetGridAddress(1, 0, 0, 0)
        );

        assertTrue(firstRegion.isPresent());
        assertTrue(lastRegion.isPresent());
        assertNotEquals(firstRegion.get().id(), lastRegion.get().id());
        assertTrue(missingSector.isEmpty());
    }

    @Test
    void modelCollectionsAreImmutable() {
        Universe universe = Universe.createPrototype(42L);
        assertThrows(UnsupportedOperationException.class, () -> universe.galaxies().clear());
        assertThrows(UnsupportedOperationException.class, () -> universe.primaryPlanet().moons().clear());
    }

    @Test
    void orbitalAndPlanetBoundsAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> new Universe.Orbit(0.0, 0.1, 0.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new Universe.Orbit(1.0, 1.0, 0.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new Universe.Planet(
                java.util.UUID.randomUUID(), "Invalid", 1L, 255, "test",
                new Universe.Orbit(1.0, 0.0, 0.0, 0.0), java.util.List.of(), java.util.List.of()
        ));
        assertTrue(Universe.createPrototype(42L).primaryPlanet().size() % 16 == 0);
    }
}
