package dev.silverwall.nocubessky.coordinates;

/**
 * Converts between bounded planet-local surface coordinates and Minecraft's
 * repeating block-coordinate space.
 *
 * <p>One Minecraft horizontal block equals one planet surface unit. The
 * default address grid uses 256-block sectors subdivided into 64-block regions.</p>
 */
public final class PlanetCoordinateMapper {
    public static final int SECTOR_SIZE_BLOCKS = 256;
    public static final int REGION_SIZE_BLOCKS = 64;

    private PlanetCoordinateMapper() {
    }

    public static PlanetLocalPosition fromMinecraftBlock(int worldX, int worldY, int worldZ, int planetSize) {
        validatePlanetSize(planetSize);
        return new PlanetLocalPosition(
                Math.floorMod(worldX, planetSize),
                worldY,
                Math.floorMod(worldZ, planetSize),
                planetSize
        );
    }

    /**
     * Finds the closest Minecraft-space copy of a canonical planet-local X/Z
     * coordinate relative to a reference position. The Y coordinate is unchanged.
     */
    public static MinecraftBlockPosition toNearestMinecraftBlock(
            PlanetLocalPosition local,
            int referenceWorldX,
            int referenceWorldY,
            int referenceWorldZ
    ) {
        return new MinecraftBlockPosition(
                Math.toIntExact(nearestPeriodicCopy(local.x(), referenceWorldX, local.planetSize())),
                referenceWorldY,
                Math.toIntExact(nearestPeriodicCopy(local.z(), referenceWorldZ, local.planetSize()))
        );
    }

    public static PlanetGridAddress addressOf(PlanetLocalPosition local) {
        int sectorX = Math.floorDiv(local.x(), SECTOR_SIZE_BLOCKS);
        int sectorZ = Math.floorDiv(local.z(), SECTOR_SIZE_BLOCKS);
        int withinSectorX = Math.floorMod(local.x(), SECTOR_SIZE_BLOCKS);
        int withinSectorZ = Math.floorMod(local.z(), SECTOR_SIZE_BLOCKS);
        return new PlanetGridAddress(
                sectorX,
                sectorZ,
                Math.floorDiv(withinSectorX, REGION_SIZE_BLOCKS),
                Math.floorDiv(withinSectorZ, REGION_SIZE_BLOCKS)
        );
    }

    private static long nearestPeriodicCopy(int canonical, int reference, int period) {
        long offset = (long) reference - canonical;
        long lowerIndex = Math.floorDiv(offset, period);
        long lower = canonical + lowerIndex * period;
        long upper = lower + period;
        return Math.abs((long) reference - lower) <= Math.abs((long) reference - upper) ? lower : upper;
    }

    private static void validatePlanetSize(int planetSize) {
        if (planetSize < 64 || planetSize > 4096 || planetSize % 16 != 0) {
            throw new IllegalArgumentException("Planet size must be a multiple of 16 between 64 and 4096.");
        }
    }
}
