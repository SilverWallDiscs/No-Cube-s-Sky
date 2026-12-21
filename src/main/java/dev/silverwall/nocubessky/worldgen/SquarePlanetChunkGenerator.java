package dev.silverwall.nocubessky.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silverwall.nocubessky.planet.PeriodicPlanetBiomeSampler;
import dev.silverwall.nocubessky.planet.PeriodicPlanetTerrain;
import dev.silverwall.nocubessky.planet.PlanetBiomeProfile;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.biome.source.BiomeAccess;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.noise.NoiseConfig;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Native Minecraft chunk generator for a flat, square and periodically repeated planet surface.
 *
 * <p>The prototype uses the Overworld vertical range (-64..319), with the
 * existing procedural height and climate samplers. The Nether and End remain vanilla.</p>
 */
public final class SquarePlanetChunkGenerator extends ChunkGenerator {
    public static final Codec<SquarePlanetChunkGenerator> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    BiomeSource.CODEC.fieldOf("biome_source")
                            .forGetter(generator -> generator.planetBiomeSource)
            ).apply(instance, SquarePlanetChunkGenerator::new)
    );

    private final PeriodicPlanetBiomeSource planetBiomeSource;

    public SquarePlanetChunkGenerator(BiomeSource biomeSource) {
        super(biomeSource);
        if (!(biomeSource instanceof PeriodicPlanetBiomeSource periodicBiomeSource)) {
            throw new IllegalArgumentException("Square Planet requires no-cubes-sky:periodic_planet biome source.");
        }
        this.planetBiomeSource = periodicBiomeSource;
    }

    @Override
    protected Codec<? extends ChunkGenerator> getCodec() {
        return CODEC;
    }

    @Override
    public CompletableFuture<Chunk> populateNoise(
            Executor executor,
            net.minecraft.world.gen.chunk.Blender blender,
            NoiseConfig noiseConfig,
            StructureAccessor structureAccessor,
            Chunk chunk
    ) {
        return CompletableFuture.supplyAsync(() -> {
            populateChunk(chunk);
            return chunk;
        }, executor);
    }

    private void populateChunk(Chunk chunk) {
        ChunkPos chunkPos = chunk.getPos();
        int startX = chunkPos.getStartX();
        int startZ = chunkPos.getStartZ();
        int bottomY = chunk.getBottomY();
        int topY = chunk.getTopY();
        BlockPos.Mutable position = new BlockPos.Mutable();

        for (int localX = 0; localX < 16; localX++) {
            int worldX = startX + localX;
            for (int localZ = 0; localZ < 16; localZ++) {
                int worldZ = startZ + localZ;
                PeriodicPlanetBiomeSampler.Sample sample = sampleColumn(worldX, worldZ);
                int surfaceY = sample.surfaceHeight();

                for (int y = bottomY; y < topY; y++) {
                    BlockState state = blockAt(y, bottomY, surfaceY, sample);
                    if (!state.isAir()) {
                        chunk.setBlockState(position.set(worldX, y, worldZ), state, false);
                    }
                }
            }
        }
    }

    private PeriodicPlanetBiomeSampler.Sample sampleColumn(int worldX, int worldZ) {
        return PeriodicPlanetBiomeSampler.sample(
                worldX + 0.5,
                worldZ + 0.5,
                this.planetBiomeSource.getPlanetSize(),
                this.planetBiomeSource.getSeed()
        );
    }

    private static BlockState blockAt(
            int y,
            int bottomY,
            int surfaceY,
            PeriodicPlanetBiomeSampler.Sample sample
    ) {
        if (y == bottomY) {
            return Blocks.BEDROCK.getDefaultState();
        }
        boolean underwater = surfaceY < PeriodicPlanetTerrain.SEA_LEVEL;
        if (y < surfaceY - 3) {
            return getFillerBlock(sample.profile(), underwater);
        }
        if (y < surfaceY) {
            return getSubsoilBlock(sample.profile(), underwater);
        }
        if (y == surfaceY) {
            return getSurfaceBlock(sample.profile(), underwater);
        }
        if (underwater && y <= PeriodicPlanetTerrain.SEA_LEVEL) {
            return Blocks.WATER.getDefaultState();
        }
        return Blocks.AIR.getDefaultState();
    }

    private static BlockState getSurfaceBlock(PlanetBiomeProfile profile, boolean underwater) {
        if (underwater) return Blocks.SAND.getDefaultState();
        return switch (profile) {
            case OCEAN, DESERT -> Blocks.SAND.getDefaultState();
            case GRASSLAND -> Blocks.GRASS_BLOCK.getDefaultState();
            case TUNDRA -> Blocks.SNOW_BLOCK.getDefaultState();
            case HIGHLANDS -> Blocks.STONE.getDefaultState();
            case WETLAND -> Blocks.MUD.getDefaultState();
        };
    }

    private static BlockState getSubsoilBlock(PlanetBiomeProfile profile, boolean underwater) {
        if (underwater) return Blocks.SAND.getDefaultState();
        return switch (profile) {
            case OCEAN -> Blocks.SAND.getDefaultState();
            case GRASSLAND, TUNDRA -> Blocks.DIRT.getDefaultState();
            case DESERT -> Blocks.SANDSTONE.getDefaultState();
            case HIGHLANDS -> Blocks.GRAVEL.getDefaultState();
            case WETLAND -> Blocks.MUD.getDefaultState();
        };
    }

    private static BlockState getFillerBlock(PlanetBiomeProfile profile, boolean underwater) {
        if (underwater) return Blocks.STONE.getDefaultState();
        return switch (profile) {
            case OCEAN, GRASSLAND, TUNDRA, HIGHLANDS -> Blocks.STONE.getDefaultState();
            case DESERT -> Blocks.SANDSTONE.getDefaultState();
            case WETLAND -> Blocks.DIRT.getDefaultState();
        };
    }

    @Override
    public void buildSurface(ChunkRegion region, StructureAccessor structures, NoiseConfig noiseConfig, Chunk chunk) {
        // The full surface palette is already written during populateNoise.
    }

    @Override
    public void carve(ChunkRegion chunkRegion, long seed, NoiseConfig noiseConfig, BiomeAccess biomeAccess,
                      StructureAccessor structureAccessor, Chunk chunk, GenerationStep.Carver carverStep) {
        // Caves are intentionally disabled in this first native worldgen prototype.
    }

    @Override
    public void populateEntities(ChunkRegion region) {
        // Entity population is left to normal world spawning; no structure-specific entities yet.
    }

    @Override
    public int getHeight(int x, int z, net.minecraft.world.Heightmap.Type heightmap,
                         HeightLimitView world, NoiseConfig noiseConfig) {
        return sampleColumn(x, z).surfaceHeight() + 1;
    }

    @Override
    public VerticalBlockSample getColumnSample(int x, int z, HeightLimitView world, NoiseConfig noiseConfig) {
        int bottomY = world.getBottomY();
        BlockState[] states = new BlockState[world.getHeight()];
        PeriodicPlanetBiomeSampler.Sample sample = sampleColumn(x, z);
        int surfaceY = sample.surfaceHeight();
        for (int index = 0; index < states.length; index++) {
            int y = bottomY + index;
            states[index] = blockAt(y, bottomY, surfaceY, sample);
        }
        return new VerticalBlockSample(bottomY, states);
    }

    @Override
    public void getDebugHudText(List<String> text, NoiseConfig noiseConfig, BlockPos pos) {
        PeriodicPlanetBiomeSampler.Sample sample = sampleColumn(pos.getX(), pos.getZ());
        text.add("No Cube's Sky: " + sample.profile().displayName()
                + " | surface=" + sample.surfaceHeight()
                + " | period=" + this.planetBiomeSource.getPlanetSize());
    }

    @Override
    public int getSeaLevel() {
        return PeriodicPlanetTerrain.SEA_LEVEL;
    }

    @Override
    public int getMinimumY() {
        return -64;
    }

    @Override
    public int getWorldHeight() {
        return 384;
    }

    public int getPlanetSize() {
        return this.planetBiomeSource.getPlanetSize();
    }

    /**
     * Returns the effective seed used by both the terrain sampler and biome source.
     */
    public long getPlanetSeed() {
        return this.planetBiomeSource.getSeed();
    }
}
