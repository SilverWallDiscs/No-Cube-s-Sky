package dev.silverwall.nocubessky.universe;

import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UniverseSavedDataTest {
    @Test
    void versionOneCatalogueMigratesToTheActiveGeneratorSeed() {
        long worldSeed = 123456789L;
        long activeGeneratorSeed = 0x4E43535F504C414EL;
        Universe legacyUniverse = Universe.createPrototype(worldSeed);
        NbtCompound legacyNbt = new UniverseSavedData(legacyUniverse).writeNbt(new NbtCompound());

        // Recreate the persisted 0.6.0 format before applying the 0.7.0 migration.
        legacyNbt.putInt("data_version", 1);
        legacyNbt.putInt("schema_version", 1);

        UniverseSavedData migrated = UniverseSavedData.fromNbt(legacyNbt, activeGeneratorSeed);
        NbtCompound migratedNbt = migrated.writeNbt(new NbtCompound());

        assertEquals(activeGeneratorSeed, migrated.universe().primaryPlanet().seed());
        assertEquals(Universe.CURRENT_SCHEMA_VERSION, migrated.universe().schemaVersion());
        assertEquals(2, migratedNbt.getInt("data_version"));
        assertTrue(migrated.matchesActivePlanetSeed(activeGeneratorSeed));
        assertEquals(legacyUniverse.id(), migrated.universe().id());
        assertEquals(legacyUniverse.primaryPlanet().id(), migrated.universe().primaryPlanet().id());
    }

    @Test
    void versionTwoCatalogueDoesNotSilentlyChangeWhenGeneratorSeedDiffers() {
        long storedSeed = 111L;
        long activeGeneratorSeed = 222L;
        Universe currentUniverse = Universe.createPrototype(42L, storedSeed);
        NbtCompound currentNbt = new UniverseSavedData(currentUniverse).writeNbt(new NbtCompound());

        UniverseSavedData loaded = UniverseSavedData.fromNbt(currentNbt, activeGeneratorSeed);

        assertEquals(storedSeed, loaded.universe().primaryPlanet().seed());
        assertFalse(loaded.matchesActivePlanetSeed(activeGeneratorSeed));
        assertTrue(loaded.matchesActivePlanetSeed(storedSeed));
    }
}
