package dev.silverwall.nocubessky.planet;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Runtime-only sessions for the square-planet prototype.
 * The generated test terrain and sessions are not persistent in this phase.
 */
public final class PlanetTestRuntime {
    private static final long PLANET_SEED_SALT = 0x4E43535F504C414EL;
    private static final Map<UUID, PlanetSession> ACTIVE_SESSIONS = new HashMap<>();

    private PlanetTestRuntime() {
    }

    public static void initialize() {
        ServerTickEvents.END_WORLD_TICK.register(PlanetTestRuntime::onEndWorldTick);
        ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) -> ACTIVE_SESSIONS.remove(handler.getPlayer().getUuid())
        );
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ACTIVE_SESSIONS.clear());
    }

    public static SquarePlanetBounds enter(ServerPlayerEntity player) {
        SquarePlanetBounds bounds = SquarePlanetBounds.centeredAt(
                player.getX(), player.getZ(), SquarePlanetBounds.DEFAULT_TEST_SIZE
        );
        long seed = player.getServer().getOverworld().getSeed() ^ PLANET_SEED_SALT;
        ACTIVE_SESSIONS.put(player.getUuid(), new PlanetSession(bounds, seed));
        return bounds;
    }

    public static Optional<SquarePlanetBounds> getBounds(ServerPlayerEntity player) {
        return Optional.ofNullable(ACTIVE_SESSIONS.get(player.getUuid()))
                .map(session -> session.bounds);
    }

    public static boolean exit(ServerPlayerEntity player) {
        return ACTIVE_SESSIONS.remove(player.getUuid()) != null;
    }

    public static GenerationStartResult startTerrainGeneration(ServerPlayerEntity player) {
        PlanetSession session = ACTIVE_SESSIONS.get(player.getUuid());
        if (session == null) {
            return GenerationStartResult.NO_ACTIVE_SESSION;
        }
        if (session.generation != null) {
            return GenerationStartResult.ALREADY_RUNNING;
        }
        if (session.terrainGenerated) {
            return GenerationStartResult.ALREADY_GENERATED;
        }

        ServerWorld world = player.getServerWorld();
        if (!World.OVERWORLD.equals(world.getRegistryKey())) {
            return GenerationStartResult.OVERWORLD_ONLY;
        }
        if (session.bounds.size() % 16 != 0) {
            return GenerationStartResult.INVALID_SIZE;
        }

        int worldHeight = world.getTopY() - world.getBottomY();
        int baseY = world.getBottomY() + (worldHeight / 2);
        if (baseY + PeriodicPlanetTerrain.MAX_RELATIVE_HEIGHT >= world.getTopY() - 16) {
            return GenerationStartResult.INSUFFICIENT_HEIGHT;
        }

        session.baseY = baseY;
        session.generation = new GenerationTask(world, session.bounds, session.seed, baseY);
        return GenerationStartResult.STARTED;
    }

    public static String getBiomeDescription(ServerPlayerEntity player) {
        PlanetSession session = ACTIVE_SESSIONS.get(player.getUuid());
        if (session == null) {
            return "No active square-planet test. Run /ncs planet test first.";
        }

        SquarePlanetBounds.WrappedPosition wrapped = session.bounds.wrap(player.getX(), player.getZ());
        double localX = wrapped.x() - session.bounds.minX();
        double localZ = wrapped.z() - session.bounds.minZ();
        PeriodicPlanetBiomeSampler.Sample sample = PeriodicPlanetBiomeSampler.sample(
                localX, localZ, session.bounds.size(), session.seed
        );
        return String.format(
                java.util.Locale.ROOT,
                "%s | relative height=%d | temperature=%.2f | moisture=%.2f | local=(%.1f, %.1f)",
                sample.profile().displayName(), sample.surfaceHeight(),
                sample.temperature(), sample.moisture(), localX, localZ
        );
    }

    public static String getTerrainStatus(ServerPlayerEntity player) {
        PlanetSession session = ACTIVE_SESSIONS.get(player.getUuid());
        if (session == null) {
            return "no active planet test";
        }
        if (session.generation != null) {
            return "generating chunks " + session.generation.generatedChunks
                    + "/" + session.generation.chunks.size();
        }
        if (session.terrainGenerated) {
            return "generated (seed " + session.seed + ")";
        }
        return "not generated; use /ncs planet generate";
    }

    private static void onEndWorldTick(ServerWorld world) {
        for (ServerPlayerEntity player : world.getPlayers()) {
            PlanetSession session = ACTIVE_SESSIONS.get(player.getUuid());
            if (session == null) {
                continue;
            }

            if (session.generation != null && session.generation.world == world) {
                boolean completed = session.generation.generateNextChunk();
                if (completed) {
                    session.terrainGenerated = true;
                    session.generation = null;
                    int spawnY = PlanetTerrainChunkGenerator.getSpawnY(
                            session.bounds, session.seed, session.baseY
                    );
                    player.networkHandler.requestTeleport(
                            session.bounds.centerX(), spawnY, session.bounds.centerZ(),
                            player.getYaw(), player.getPitch()
                    );
                    player.setVelocity(Vec3d.ZERO);
                    player.sendMessage(Text.literal(
                            "Square-planet terrain generated: "
                                    + session.bounds.size() + "x" + session.bounds.size()
                                    + " blocks. Opposite edges use the same periodic terrain sampler."
                    ), false);
                } else if (session.generation.generatedChunks % 32 == 0) {
                    int completedChunks = session.generation.generatedChunks;
                    int totalChunks = session.generation.chunks.size();
                    player.sendMessage(Text.literal(
                            "Generating square-planet terrain: " + completedChunks + "/" + totalChunks + " chunks."
                    ), false);
                }
            }

            SquarePlanetBounds.WrappedPosition target = session.bounds.wrap(player.getX(), player.getZ());
            if (target.didWrap()) {
                // Preserve height, facing and current velocity while the server wraps the player.
                Vec3d velocity = player.getVelocity();
                player.networkHandler.requestTeleport(
                        target.x(), player.getY(), target.z(), player.getYaw(), player.getPitch()
                );
                player.setVelocity(velocity);
            }
        }
    }

    public enum GenerationStartResult {
        STARTED,
        NO_ACTIVE_SESSION,
        ALREADY_RUNNING,
        ALREADY_GENERATED,
        OVERWORLD_ONLY,
        INVALID_SIZE,
        INSUFFICIENT_HEIGHT
    }

    private static final class PlanetSession {
        private final SquarePlanetBounds bounds;
        private long seed;
        private int baseY;
        private boolean terrainGenerated;
        private GenerationTask generation;

        private PlanetSession(SquarePlanetBounds bounds, long seed) {
            this.bounds = bounds;
            this.seed = seed;
        }
    }

    private static final class GenerationTask {
        private final ServerWorld world;
        private final SquarePlanetBounds bounds;
        private final long seed;
        private final int baseY;
        private final List<ChunkCoordinate> chunks;
        private int generatedChunks;

        private GenerationTask(ServerWorld world, SquarePlanetBounds bounds, long seed, int baseY) {
            this.world = world;
            this.bounds = bounds;
            this.seed = seed;
            this.baseY = baseY;
            this.chunks = createChunkList(bounds);
        }

        private boolean generateNextChunk() {
            ChunkCoordinate coordinate = chunks.get(generatedChunks);
            PlanetTerrainChunkGenerator.generateChunk(
                    world, bounds, seed, baseY, coordinate.x, coordinate.z
            );
            generatedChunks++;
            return generatedChunks >= chunks.size();
        }

        private static List<ChunkCoordinate> createChunkList(SquarePlanetBounds bounds) {
            int minBlockX = (int) Math.floor(bounds.minX());
            int minBlockZ = (int) Math.floor(bounds.minZ());
            int maxBlockX = (int) Math.ceil(bounds.maxXExclusive()) - 1;
            int maxBlockZ = (int) Math.ceil(bounds.maxZExclusive()) - 1;
            int minChunkX = Math.floorDiv(minBlockX, 16);
            int minChunkZ = Math.floorDiv(minBlockZ, 16);
            int maxChunkX = Math.floorDiv(maxBlockX, 16);
            int maxChunkZ = Math.floorDiv(maxBlockZ, 16);

            List<ChunkCoordinate> result = new ArrayList<>();
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
                    result.add(new ChunkCoordinate(chunkX, chunkZ));
                }
            }
            return result;
        }
    }

    private record ChunkCoordinate(int x, int z) {
    }
}
