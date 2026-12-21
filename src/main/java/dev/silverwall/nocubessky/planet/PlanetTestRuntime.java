package dev.silverwall.nocubessky.planet;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Runtime-only sessions for testing square-planet edge wrapping.
 * Sessions are intentionally not persisted in this Phase 2 prototype.
 */
public final class PlanetTestRuntime {
    private static final Map<UUID, SquarePlanetBounds> ACTIVE_SESSIONS = new HashMap<>();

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
        ACTIVE_SESSIONS.put(player.getUuid(), bounds);
        return bounds;
    }

    public static Optional<SquarePlanetBounds> getBounds(ServerPlayerEntity player) {
        return Optional.ofNullable(ACTIVE_SESSIONS.get(player.getUuid()));
    }

    public static boolean exit(ServerPlayerEntity player) {
        return ACTIVE_SESSIONS.remove(player.getUuid()) != null;
    }

    private static void onEndWorldTick(ServerWorld world) {
        for (ServerPlayerEntity player : world.getPlayers()) {
            SquarePlanetBounds bounds = ACTIVE_SESSIONS.get(player.getUuid());
            if (bounds == null) continue;

            SquarePlanetBounds.WrappedPosition target = bounds.wrap(player.getX(), player.getZ());
            if (!target.didWrap()) continue;

            // Preserve height, facing and current velocity while the server wraps the player.
            Vec3d velocity = player.getVelocity();
            player.networkHandler.requestTeleport(
                    target.x(), player.getY(), target.z(), player.getYaw(), player.getPitch()
            );
            player.setVelocity(velocity);
        }
    }
}
