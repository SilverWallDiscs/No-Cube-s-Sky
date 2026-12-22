package dev.silverwall.nocubessky;

import com.mojang.brigadier.CommandDispatcher;
import dev.silverwall.nocubessky.core.SemanticVersion;
import dev.silverwall.nocubessky.coordinates.CoordinateTransform;
import dev.silverwall.nocubessky.coordinates.LocalSpacePosition;
import dev.silverwall.nocubessky.coordinates.MinecraftBlockPosition;
import dev.silverwall.nocubessky.coordinates.OriginManager;
import dev.silverwall.nocubessky.coordinates.RebaseBatchPlan;
import dev.silverwall.nocubessky.coordinates.RebaseCoordinator;
import dev.silverwall.nocubessky.coordinates.ServerWorldRebaseCapture;
import dev.silverwall.nocubessky.coordinates.OriginTelemetry;
import dev.silverwall.nocubessky.coordinates.PlanetCoordinateMapper;
import dev.silverwall.nocubessky.coordinates.FloatingOriginSavedData;
import dev.silverwall.nocubessky.coordinates.PlanetGridAddress;
import dev.silverwall.nocubessky.storage.PlanetChunkAddress;
import dev.silverwall.nocubessky.storage.PlanetChunkManifestSavedData;
import dev.silverwall.nocubessky.storage.PlanetChunkPayloadStore;
import dev.silverwall.nocubessky.storage.PlanetChunkSnapshotJournal;
import dev.silverwall.nocubessky.storage.PlanetChunkSnapshotRecovery;
import dev.silverwall.nocubessky.storage.ServerWorldChunkPayloadCapture;
import dev.silverwall.nocubessky.coordinates.PlanetLocalPosition;
import dev.silverwall.nocubessky.planet.PlanetTestCommands;
import dev.silverwall.nocubessky.universe.ExplorationProgress;
import dev.silverwall.nocubessky.universe.ExplorationProgressSavedData;
import dev.silverwall.nocubessky.planet.PlanetTestRuntime;
import dev.silverwall.nocubessky.universe.Universe;
import dev.silverwall.nocubessky.universe.UniverseSavedData;
import dev.silverwall.nocubessky.universe.UniversePosition;
import dev.silverwall.nocubessky.worldgen.PlanetWorldgen;
import dev.silverwall.nocubessky.worldgen.SquarePlanetChunkGenerator;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Locale;
import java.util.UUID;

public final class NoCubesSky implements ModInitializer {
    public static final String MOD_ID = "no-cubes-sky";
    public static final Logger LOGGER = LoggerFactory.getLogger("No Cube's Sky");

    private static PlanetChunkSnapshotRecovery.RecoverySession startupSnapshotRecovery;

