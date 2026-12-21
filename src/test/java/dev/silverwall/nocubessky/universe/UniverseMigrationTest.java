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
    void versionTwoCatalogueDoesNotSilentlyChangeWhenGeneratorSeedDiffers() {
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
    void schemaOneCatalogueIsMigratedEvenWhenContainerDataVersionIsAlreadyTwo() {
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
                () -> UniverseMigration.migrate(universe, 3, 1L));
    }
}
