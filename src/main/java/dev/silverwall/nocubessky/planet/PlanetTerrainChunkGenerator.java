package dev.silverwall.nocubessky.planet;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * Materializes the periodic sampler as a temporary test surface in the Overworld.
 * This is a controlled prototype, not yet a registered Minecraft ChunkGenerator.
 */
public final class PlanetTerrainChunkGenerator {
    private static final int UPDATE_FLAGS = Block.NOTIFY_LISTENERS;
    private static final BlockState BEDROCK = Blocks.BEDROCK.getDefaultState();
    private static final BlockState STONE = Blocks.STONE.getDefaultState();
    private static final BlockState DIRT = Blocks.DIRT.getDefaultState();
    private static final BlockState SANDSTONE = Blocks.SANDSTONE.getDefaultState();
    private static final BlockState SNOW = Blocks.SNOW_BLOCK.getDefaultState();
    private static final BlockState MUD = Blocks.MUD.getDefaultState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.getDefaultState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.getDefaultState();
    private static final BlockState SAND = Blocks.SAND.getDefaultState();
    private static final BlockState WATER = Blocks.WATER.getDefaultState();

    private PlanetTerrainChunkGenerator() {
    }

    public static int generateChunk(
            ServerWorld world,
            SquarePlanetBounds bounds,
            long seed,
            int baseY,
            int chunkX,
            int chunkZ
    ) {
        int generatedColumns = 0;
        int startX = chunkX << 4;
        int startZ = chunkZ << 4;
        int seaY = baseY + PeriodicPlanetTerrain.SEA_LEVEL;

        for (int localChunkX = 0; localChunkX < 16; localChunkX++) {
            int worldX = startX + localChunkX;
            for (int localChunkZ = 0; localChunkZ < 16; localChunkZ++) {
                int worldZ = startZ + localChunkZ;
                if (!bounds.contains(worldX + 0.5, worldZ + 0.5)) {
                    continue;
                }

                double sampleX = worldX + 0.5 - bounds.minX();
                double sampleZ = worldZ + 0.5 - bounds.minZ();
                PeriodicPlanetBiomeSampler.Sample sample = PeriodicPlanetBiomeSampler.sample(
                        sampleX, sampleZ, bounds.size(), seed
                );
                int surfaceY = baseY + sample.surfaceHeight();

                world.setBlockState(new BlockPos(worldX, baseY, worldZ), BEDROCK, UPDATE_FLAGS);

                boolean underwater = surfaceY < seaY;
                BlockState surfaceMaterial = getSurfaceBlock(sample.profile(), underwater);
                BlockState soilMaterial = getSubsoilBlock(sample.profile(), underwater);
                BlockState fillerMaterial = getFillerBlock(sample.profile(), underwater);

                for (int y = baseY + 1; y < surfaceY - 3; y++) {
                    world.setBlockState(new BlockPos(worldX, y, worldZ), fillerMaterial, UPDATE_FLAGS);
                }
                for (int y = Math.max(baseY + 1, surfaceY - 3); y < surfaceY; y++) {
                    world.setBlockState(new BlockPos(worldX, y, worldZ), soilMaterial, UPDATE_FLAGS);
                }
                world.setBlockState(new BlockPos(worldX, surfaceY, worldZ), surfaceMaterial, UPDATE_FLAGS);

                if (underwater) {
                    for (int y = surfaceY + 1; y <= seaY; y++) {
                        world.setBlockState(new BlockPos(worldX, y, worldZ), WATER, UPDATE_FLAGS);
                    }
                }
                generatedColumns++;
            }
        }
        return generatedColumns;
    }

    private static BlockState getSurfaceBlock(PlanetBiomeProfile profile, boolean underwater) {
        if (underwater) return SAND;
        return switch (profile) {
            case OCEAN -> SAND;
            case GRASSLAND -> GRASS;
            case DESERT -> SAND;
            case TUNDRA -> SNOW;
            case HIGHLANDS -> STONE;
            case WETLAND -> MUD;
        };
    }

    private static BlockState getSubsoilBlock(PlanetBiomeProfile profile, boolean underwater) {
        if (underwater) return SAND;
        return switch (profile) {
            case OCEAN -> SAND;
            case GRASSLAND -> DIRT;
            case DESERT -> SANDSTONE;
            case TUNDRA -> DIRT;
            case HIGHLANDS -> GRAVEL;
            case WETLAND -> MUD;
        };
    }

    private static BlockState getFillerBlock(PlanetBiomeProfile profile, boolean underwater) {
        if (underwater) return STONE;
        return switch (profile) {
            case OCEAN, GRASSLAND, TUNDRA -> STONE;
            case DESERT -> SANDSTONE;
            case HIGHLANDS -> STONE;
            case WETLAND -> DIRT;
        };
    }

    public static int getSpawnY(SquarePlanetBounds bounds, long seed, int baseY) {
        double center = bounds.size() / 2.0;
        int terrainY = baseY + PeriodicPlanetTerrain.sampleHeight(center, center, bounds.size(), seed);
        int seaY = baseY + PeriodicPlanetTerrain.SEA_LEVEL;
        return Math.max(terrainY, seaY) + 1;
    }
}