    @Override
    public void onInitialize() {
        PlanetWorldgen.register();
        PlanetTestRuntime.initialize();
        ServerTickEvents.END_WORLD_TICK.register(NoCubesSky::trackExploration);
        ServerTickEvents.END_SERVER_TICK.register(server -> processStartupSnapshotRecovery());
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            try {
                startupSnapshotRecovery = PlanetChunkSnapshotRecovery.begin(server.getOverworld());
                PlanetChunkSnapshotRecovery.RecoveryProgress progress =
                        startupSnapshotRecovery.progress();
                if (progress.complete()) {
                    logSnapshotRecoveryFinished(progress);
                } else {
                    LOGGER.info(
                            "Queued bounded asynchronous chunk snapshot recovery | worker-in-flight={} | buffered-events={} / {} | apply-per-tick={}",
                            progress.workerInFlight(), progress.bufferedEvents(), progress.bufferCapacity(),
                            PlanetChunkSnapshotRecovery.MAX_EVENTS_APPLIED_PER_TICK
                    );
                }
            } catch (IOException | RuntimeException failure) {
                startupSnapshotRecovery = null;
                LOGGER.error(
                        "Automatic chunk snapshot recovery could not be initialized. The server will continue "
                                + "and retained journal records can be checked manually.",
                        failure
                );
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> cancelStartupSnapshotRecovery());
        String version = getVersion();
        SemanticVersion.parse(version);
        LOGGER.info("No Cube's Sky {} initialized for Minecraft 1.20.1.", version);
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            registerCommands(dispatcher);
            PlanetTestCommands.register(dispatcher);
        });
    }


    private static int showStartupSnapshotRecovery(ServerCommandSource source) {
        PlanetChunkSnapshotRecovery.RecoverySession session = startupSnapshotRecovery;
        if (session == null) {
            source.sendFeedback(() -> Text.literal(
                    "Automatic snapshot recovery is not currently running. "
                            + "It may have completed, found no journals, or not been initialized."
            ), false);
            return 1;
        }
        PlanetChunkSnapshotRecovery.RecoveryProgress progress = session.progress();
        String status = progress.complete() ? "complete" : "running";
        source.sendFeedback(() -> Text.literal(
                "Snapshot recovery | status=" + status
                        + " | discovered=" + progress.discoveredRecords()
                        + " | processed=" + progress.processedRecords()
                        + " | reconciled=" + progress.reconciledRecords()
                        + " | already-consistent=" + progress.alreadyConsistentRecords()
                        + " | rejected=" + progress.rejectedRecords()
                        + " | worker-in-flight=" + progress.workerInFlight()
                        + " | queue=" + progress.bufferedEvents() + "/" + progress.bufferCapacity()
                        + " | apply-limit-per-tick=" + PlanetChunkSnapshotRecovery.MAX_EVENTS_APPLIED_PER_TICK
        ), false);
        return 1;
    }

    private static void processStartupSnapshotRecovery() {
        PlanetChunkSnapshotRecovery.RecoverySession session = startupSnapshotRecovery;
        if (session == null) {
            return;
        }
        try {
            PlanetChunkSnapshotRecovery.RecoveryProgress progress = session.tick();
            if (progress.complete()) {
                logSnapshotRecoveryFinished(progress);
                startupSnapshotRecovery = null;
            }
        } catch (RuntimeException failure) {
            session.cancel();
            startupSnapshotRecovery = null;
            LOGGER.error(
                    "Incremental snapshot recovery stopped. Unprocessed journal records will be retried "
                            + "on the next server start.",
                    failure
            );
        }
    }

    private static void cancelStartupSnapshotRecovery() {
        PlanetChunkSnapshotRecovery.RecoverySession session = startupSnapshotRecovery;
        startupSnapshotRecovery = null;
        if (session != null) {
            session.cancel();
        }
    }

    private static void logSnapshotRecoveryFinished(
            PlanetChunkSnapshotRecovery.RecoveryProgress progress
    ) {
        if (progress.discoveredRecords() == 0 && progress.rejectedRecords() == 0) {
            return;
        }
        LOGGER.info(
                "Automatic chunk snapshot recovery finished | discovered={} | processed={} | reconciled={} "
                        + "| already-consistent={} | rejected={} | worker-in-flight={} | buffered-events={} / {}",
                progress.discoveredRecords(), progress.processedRecords(), progress.reconciledRecords(),
                progress.alreadyConsistentRecords(), progress.rejectedRecords(), progress.workerInFlight(),
                progress.bufferedEvents(), progress.bufferCapacity()
        );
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
                .then(CommandManager.literal("origin")
                        .executes(context -> showOriginConfiguration(context.getSource()))
                        .then(CommandManager.literal("preview")
                                .executes(context -> previewOriginRecenter(context.getSource())))
                        .then(CommandManager.literal("capture")
                                .executes(context -> captureOriginParticipants(context.getSource()))))
                .then(CommandManager.literal("universe")
                        .executes(context -> showUniverse(context.getSource()))
                        .then(CommandManager.literal("planet")
                                .executes(context -> showPrimaryPlanet(context.getSource())))
                        .then(CommandManager.literal("coordinates")
                                .executes(context -> showUniverseCoordinates(context.getSource())))
                        .then(CommandManager.literal("catalog")
                                .executes(context -> showUniverseCatalog(context.getSource())))
                        .then(CommandManager.literal("discoveries")
                                .executes(context -> showUniverseDiscoveries(context.getSource()))))
                .then(CommandManager.literal("storage")
                        .executes(context -> showPlanetChunkStorage(context.getSource()))
                        .then(CommandManager.literal("snapshot")
                                .executes(context -> snapshotCurrentPlanetChunk(context.getSource())))
                        .then(CommandManager.literal("verify")
                                .executes(context -> verifyCurrentPlanetChunkSnapshot(context.getSource())))
                        .then(CommandManager.literal("recover")
                                .executes(context -> recoverCurrentPlanetChunkSnapshot(context.getSource())))
                        .then(CommandManager.literal("recovery")
                                .executes(context -> showStartupSnapshotRecovery(context.getSource())))
                        .then(CommandManager.literal("register")
                                .executes(context -> registerCurrentPlanetChunk(context.getSource())))
                        .then(CommandManager.literal("unregister")
                                .executes(context -> unregisterCurrentPlanetChunk(context.getSource())))));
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
                + " | orbit-unit=AU";
        source.sendFeedback(() -> Text.literal(message), false);
        return 1;
    }

    private static int showUniverseCoordinates(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        Universe.Planet planet = universe.primaryPlanet();
        BlockPos minecraftPosition = player.getBlockPos();
        PlanetLocalPosition local = PlanetCoordinateMapper.fromMinecraftBlock(
                minecraftPosition.getX(),
                minecraftPosition.getY(),
                minecraftPosition.getZ(),
                planet.size()
        );
        PlanetGridAddress address = PlanetCoordinateMapper.addressOf(local);
        MinecraftBlockPosition nearestBlock = PlanetCoordinateMapper.toNearestMinecraftBlock(
                local,
                minecraftPosition.getX(),
                minecraftPosition.getY(),
                minecraftPosition.getZ()
        );
        UniversePosition global = universe.primaryPlanetUniversePosition();

        String message = String.format(
                Locale.ROOT,
                "Planet coordinates | minecraft=(%d,%d,%d) | local=(%d,%d,%d)/%d"
                        + " | nearest-copy=(%d,%d,%d) | sector=(%d,%d) region=(%d,%d)"
                        + " | universe=(%.9f,%.9f,%.9f) ly",
                minecraftPosition.getX(), minecraftPosition.getY(), minecraftPosition.getZ(),
                local.x(), local.y(), local.z(), local.planetSize(),
                nearestBlock.x(), nearestBlock.y(), nearestBlock.z(),
                address.sectorX(), address.sectorZ(), address.regionX(), address.regionZ(),
                global.xLightYears(), global.yLightYears(), global.zLightYears()
        );
        source.sendFeedback(() -> Text.literal(message), false);
        return 1;
    }

    private static int showUniverseCatalog(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        int bodies = 0;
        source.sendFeedback(
                () -> Text.literal("Universe catalogue: " + universe.name() + " | galaxies="
                        + universe.galaxies().size() + " | schema=" + universe.schemaVersion()),
                false
        );
        for (Universe.Galaxy galaxy : universe.galaxies()) {
            source.sendFeedback(() -> Text.literal("Galaxy: " + galaxy.name() + " | id=" + galaxy.id()
                    + " | systems=" + galaxy.starSystems().size()), false);
            for (Universe.StarSystem system : galaxy.starSystems()) {
                source.sendFeedback(() -> Text.literal("  System: " + system.name()
                        + " | star=" + system.primaryStar().name()
                        + " | planets=" + system.planets().size()
                        + " | offset=(" + system.position().xLightYears()
                        + "," + system.position().yLightYears()
                        + "," + system.position().zLightYears() + ") ly"), false);
                for (Universe.Planet planet : system.planets()) {
                    bodies++;
                    source.sendFeedback(() -> Text.literal("    Planet: " + planet.name()
                            + " | id=" + planet.id()
                            + " | size=" + planet.size()
                            + " | moons=" + planet.moons().size()
                            + " | seed=" + planet.seed()), false);
                    bodies += planet.moons().size();
                    for (Universe.Moon moon : planet.moons()) {
                        source.sendFeedback(() -> Text.literal("      Moon: " + moon.name()
                                + " | id=" + moon.id()
                                + " | seed=" + moon.seed()), false);
                    }
                }
            }
        }
        int bodyCount = bodies;
        source.sendFeedback(() -> Text.literal("Catalogue entries listed: " + bodyCount), false);
        return 1;
    }


    /**
     * Records first contact with the active prototype planet and each registered
     * surface region. Repeated ticks do not overwrite first-visit timestamps.
     */
    private static void trackExploration(ServerWorld world) {
        if (!World.OVERWORLD.equals(world.getRegistryKey())
                || !(world.getChunkManager().getChunkGenerator() instanceof SquarePlanetChunkGenerator)) {
            return;
        }

        Universe universe = UniverseSavedData.get(world).universe();
        Universe.Planet planet = universe.primaryPlanet();
        ExplorationProgressSavedData progressData = ExplorationProgressSavedData.get(world);
        long visitedAt = System.currentTimeMillis();

        for (ServerPlayerEntity player : world.getPlayers()) {
            BlockPos position = player.getBlockPos();
            PlanetLocalPosition local = PlanetCoordinateMapper.fromMinecraftBlock(
                    position.getX(), position.getY(), position.getZ(), planet.size()
            );
            PlanetGridAddress address = PlanetCoordinateMapper.addressOf(local);

            if (progressData.discoverBody(player.getUuid(), universe.id(), planet.id(), visitedAt)) {
                player.sendMessage(Text.literal("New discovery: " + planet.name()), false);
            }

            planet.regionAt(address).ifPresent(region -> {
                if (progressData.exploreRegion(player.getUuid(), universe.id(), region.id(), visitedAt)) {
                    player.sendMessage(Text.literal(
                            "New region explored: sector (" + address.sectorX() + "," + address.sectorZ()
                                    + "), region (" + address.regionX() + "," + address.regionZ() + ")"
                    ), false);
                }
            });
        }
    }

    private static int showUniverseDiscoveries(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        ExplorationProgress progress = ExplorationProgressSavedData.get(player.getServerWorld())
                .getProgress(player.getUuid(), universe.id());

        int totalBodies = 0;
        int discoveredBodies = 0;
        int totalRegions = 0;
        int exploredRegions = progress.exploredRegions().size();
        for (Universe.Galaxy galaxy : universe.galaxies()) {
            for (Universe.StarSystem system : galaxy.starSystems()) {
                for (Universe.Planet planet : system.planets()) {
                    totalBodies++;
                    if (progress.hasDiscoveredBody(planet.id())) {
                        discoveredBodies++;
                    }
                    for (Universe.Moon moon : planet.moons()) {
                        totalBodies++;
                        if (progress.hasDiscoveredBody(moon.id())) {
                            discoveredBodies++;
                        }
                    }
                    for (Universe.Sector sector : planet.sectors()) {
                        totalRegions += sector.regions().size();
                    }
                }
            }
        }

        int finalTotalBodies = totalBodies;
        int finalDiscoveredBodies = discoveredBodies;
        int finalTotalRegions = totalRegions;
        source.sendFeedback(() -> Text.literal(
                "Discovery journal | universe=" + universe.name()
                        + " | celestial-bodies=" + finalDiscoveredBodies + "/" + finalTotalBodies
                        + " | explored-regions=" + exploredRegions + "/" + finalTotalRegions
        ), false);
        return 1;
    }


    private static FloatingOriginSavedData getFloatingOriginData(ServerWorld world) {
        Universe universe = UniverseSavedData.get(world).universe();
        return FloatingOriginSavedData.get(world, universe);
    }

    private static int showOriginConfiguration(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        FloatingOriginSavedData saved = getFloatingOriginData(player.getServerWorld());
        OriginManager manager = saved.createManager();
        OriginTelemetry telemetry = saved.telemetry();
        source.sendFeedback(() -> Text.literal(
                "Floating-origin framework | blocks-per-light-year="
                        + CoordinateTransform.DEFAULT_BLOCKS_PER_LIGHT_YEAR
                        + " | recenter-threshold=" + manager.recenterThresholdBlocks()
                        + " blocks per axis | alignment-grid=" + manager.alignmentGridBlocks()
                        + " blocks | logical-position-preserving=true"
                        + " | world-repositioning=not-active"
        ), false);
        source.sendFeedback(() -> Text.literal(
                "Persistent frame | universe=" + saved.universeId()
                        + " | previews=" + telemetry.previewCount()
                        + " | max-axis-seen=" + String.format(Locale.ROOT, "%.3f", telemetry.maximumAxisOffsetBlocks())
                        + " | max-roundtrip-error=" + String.format(Locale.ROOT, "%.12f", telemetry.maximumRoundTripErrorBlocks())
                        + " blocks"
        ), false);
        source.sendFeedback(() -> Text.literal(
                "Use /ncs origin preview to record a safe coordinate-frame proposal. "
                        + "This diagnostic does not move entities, chunks or blocks."
        ), false);
        return 1;
    }

    private static int previewOriginRecenter(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        FloatingOriginSavedData saved = getFloatingOriginData(player.getServerWorld());
        OriginManager manager = saved.createManager();
        LocalSpacePosition localPosition = new LocalSpacePosition(
                player.getX(), player.getY(), player.getZ()
        );
        var plan = manager.previewRecenter(localPosition);
        OriginTelemetry telemetry = saved.recordPreview(
                player.getUuid(), localPosition, plan, System.currentTimeMillis()
        );

        if (plan.isEmpty()) {
            source.sendFeedback(() -> Text.literal(String.format(
                    Locale.ROOT,
                    "Origin preview | no shift required | local=(%.3f,%.3f,%.3f)"
                            + " | max-axis-offset=%.3f/%.0f blocks",
                    localPosition.x(), localPosition.y(), localPosition.z(),
                    localPosition.maximumAbsoluteComponent(), manager.recenterThresholdBlocks()
            )), false);
            source.sendFeedback(() -> Text.literal(String.format(
                    Locale.ROOT,
                    "Telemetry saved | preview-count=%d | roundtrip-error=%.12f blocks",
                    telemetry.previewCount(), telemetry.maximumRoundTripErrorBlocks()
            )), false);
            return 1;
        }

        OriginManager.RecenterPlan recenterPlan = plan.orElseThrow();
        UniversePosition preserved = recenterPlan.preservedUniversePosition();
        source.sendFeedback(() -> Text.literal(String.format(
                Locale.ROOT,
                "Origin preview | shift=(%.3f,%.3f,%.3f) blocks"
                        + " | new-local=(%.3f,%.3f,%.3f)"
                        + " | preserved-universe=(%.12f,%.12f,%.12f) ly",
                recenterPlan.localShift().x(), recenterPlan.localShift().y(), recenterPlan.localShift().z(),
                recenterPlan.referenceAfter().x(), recenterPlan.referenceAfter().y(), recenterPlan.referenceAfter().z(),
                preserved.xLightYears(), preserved.yLightYears(), preserved.zLightYears()
        )), false);
        source.sendFeedback(() -> Text.literal(String.format(
                Locale.ROOT,
                "Telemetry saved | preview-count=%d | max-axis-seen=%.3f"
                        + " | roundtrip-error=%.12f blocks",
                telemetry.previewCount(), telemetry.maximumAxisOffsetBlocks(),
                telemetry.maximumRoundTripErrorBlocks()
        )), false);
        source.sendFeedback(() -> Text.literal(
                "Preview only: no entities, chunks, blocks, velocity, passengers or player state were moved."
        ), false);
        return 1;
    }

    private static int captureOriginParticipants(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        if (!World.OVERWORLD.equals(world.getRegistryKey())) {
            source.sendError(Text.literal("Origin capture currently supports the Overworld only."));
            return 0;
        }

        FloatingOriginSavedData saved = getFloatingOriginData(world);
        ServerWorldRebaseCapture.Capture capture;
        try {
            capture = ServerWorldRebaseCapture.capture(world);
        } catch (IllegalStateException captureFailure) {
            source.sendError(Text.literal("Origin capture rejected: " + captureFailure.getMessage()));
            return 0;
        }

        source.sendFeedback(() -> Text.literal(
                "Server entity capture | dimension=" + capture.dimensionId()
                        + " | participants=" + capture.participants().size()
                        + " | players=" + capture.playerCount()
                        + " | mounted-participants=" + capture.mountedParticipantCount()
                        + " | server-thread=true"
        ), false);

        LocalSpacePosition referencePosition = new LocalSpacePosition(
                player.getX(), player.getY(), player.getZ()
        );
        OriginManager manager = saved.createManager();
        var framePlan = manager.previewRecenter(referencePosition);
        if (framePlan.isEmpty()) {
            source.sendFeedback(() -> Text.literal(
                    "Rebase preflight | no shift required | current frame remains active."
            ), false);
            source.sendFeedback(() -> Text.literal(
                    "Capture only: no entity, chunk, block or client state was changed."
            ), false);
            return 1;
        }

        RebaseBatchPlan batch;
        try {
            batch = RebaseCoordinator.prepare(
                    UUID.randomUUID(),
                    capture.capturedAtMillis(),
                    saved.transform(),
                    framePlan.orElseThrow(),
                    player.getUuid(),
                    capture.participants()
            );
        } catch (IllegalArgumentException | IllegalStateException planFailure) {
            source.sendError(Text.literal("Rebase preflight rejected: " + planFailure.getMessage()));
            return 0;
        }

        source.sendFeedback(() -> Text.literal(String.format(
                Locale.ROOT,
                "Rebase preflight | batch=%s | participants=%d"
                        + " | shift=(%.3f,%.3f,%.3f) blocks",
                batch.transactionId(),
                batch.participantsBefore().size(),
                batch.localShift().x(), batch.localShift().y(), batch.localShift().z()
        )), false);
        source.sendFeedback(() -> Text.literal(
                "Prepared only: no entities, chunks, blocks, velocity, passengers or clients were moved."
        ), false);
        return 1;
    }

    private static PlanetChunkManifestSavedData getPlanetChunkManifestData(ServerWorld world) {
        Universe universe = UniverseSavedData.get(world).universe();
        return PlanetChunkManifestSavedData.get(world, universe);
    }

    private static boolean requireOverworldStoragePlayer(ServerCommandSource source, ServerPlayerEntity player) {
        if (!World.OVERWORLD.equals(player.getServerWorld().getRegistryKey())) {
            source.sendError(Text.literal("Planet chunk manifest commands currently support the Overworld only."));
            return false;
        }
        return true;
    }

    private static int showPlanetChunkStorage(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        var planet = universe.primaryPlanet();
        var manifest = getPlanetChunkManifestData(player.getServerWorld()).manifest();
        source.sendFeedback(() -> Text.literal(
                "Planet chunk manifest | universe=" + universe.id()
                        + " | primary-planet=" + planet.name()
                        + " | chunks=" + manifest.countForPlanet(planet.id())
                        + " | all-planets=" + manifest.chunks().size()
                        + " | revision=" + manifest.revision()
                        + " | persisted=true | payload-archive=manual-snapshot"
        ), false);
        return 1;
    }

    private static PlanetChunkPayloadStore getPlanetChunkPayloadStore(ServerWorld world, UUID universeId) {
        var archiveRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky")
                .resolve("planet-chunks");
        return new PlanetChunkPayloadStore(archiveRoot, universeId);
    }

    private static PlanetChunkAddress getCurrentPlanetChunkAddress(
            ServerPlayerEntity player,
            Universe universe
    ) {
        BlockPos position = player.getBlockPos();
        int chunkX = Math.floorDiv(position.getX(), 16);
        int chunkZ = Math.floorDiv(position.getZ(), 16);
        return new PlanetChunkAddress(universe.id(), universe.primaryPlanet().id(), chunkX, chunkZ);
    }

    private static PlanetChunkSnapshotJournal getPlanetChunkSnapshotJournal(
            ServerWorld world,
            UUID universeId
    ) {
        var journalRoot = world.getServer().getSavePath(WorldSavePath.ROOT)
                .resolve("no-cubes-sky")
                .resolve("planet-chunks");
        return new PlanetChunkSnapshotJournal(journalRoot, universeId);
    }

    private static int snapshotCurrentPlanetChunk(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        try {
            byte[] compressedNbt = ServerWorldChunkPayloadCapture.capture(
                    world, address.chunkX(), address.chunkZ()
            );
            long capturedAtMillis = System.currentTimeMillis();
            String payloadSha256 = PlanetChunkSnapshotJournal.sha256Hex(compressedNbt);
            PlanetChunkSnapshotJournal journal = getPlanetChunkSnapshotJournal(world, universe.id());

            // Persist the intent first so a later recovery can reconcile the manifest after interruption.
            journal.writeIntent(new PlanetChunkSnapshotJournal.SnapshotRecord(
                    address,
                    address.chunkX(),
                    address.chunkZ(),
                    capturedAtMillis,
                    compressedNbt.length,
                    payloadSha256
            ));

            PlanetChunkPayloadStore store = getPlanetChunkPayloadStore(world, universe.id());
            PlanetChunkPayloadStore.Receipt receipt = store.save(
                    address,
                    address.chunkX(),
                    address.chunkZ(),
                    capturedAtMillis,
                    compressedNbt
            );
            PlanetChunkPayloadStore.StoredPayload persisted = store.load(address);
            if (!receipt.sha256().equals(payloadSha256)
                    || !persisted.sha256().equals(payloadSha256)
                    || persisted.capturedAtMillis() != capturedAtMillis
                    || persisted.compressedNbt().length != compressedNbt.length) {
                throw new IOException("Saved chunk payload does not match its write-ahead journal record.");
            }

            PlanetChunkManifestSavedData manifest = PlanetChunkManifestSavedData.get(world, universe);
            boolean newlyRegistered = manifest.register(address.planetId(), address.chunkX(), address.chunkZ());
            world.getServer().getOverworld().getPersistentStateManager().save();

            source.sendFeedback(() -> Text.literal(
                    "Chunk snapshot committed | planet=" + universe.primaryPlanet().name()
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | payload=" + receipt.payloadBytes() + " bytes"
                            + " | sha256=" + receipt.sha256()
                            + " | manifest=" + (newlyRegistered ? "registered-and-saved" : "already-registered")
                            + " | journal=retained-for-recovery"
                            + " | file=" + receipt.file()
            ), false);
            return 1;
        } catch (IOException | RuntimeException failure) {
            source.sendError(Text.literal(
                    "Chunk snapshot transaction interrupted. Its journal was retained when written; "
                            + "run /ncs storage recover after checking the archive. Cause: "
                            + failure.getMessage()
            ));
            return 0;
        }
    }

    private static int recoverCurrentPlanetChunkSnapshot(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        try {
            PlanetChunkSnapshotJournal journal = getPlanetChunkSnapshotJournal(world, universe.id());
            var recordResult = journal.read(address);
            if (recordResult.isEmpty()) {
                source.sendFeedback(() -> Text.literal(
                        "No snapshot journal record exists for chunk=("
                                + address.chunkX() + "," + address.chunkZ() + ")."
                ), false);
                return 1;
            }

            PlanetChunkSnapshotJournal.SnapshotRecord record = recordResult.orElseThrow();
            PlanetChunkPayloadStore.StoredPayload stored =
                    getPlanetChunkPayloadStore(world, universe.id()).load(address);
            if (stored.sourceChunkX() != record.sourceChunkX()
                    || stored.sourceChunkZ() != record.sourceChunkZ()
                    || stored.capturedAtMillis() != record.capturedAtMillis()
                    || stored.compressedNbt().length != record.payloadBytes()
                    || !stored.sha256().equals(record.payloadSha256())) {
                throw new IOException(
                        "Archived payload does not match the journal intent; manifest was not changed."
                );
            }

            PlanetChunkManifestSavedData manifest = PlanetChunkManifestSavedData.get(world, universe);
            boolean newlyRegistered = manifest.register(address.planetId(), address.chunkX(), address.chunkZ());
            world.getServer().getOverworld().getPersistentStateManager().save();

            source.sendFeedback(() -> Text.literal(
                    "Snapshot journal reconciled | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | sha256=" + record.payloadSha256()
                            + " | manifest=" + (newlyRegistered ? "re-registered-and-saved" : "already-consistent")
                            + " | journal=retained"
            ), false);
            return 1;
        } catch (IOException | RuntimeException failure) {
            source.sendError(Text.literal(
                    "Snapshot recovery stopped without changing the manifest: " + failure.getMessage()
            ));
            return 0;
        }
    }

    private static int verifyCurrentPlanetChunkSnapshot(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }

        ServerWorld world = player.getServerWorld();
        Universe universe = UniverseSavedData.get(world).universe();
        PlanetChunkAddress address = getCurrentPlanetChunkAddress(player, universe);
        try {
            PlanetChunkPayloadStore.StoredPayload stored =
                    getPlanetChunkPayloadStore(world, universe.id()).load(address);
            boolean registered = PlanetChunkManifestSavedData.get(world, universe)
                    .manifest()
                    .contains(address.planetId(), address.chunkX(), address.chunkZ());

            source.sendFeedback(() -> Text.literal(
                    "Chunk snapshot verified | planet=" + universe.primaryPlanet().name()
                            + " | chunk=(" + address.chunkX() + "," + address.chunkZ() + ")"
                            + " | payload=" + stored.compressedNbt().length + " bytes"
                            + " | file=" + stored.fileBytes() + " bytes"
                            + " | captured-at=" + stored.capturedAtMillis()
                            + " | sha256=" + stored.sha256()
                            + " | manifest-registered=" + registered
            ), false);
            return 1;
        } catch (IOException | RuntimeException failure) {
            source.sendError(Text.literal("Chunk snapshot verification failed: " + failure.getMessage()));
            return 0;
        }
    }

    private static int registerCurrentPlanetChunk(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        var planet = universe.primaryPlanet();
        BlockPos position = player.getBlockPos();
        int chunkX = Math.floorDiv(position.getX(), 16);
        int chunkZ = Math.floorDiv(position.getZ(), 16);
        PlanetChunkManifestSavedData saved = PlanetChunkManifestSavedData.get(player.getServerWorld(), universe);
        boolean added = saved.register(planet.id(), chunkX, chunkZ);
        source.sendFeedback(() -> Text.literal(
                (added ? "Registered" : "Already registered")
                        + " logical planet chunk | planet=" + planet.name()
                        + " | chunk=(" + chunkX + "," + chunkZ + ")"
                        + " | planet-chunks=" + saved.manifest().countForPlanet(planet.id())
                        + " | revision=" + saved.manifest().revision()
                        + " | payload-written=false"
        ), false);
        return 1;
    }

    private static int unregisterCurrentPlanetChunk(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Run this command in-game as a player."));
            return 0;
        }
        if (!requireOverworldStoragePlayer(source, player)) {
            return 0;
        }

        Universe universe = UniverseSavedData.get(player.getServerWorld()).universe();
        var planet = universe.primaryPlanet();
        BlockPos position = player.getBlockPos();
        int chunkX = Math.floorDiv(position.getX(), 16);
        int chunkZ = Math.floorDiv(position.getZ(), 16);
        PlanetChunkManifestSavedData saved = PlanetChunkManifestSavedData.get(player.getServerWorld(), universe);
        boolean removed = saved.unregister(planet.id(), chunkX, chunkZ);
        source.sendFeedback(() -> Text.literal(
                (removed ? "Unregistered" : "Not registered")
                        + " logical planet chunk | planet=" + planet.name()
                        + " | chunk=(" + chunkX + "," + chunkZ + ")"
                        + " | planet-chunks=" + saved.manifest().countForPlanet(planet.id())
                        + " | revision=" + saved.manifest().revision()
                        + " | vanilla-chunk-unchanged=true"
        ), false);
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
