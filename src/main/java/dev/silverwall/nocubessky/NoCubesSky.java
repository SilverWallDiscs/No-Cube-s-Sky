package dev.silverwall.nocubessky;

import com.mojang.brigadier.CommandDispatcher;
import dev.silverwall.nocubessky.core.SemanticVersion;
import dev.silverwall.nocubessky.planet.PlanetTestCommands;
import dev.silverwall.nocubessky.planet.PlanetTestRuntime;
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
                })));
    }
}
