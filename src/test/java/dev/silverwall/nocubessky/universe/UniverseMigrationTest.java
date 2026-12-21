package dev.silverwall.nocubessky.universe;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UniverseMigrationTest {
    @Test
    void versionOneCatalogueMigratesToTheActiveGeneratorSeedAndKeepsStableIds() {
        long worldSeed = 123456789L;
        long activeGeneratorSeed = 0x4E43535F504C414EL;
        Universe currentShape = Universe.createPrototype(worldSeed);
        Universe legacy = new Universe(
                currentShape.id(),
                currentShape.name(),
                currentShape.seed(),
                1,
                currentShape.galaxies()
        );

        UniverseMigration.MigrationResult result =
                UniverseMigration.migrate(legacy, 1, activeGeneratorSeed);

        assertTrue(result.migrated());
        assertNotSame(legacy, result.universe());
        assertEquals(activeGeneratorSeed, result.universe().primaryPlanet().seed());
        assertEquals(Universe.CURRENT_SCHEMA_VERSION, result.universe().schemaVersion());
        assertEquals(legacy.id(), result.universe().id());
        assertEquals(legacy.primaryPlanet().id(), result.universe().primaryPlanet().id());
        assertEquals(legacy.primaryGalaxy().id(), result.universe().primaryGalaxy().id());
    }

    @Test
    void currentCatalogueDoesNotSilentlyChangeWhenGeneratorSeedDiffers() {
        long storedSeed = 111L;
        long activeGeneratorSeed = 222L;
        Universe current = Universe.createPrototype(42L, storedSeed);

        UniverseMigration.MigrationResult result =
                UniverseMigration.migrate(current, UniverseMigration.CURRENT_DATA_VERSION, activeGeneratorSeed);

        assertFalse(result.migrated());
        assertSame(current, result.universe());
        assertEquals(storedSeed, result.universe().primaryPlanet().seed());
    }

    @Test
    void versionTwoCatalogueMigratesToCoordinateSchemaThree() {
        Universe shape = Universe.createPrototype(42L);
        Universe versionTwo = new Universe(
                shape.id(),
                shape.name(),
                shape.seed(),
                2,
                shape.galaxies()
        );
        UniverseMigration.MigrationResult result = UniverseMigration.migrate(versionTwo, 2, 444L);

        assertTrue(result.migrated());
        assertEquals(3, result.universe().schemaVersion());
        assertEquals(444L, result.universe().primaryPlanet().seed());
        assertEquals(UniversePosition.ORIGIN, result.universe().primaryGalaxy().position());
        assertEquals(UniversePosition.ORIGIN, result.universe().primarySystem().position());
    }

    @Test
    void coordinateMigrationPreservesExistingGalaxyAndSystemOffsets() {
        Universe prototype = Universe.createPrototype(77L);
        UniversePosition galaxyPosition = new UniversePosition(8.0, -1.0, 2.5);
        UniversePosition systemPosition = new UniversePosition(0.25, 0.0, -0.5);
        Universe.StarSystem baseSystem = prototype.primarySystem();
        Universe.Galaxy baseGalaxy = prototype.primaryGalaxy();
        Universe.StarSystem placedSystem = new Universe.StarSystem(
                baseSystem.id(),
                baseSystem.name(),
                systemPosition,
                baseSystem.primaryStar(),
                baseSystem.planets()
        );
        Universe.Galaxy placedGalaxy = new Universe.Galaxy(
                baseGalaxy.id(),
                baseGalaxy.name(),
                galaxyPosition,
                java.util.List.of(placedSystem)
        );
        Universe legacy = new Universe(
                prototype.id(),
                prototype.name(),
                prototype.seed(),
                2,
                java.util.List.of(placedGalaxy)
        );

        UniverseMigration.MigrationResult migrated = UniverseMigration.migrate(legacy, 2, 555L);

        assertTrue(migrated.migrated());
        assertEquals(galaxyPosition, migrated.universe().primaryGalaxy().position());
        assertEquals(systemPosition, migrated.universe().primarySystem().position());
    }

    @Test
    void schemaOneCatalogueIsMigratedEvenWhenContainerDataVersionIsAlreadyThree() {
        long activeGeneratorSeed = 333L;
        Universe currentShape = Universe.createPrototype(42L);
        Universe schemaOne = new Universe(
                currentShape.id(),
                currentShape.name(),
                currentShape.seed(),
                1,
                currentShape.galaxies()
        );

        UniverseMigration.MigrationResult result =
                UniverseMigration.migrate(schemaOne, UniverseMigration.CURRENT_DATA_VERSION, activeGeneratorSeed);

        assertTrue(result.migrated());
        assertEquals(activeGeneratorSeed, result.universe().primaryPlanet().seed());
        assertEquals(Universe.CURRENT_SCHEMA_VERSION, result.universe().schemaVersion());
    }

    @Test
    void futureOrInvalidDataVersionsAreRejected() {
        Universe universe = Universe.createPrototype(42L);
        assertThrows(IllegalArgumentException.class,
                () -> UniverseMigration.migrate(universe, 0, 1L));
        assertThrows(IllegalArgumentException.class,
                () -> UniverseMigration.migrate(universe, 4, 1L));
    }
}
