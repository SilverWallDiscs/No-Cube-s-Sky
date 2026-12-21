package dev.silverwall.nocubessky.worldgen;

import dev.silverwall.nocubessky.NoCubesSky;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

/** Registers the codecs used by the custom world preset. */
public final class PlanetWorldgen {
    private PlanetWorldgen() {
    }

    public static void register() {
        Registry.register(
                Registries.BIOME_SOURCE,
                new Identifier(NoCubesSky.MOD_ID, "periodic_planet"),
                PeriodicPlanetBiomeSource.CODEC
        );
        Registry.register(
                Registries.CHUNK_GENERATOR,
                new Identifier(NoCubesSky.MOD_ID, "square_planet"),
                SquarePlanetChunkGenerator.CODEC
        );
        NoCubesSky.LOGGER.info("Registered native square-planet BiomeSource and ChunkGenerator codecs.");
    }
}
