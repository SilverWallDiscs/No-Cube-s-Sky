package dev.silverwall.nocubessky.planet;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** Player commands for the experimental square-planet boundary and terrain test. */
public final class PlanetTestCommands {
    private static final List<String> EDGE_DIRECTIONS = List.of(
            "north", "south", "east", "west",
            "north-east", "north-west", "south-east", "south-west"
    );

    private PlanetTestCommands() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(literal("ncs")
                .then(literal("planet")
                        .then(literal("test").executes(context -> {
                            ServerPlayerEntity player = context.getSource().getPlayer();
                            if (player == null) {
                                context.getSource().sendError(Text.literal("This command can only be used by a player."));
                                return 0;
                            }

                            SquarePlanetBounds bounds = PlanetTestRuntime.enter(player);
                            context.getSource().sendFeedback(
                                    () -> Text.literal("Square-planet test session enabled: "
                                            + bounds.size() + "x" + bounds.size() + " blocks. "
                                            + "Run /ncs planet generate to create the periodic terrain."),
                                    false
                            );
                            return 1;
                        }))
                        .then(literal("generate").executes(context -> generateTerrain(context.getSource())))
                        .then(literal("edge")
                                .then(argument("direction", StringArgumentType.word())
                                        .suggests((context, builder) ->
                                                CommandSource.suggestMatching(EDGE_DIRECTIONS, builder))
                                        .executes(context -> moveToEdge(
                                                context.getSource(),
                                                StringArgumentType.getString(context, "direction")
                                        ))))
                        .then(literal("biome").executes(context -> showBiome(context.getSource())))
                        .then(literal("status").executes(context -> showStatus(context.getSource())))
                        .then(literal("exit").executes(context -> exit(context.getSource())))));
    }

    private static int generateTerrain(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("This command can only be used by a player."));
            return 0;
        }

        PlanetTestRuntime.GenerationStartResult result = PlanetTestRuntime.startTerrainGeneration(player);
        switch (result) {
            case STARTED -> source.sendFeedback(
                    () -> Text.literal("Generating a deterministic 256x256 square-planet test surface above the Overworld. "
                            + "One chunk is generated per tick; you will be moved onto the surface when it is ready."),
                    false
            );
            case NO_ACTIVE_SESSION -> source.sendError(Text.literal("Run /ncs planet test before generating terrain."));
            case ALREADY_RUNNING -> source.sendError(Text.literal("Square-planet terrain generation is already running."));
            case ALREADY_GENERATED -> source.sendError(Text.literal("Terrain has already been generated for this test session. "
                    + "Run /ncs planet test again to create a new test session."));
            case OVERWORLD_ONLY -> source.sendError(Text.literal("The terrain prototype currently runs only in the Overworld."));
            case INVALID_SIZE -> source.sendError(Text.literal("The test square size must be a multiple of 16 blocks."));
            case INSUFFICIENT_HEIGHT -> source.sendError(Text.literal("This world does not have enough vertical space for the terrain prototype."));
        }
        return result == PlanetTestRuntime.GenerationStartResult.STARTED ? 1 : 0;
    }

    private static int moveToEdge(ServerCommandSource source, String direction) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("This command can only be used by a player."));
            return 0;
        }
        Optional<SquarePlanetBounds> optionalBounds = PlanetTestRuntime.getBounds(player);
        if (optionalBounds.isEmpty()) {
            source.sendError(Text.literal("No test planet is active. Run /ncs planet test first."));
            return 0;
        }

        SquarePlanetBounds bounds = optionalBounds.get();
        double x = bounds.centerX();
        double z = bounds.centerZ();
        float yaw = player.getYaw();

        switch (direction.toLowerCase(Locale.ROOT)) {
            case "east" -> { x = bounds.maxXExclusive() - 0.5; yaw = -90.0F; }
            case "west" -> { x = bounds.minX() + 0.5; yaw = 90.0F; }
            case "north" -> { z = bounds.minZ() + 0.5; yaw = 180.0F; }
            case "south" -> { z = bounds.maxZExclusive() - 0.5; yaw = 0.0F; }
            case "north-east" -> { x = bounds.maxXExclusive() - 0.5; z = bounds.minZ() + 0.5; yaw = -135.0F; }
            case "north-west" -> { x = bounds.minX() + 0.5; z = bounds.minZ() + 0.5; yaw = 135.0F; }
            case "south-east" -> { x = bounds.maxXExclusive() - 0.5; z = bounds.maxZExclusive() - 0.5; yaw = -45.0F; }
            case "south-west" -> { x = bounds.minX() + 0.5; z = bounds.maxZExclusive() - 0.5; yaw = 45.0F; }
            default -> {
                source.sendError(Text.literal("Unknown edge. Use north, south, east, west or a diagonal."));
                return 0;
            }
        }

        player.networkHandler.requestTeleport(x, player.getY(), z, yaw, player.getPitch());
        source.sendFeedback(
                () -> Text.literal("Moved to the " + direction + " edge. Walk forward to cross it."),
                false
        );
        return 1;
    }

    private static int showBiome(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("This command can only be used by a player."));
            return 0;
        }
        String description = PlanetTestRuntime.getBiomeDescription(player);
        source.sendFeedback(() -> Text.literal("Planet terrain profile: " + description), false);
        return 1;
    }

    private static int showStatus(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("This command can only be used by a player."));
            return 0;
        }
        Optional<SquarePlanetBounds> optionalBounds = PlanetTestRuntime.getBounds(player);
        if (optionalBounds.isEmpty()) {
            source.sendFeedback(() -> Text.literal("No square-planet test is active."), false);
            return 0;
        }

        SquarePlanetBounds bounds = optionalBounds.get();
        String message = String.format(
                Locale.ROOT,
                "Square-planet test active | size=%dx%d | X=[%.1f, %.1f) | Z=[%.1f, %.1f) | terrain=%s | position=(%.1f, %.1f)",
                bounds.size(), bounds.size(),
                bounds.minX(), bounds.maxXExclusive(),
                bounds.minZ(), bounds.maxZExclusive(),
                PlanetTestRuntime.getTerrainStatus(player),
                player.getX(), player.getZ()
        );
        source.sendFeedback(() -> Text.literal(message), false);
        return 1;
    }

    private static int exit(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("This command can only be used by a player."));
            return 0;
        }
        if (!PlanetTestRuntime.exit(player)) {
            source.sendFeedback(() -> Text.literal("No square-planet test was active."), false);
            return 0;
        }
        source.sendFeedback(
                () -> Text.literal("Square-planet test disabled. The generated test terrain remains in the world."),
                false
        );
        return 1;
    }
}
