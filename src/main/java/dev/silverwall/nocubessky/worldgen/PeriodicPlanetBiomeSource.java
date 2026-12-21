package dev.silverwall.nocubessky.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silverwall.nocubessky.planet.PeriodicPlanetBiomeSampler;
import dev.silverwall.nocubessky.planet.PeriodicPlanetTerrain;
import dev.silverwall.nocubessky.planet.PlanetBiomeProfile;
import net.minecraft.registry.RegistryCodecs;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.biome.source.util.MultiNoiseUtil;

import java.util.stream.Stream;

/**
 * Native Minecraft biome source backed by No Cube's Sky's periodic climate sampler.
 *
 * <p>The ordered biome list must match PlanetBiomeProfile.values(): ocean,
 * grassland, desert, tundra, highlands and wetland.</p>
 */
public final class PeriodicPlanetBiomeSource extends BiomeSource {
    public static final int DEFAULT_PLANET_SIZE = 256;
    public static final long DEFAULT_SEED = 0x4E43535F504C414EL;

    private static final Codec<RegistryEntryList<Biome>> BIOMES_CODEC =
            RegistryCodecs.entryList(RegistryKeys.BIOME).flatXmap(
                    PeriodicPlanetBiomeSource::validateBiomes,
                    PeriodicPlanetBiomeSource::validateBiomes
            );

    private static final Codec<Integer> PLANET_SIZE_CODEC = Codec.INT.flatXmap(
            PeriodicPlanetBiomeSource::validatePlanetSize,
            PeriodicPlanetBiomeSource::validatePlanetSize
    );

    public static final Codec<PeriodicPlanetBiomeSource> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    BIOMES_CODEC.fieldOf("biomes").forGetter(source -> source.biomes),
                    PLANET_SIZE_CODEC.optionalFieldOf("planet_size", DEFAULT_PLANET_SIZE)
                            .forGetter(source -> source.planetSize),
                    Codec.LONG.optionalFieldOf("seed", DEFAULT_SEED)
                            .forGetter(source -> source.seed)
            ).apply(instance, PeriodicPlanetBiomeSource::new)
    );

    private final RegistryEntryList<Biome> biomes;
    private final int planetSize;
    private final long seed;

    public PeriodicPlanetBiomeSource(RegistryEntryList<Biome> biomes, int planetSize, long seed) {
        super();
        validateBiomes(biomes).getOrThrow(false, message -> {
            throw new IllegalArgumentException(message);
        });
        validatePlanetSize(planetSize).getOrThrow(false, message -> {
            throw new IllegalArgumentException(message);
        });
        this.biomes = biomes;
        this.planetSize = planetSize;
        this.seed = seed;
    }

    private static DataResult<RegistryEntryList<Biome>> validateBiomes(RegistryEntryList<Biome> biomes) {
        int required = PlanetBiomeProfile.values().length;
        if (biomes.size() != required) {
            return DataResult.error(() -> "Periodic planet biome source requires exactly "
                    + required + " biomes in profile order, but received " + biomes.size() + ".");
        }
        return DataResult.success(biomes);
    }

    private static DataResult<Integer> validatePlanetSize(int planetSize) {
        if (planetSize < 64 || planetSize > 4096 || planetSize % 16 != 0) {
            return DataResult.error(() -> "Planet size must be a multiple of 16 between 64 and 4096.");
        }
        return DataResult.success(planetSize);
    }

    @Override
    protected Stream<RegistryEntry<Biome>> biomeStream() {
        return this.biomes.stream();
    }

    @Override
    public RegistryEntry<Biome> getBiome(int biomeX, int biomeY, int biomeZ,
                                         MultiNoiseUtil.MultiNoiseSampler noise) {
        // BiomeSource coordinates are quart coordinates. The +2 offset samples
        // the centre of the corresponding 4x4 block cell, matching chunk terrain.
        double localX = Math.floorMod((long) biomeX * 4L + 2L, this.planetSize);
        double localZ = Math.floorMod((long) biomeZ * 4L + 2L, this.planetSize);
        PeriodicPlanetBiomeSampler.Sample sample = PeriodicPlanetBiomeSampler.sample(
                localX, localZ, this.planetSize, this.seed
        );
        return this.biomes.get(sample.profile().ordinal());
    }

    @Override
    protected Codec<? extends BiomeSource> getCodec() {
        return CODEC;
    }

    public int getPlanetSize() {
        return this.planetSize;
    }

    public long getSeed() {
        return this.seed;
    }
}
