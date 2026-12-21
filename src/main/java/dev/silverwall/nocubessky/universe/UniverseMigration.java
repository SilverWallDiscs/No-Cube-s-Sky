package dev.silverwall.nocubessky.universe;

import java.util.Objects;

/**
 * Pure migration rules for the persisted universe catalogue.
 *
 * <p>This class deliberately has no Minecraft/NBT dependency so its compatibility
 * rules can be unit-tested independently from the game runtime.</p>
 */
public final class UniverseMigration {
    public static final int CURRENT_DATA_VERSION = 2;
    private static final int MIN_SUPPORTED_DATA_VERSION = 1;

    private UniverseMigration() {
    }

    public static MigrationResult migrate(Universe source, int sourceDataVersion, long activePlanetSeed) {
        Objects.requireNonNull(source, "source");
        if (sourceDataVersion < MIN_SUPPORTED_DATA_VERSION
                || sourceDataVersion > CURRENT_DATA_VERSION) {
            throw new IllegalArgumentException(
                    "Unsupported No Cube's Sky universe data version: " + sourceDataVersion
            );
        }

        boolean required = sourceDataVersion < CURRENT_DATA_VERSION
                || source.schemaVersion() < Universe.CURRENT_SCHEMA_VERSION;
        if (!required) {
            // A current catalogue with a mismatched generator seed is intentionally
            // preserved. Silently changing it could conceal an incompatible preset.
            return new MigrationResult(source, false);
        }

        return new MigrationResult(source.withPrimaryPlanetSeed(activePlanetSeed), true);
    }

    public record MigrationResult(Universe universe, boolean migrated) {
        public MigrationResult {
            Objects.requireNonNull(universe, "universe");
        }
    }
}
