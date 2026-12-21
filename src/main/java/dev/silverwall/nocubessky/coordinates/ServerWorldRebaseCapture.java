package dev.silverwall.nocubessky.coordinates;

import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerAbilities;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Captures the entities currently registered in one ServerWorld.
 *
 * <p>Capture is read-only and must run on the Minecraft server thread. It is
 * deliberately limited to entities known to this ServerWorld; it does not
 * include unloaded chunk entities, block entities, chunks or block state.</p>
 */
public final class ServerWorldRebaseCapture {
    private ServerWorldRebaseCapture() {
    }

    public static Capture capture(ServerWorld world) {
        Objects.requireNonNull(world, "world");
        if (!world.getServer().isOnThread()) {
            throw new IllegalStateException("Server-world rebase capture must run on the server thread.");
        }

        List<RebaseParticipantSnapshot> participants = new ArrayList<>();
        for (Entity entity : world.iterateEntities()) {
            if (entity.isRemoved()) {
                continue;
            }
            participants.add(snapshot(entity));
        }
        participants.sort(Comparator.comparing(snapshot -> snapshot.entityId().toString()));

        try {
            RebaseCoordinator.indexAndValidateParticipants(participants);
        } catch (IllegalArgumentException invalidGraph) {
            throw new IllegalStateException(
                    "The active ServerWorld entity set has an incomplete or invalid vehicle/passenger graph.",
                    invalidGraph
            );
        }

        return new Capture(world.getRegistryKey().getValue(), System.currentTimeMillis(), participants);
    }

    private static RebaseParticipantSnapshot snapshot(Entity entity) {
        Vec3d velocity = entity.getVelocity();
        Entity vehicle = entity.getVehicle();
        PlayerAbilities abilities = entity instanceof PlayerEntity player ? player.getAbilities() : null;

        return new RebaseParticipantSnapshot(
                entity.getUuid(),
                new LocalSpacePosition(entity.getX(), entity.getY(), entity.getZ()),
                entity.getYaw(),
                entity.getPitch(),
                new LocalSpacePosition(velocity.x, velocity.y, velocity.z),
                entity.isOnGround(),
                entity.fallDistance,
                entity instanceof LivingEntity living && living.isFallFlying(),
                entity instanceof PlayerEntity,
                abilities != null && abilities.flying,
                abilities != null && abilities.allowFlying,
                entity.isSprinting(),
                vehicle == null ? null : vehicle.getUuid(),
                entity.getPassengerList().stream().map(Entity::getUuid).toList()
        );
    }

    public record Capture(
            Identifier dimensionId,
            long capturedAtMillis,
            List<RebaseParticipantSnapshot> participants
    ) {
        public Capture {
            Objects.requireNonNull(dimensionId, "dimensionId");
            Objects.requireNonNull(participants, "participants");
            if (capturedAtMillis < 0L) {
                throw new IllegalArgumentException("Capture timestamp must not be negative.");
            }
            participants = List.copyOf(participants);
            if (participants.isEmpty()) {
                throw new IllegalArgumentException("A server-world capture cannot be empty.");
            }
            RebaseCoordinator.indexAndValidateParticipants(participants);
        }

        public long playerCount() {
            return participants.stream().filter(RebaseParticipantSnapshot::player).count();
        }

        public long mountedParticipantCount() {
            return participants.stream()
                    .filter(participant -> participant.vehicleId() != null || !participant.passengerIds().isEmpty())
                    .count();
        }
    }
}
