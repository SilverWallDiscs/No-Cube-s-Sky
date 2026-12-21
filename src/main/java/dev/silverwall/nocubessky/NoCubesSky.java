package dev.silverwall.nocubessky;

import com.mojang.brigadier.CommandDispatcher;
import dev.silverwall.nocubessky.core.SemanticVersion;
import dev.silverwall.nocubessky.planet.PlanetTestCommands;
import dev.silverwall.nocubessky.planet.PlanetTestRuntime;
import dev.silverwall.nocubessky.universe.Universe;
import dev.silverwall.nocubessky.universe.UniverseSavedData;
import dev.silverwall.nocubessky.worldgen.PlanetWorldgen;
import dev.silverwall.nocubessky.worldgen.SquarePlanetChunkGenerator;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class NoCubesSky implements ModInitializer {
    public static final String MOD_ID = "no-cubes-sky";
    public static final Logger LOGGER = LoggerFactory.getLogger("No Cube's Sky");

    @Override
    public void onInitialize() {
        PlanetWorldgen.register();
        PlanetTestRuntime.initialize();
        String version = getVersion();
        SemanticVersion.parse(version);
        LOGGER.info("No Cube's Sky {} initialized for Minecraft 1.20.1.", version);
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            registerCommands(dispatcher);
            PlanetTestCommands.register(dispatcher);
        });
    }

    private static String getVersion() {
        return FabricLoader.getInstance()
                .getModContainer(MOD_ID)
                .orElseThrow(() -> new IllegalStateException("No Cube's Sky metadata is missing."))
                .getMetadata().getVersion().getFriendlyString();
    }

    private static void registerCommands(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("ncs")
                .then(CommandManager.literal("info").executes(context -> {
                    context.getSource().sendFeedback(
                            () -> Text.literal("No Cube's Sky v" + getVersion()
                                    + " | Minecraft 1.20.1 | Fabric | Flat square planets: prototype"),
                            false
                    );
                    return 1;
                }))
                .then(CommandManager.literal("worldgen").executes(context -> showWorldgen(context.getSource())))
                .then(CommandManager.literal("universe")
                        .executes(context -> showUniverse(context.getSource()))
                        .then(CommandManager.literal("planet")
                                .executes(context -> showPrimaryPlanet(context.getSource())))));
    }

    private static int showUniverse(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        Universe.Galaxy galaxy = universe.primaryGalaxy();
        Universe.StarSystem system = universe.primarySystem();
        Universe.Planet planet = universe.primaryPlanet();
        String message = "Universe: " + universe.name()
                + " | id=" + universe.id()
                + " | galaxies=" + universe.galaxies().size()
                + " | primary system=" + system.name()
                + " | planets=" + system.planets().size()
                + " | primary planet=" + planet.name()
                + " | world-seed-derived catalogue";
        source.sendFeedback(() -> Text.literal(message), false);
        return 1;
    }

    private static int showPrimaryPlanet(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        UniverseSavedData savedData = UniverseSavedData.get(player.getServerWorld());
        Universe universe = savedData.universe();
        Universe.Planet planet = universe.primaryPlanet();
        var generator = player.getServerWorld().getChunkManager().getChunkGenerator();
        boolean nativeGenerator = generator instanceof SquarePlanetChunkGenerator;
        boolean worldgenSeedMatches = nativeGenerator
                && savedData.matchesActivePlanetSeed(((SquarePlanetChunkGenerator) generator).getPlanetSeed());
        int regionCount = planet.sectors().stream().mapToInt(sector -> sector.regions().size()).sum();
        String message = "Planet: " + planet.name()
                + " | id=" + planet.id()
                + " | seed=" + planet.seed()
                + " | size=" + planet.size()
                + " | profile=" + planet.generatorProfile()
                + " | moons=" + planet.moons().size()
                + " | sectors=" + planet.sectors().size()
                + " | regions=" + regionCount
                + " | native-worldgen=" + nativeGenerator
                + " | worldgen-seed-match=" + worldgenSeedMatches
                + " | orbit-unit=normalized";
        source.sendFeedback(() -> Text.literal(message), false);
        return 1;
    }

    private static int showWorldgen(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        var generator = player.getServerWorld().getChunkManager().getChunkGenerator();
        if (generator instanceof SquarePlanetChunkGenerator planetGenerator) {
            UniverseSavedData savedData = UniverseSavedData.get(player.getServerWorld());
            boolean seedMatches = savedData.matchesActivePlanetSeed(planetGenerator.getPlanetSeed());
            source.sendFeedback(
                    () -> Text.literal("Native square-planet ChunkGenerator active | period="
                            + planetGenerator.getPlanetSize() + " blocks | height=-64..319"
                            + " | planet-seed=" + planetGenerator.getPlanetSeed()
                            + " | catalogue-seed-match=" + seedMatches),
                    false
            );
        } else {
            source.sendFeedback(
                    () -> Text.literal("Native square-planet generator is not active in this world. Current generator: "
                            + generator.getClass().getSimpleName()),
                    false
            );
        }
        return 1;
    }
}
