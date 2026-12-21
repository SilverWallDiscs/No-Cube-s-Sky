package dev.silverwall.nocubessky.coordinates;

import dev.silverwall.nocubessky.universe.UniversePosition;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RebaseCoordinatorTest {
    private static final UUID TRANSACTION_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID VEHICLE_ID = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID PLAYER_ID = UUID.fromString("30000000-0000-0000-0000-000000000001");
    private static final CoordinateTransform TRANSFORM = new CoordinateTransform(
            new UniversePosition(2.0, 0.5, -4.0),
            LocalSpacePosition.ZERO,
            CoordinateTransform.DEFAULT_BLOCKS_PER_LIGHT_YEAR
    );
    private static final LocalSpacePosition PLAYER_POSITION =
            new LocalSpacePosition(20_001.5, 128.0, -17_601.25);

    @Test
    void prepareTranslatesEveryParticipantAndPreservesAllOtherState() {
        OriginManager manager = OriginManager.createDefault(TRANSFORM);
        OriginManager.RecenterPlan framePlan = manager.previewRecenter(PLAYER_POSITION).orElseThrow();
        List<RebaseParticipantSnapshot> before = mountedPair();

        RebaseBatchPlan plan = RebaseCoordinator.prepare(
                TRANSACTION_ID, 1234L, TRANSFORM, framePlan, PLAYER_ID, before
        );

        assertEquals(2, plan.participantsBefore().size());
        assertEquals(2, plan.participantsAfter().size());
        for (RebaseParticipantSnapshot participant : before) {
            RebaseParticipantSnapshot translated = find(plan.participantsAfter(), participant.entityId());
            assertEquals(participant.withPosition(participant.position().add(framePlan.localShift())), translated);
        }
        assertEquals(PLAYER_POSITION.add(framePlan.localShift()), plan.referencePositionAfter());
        UniversePosition actual = plan.nextTransform().toUniverse(plan.referencePositionAfter());
        assertEquals(plan.preservedUniversePosition().xLightYears(), actual.xLightYears(), 1.0e-12);
        assertEquals(plan.preservedUniversePosition().yLightYears(), actual.yLightYears(), 1.0e-12);
        assertEquals(plan.preservedUniversePosition().zLightYears(), actual.zLightYears(), 1.0e-12);
    }

    @Test
    void prepareOrdersParticipantsDeterministicallyAndCopiesCollections() {
        OriginManager manager = OriginManager.createDefault(TRANSFORM);
        OriginManager.RecenterPlan framePlan = manager.previewRecenter(PLAYER_POSITION).orElseThrow();
        RebaseBatchPlan plan = RebaseCoordinator.prepare(
                TRANSACTION_ID, 1234L, TRANSFORM, framePlan, PLAYER_ID, mountedPair()
        );

        UUID firstExpected = PLAYER_ID.toString().compareTo(VEHICLE_ID.toString()) < 0
                ? PLAYER_ID : VEHICLE_ID;
        assertEquals(firstExpected, plan.participantsBefore().get(0).entityId());
        assertThrows(UnsupportedOperationException.class,
                () -> plan.participantsBefore().add(mountedPair().get(0)));
    }

    @Test
    void preCommitValidationAcceptsAnUnchangedParticipantGraph() {
        RebaseBatchPlan plan = preparedPlan();

        RebaseCoordinator.validateBeforeCommit(plan, TRANSFORM, mountedPair());
    }

    @Test
    void preCommitValidationRejectsAChangedPositionOrVelocity() {
        RebaseBatchPlan plan = preparedPlan();
        List<RebaseParticipantSnapshot> changed = new ArrayList<>(mountedPair());
        RebaseParticipantSnapshot player = find(changed, PLAYER_ID);
        changed.set(changed.indexOf(player), new RebaseParticipantSnapshot(
                player.entityId(),
                player.position().add(new LocalSpacePosition(0.25, 0.0, 0.0)),
                player.yawDegrees(),
                player.pitchDegrees(),
                new LocalSpacePosition(0.0, 0.0, 0.5),
                player.onGround(),
                player.fallDistance(),
                player.fallFlying(),
                player.player(),
                player.flying(),
                player.allowFlying(),
                player.sprinting(),
                player.vehicleId(),
                player.passengerIds()
        ));

        assertThrows(IllegalStateException.class,
                () -> RebaseCoordinator.validateBeforeCommit(plan, TRANSFORM, changed));
    }

    @Test
    void preCommitValidationRejectsAddedOrRemovedParticipants() {
        RebaseBatchPlan plan = preparedPlan();
        List<RebaseParticipantSnapshot> missing = List.of(find(mountedPair(), PLAYER_ID));
        assertThrows(IllegalStateException.class,
                () -> RebaseCoordinator.validateBeforeCommit(plan, TRANSFORM, missing));

        List<RebaseParticipantSnapshot> extra = new ArrayList<>(mountedPair());
        extra.add(new RebaseParticipantSnapshot(
                UUID.fromString("40000000-0000-0000-0000-000000000001"),
                new LocalSpacePosition(10.0, 65.0, 10.0),
                0.0f, 0.0f, LocalSpacePosition.ZERO, true, 0.0f, false,
                false, false, false, false, null, List.of()
        ));
        assertThrows(IllegalStateException.class,
                () -> RebaseCoordinator.validateBeforeCommit(plan, TRANSFORM, extra));
    }

    @Test
    void preCommitValidationRejectsAChangedOriginFrame() {
        RebaseBatchPlan plan = preparedPlan();
        CoordinateTransform changed = new CoordinateTransform(
                new UniversePosition(3.0, 0.5, -4.0),
                LocalSpacePosition.ZERO,
                CoordinateTransform.DEFAULT_BLOCKS_PER_LIGHT_YEAR
        );

        assertThrows(IllegalStateException.class,
                () -> RebaseCoordinator.validateBeforeCommit(plan, changed, mountedPair()));
    }

    @Test
    void prepareRejectsIncompletePassengerGraphsAndReferenceMismatches() {
        OriginManager manager = OriginManager.createDefault(TRANSFORM);
        OriginManager.RecenterPlan framePlan = manager.previewRecenter(PLAYER_POSITION).orElseThrow();
        RebaseParticipantSnapshot player = find(mountedPair(), PLAYER_ID);

        assertThrows(IllegalArgumentException.class, () -> RebaseCoordinator.prepare(
                TRANSACTION_ID, 1234L, TRANSFORM, framePlan, PLAYER_ID, List.of(player)
        ));
        assertThrows(IllegalArgumentException.class, () -> RebaseCoordinator.prepare(
                TRANSACTION_ID, 1234L, TRANSFORM, framePlan, VEHICLE_ID, mountedPair()
        ));
    }

    @Test
    void snapshotRejectsInvalidFlightAndFallState() {
        assertThrows(IllegalArgumentException.class, () -> new RebaseParticipantSnapshot(
                PLAYER_ID, PLAYER_POSITION, 0.0f, 0.0f, LocalSpacePosition.ZERO,
                false, 0.0f, false, true, true, false, false, VEHICLE_ID, List.of()
        ));
        assertThrows(IllegalArgumentException.class, () -> new RebaseParticipantSnapshot(
                PLAYER_ID, PLAYER_POSITION, 0.0f, 0.0f, LocalSpacePosition.ZERO,
                false, Float.NaN, false, true, false, false, false, VEHICLE_ID, List.of()
        ));
    }

    @Test
    void translatedSnapshotKeepsRotationVelocityFlightAndMountState() {
        RebaseParticipantSnapshot player = find(mountedPair(), PLAYER_ID);
        RebaseParticipantSnapshot moved = player.withPosition(
                player.position().add(new LocalSpacePosition(-1024.0, 0.0, 1024.0))
        );

        assertEquals(player.yawDegrees(), moved.yawDegrees());
        assertEquals(player.pitchDegrees(), moved.pitchDegrees());
        assertEquals(player.velocity(), moved.velocity());
        assertEquals(player.onGround(), moved.onGround());
        assertEquals(player.fallDistance(), moved.fallDistance());
        assertEquals(player.fallFlying(), moved.fallFlying());
        assertEquals(player.flying(), moved.flying());
        assertEquals(player.allowFlying(), moved.allowFlying());
        assertEquals(player.sprinting(), moved.sprinting());
        assertEquals(player.vehicleId(), moved.vehicleId());
        assertEquals(player.passengerIds(), moved.passengerIds());
        assertNotEquals(player.position(), moved.position());
        assertTrue(moved.player());
    }

    private static RebaseBatchPlan preparedPlan() {
        OriginManager manager = OriginManager.createDefault(TRANSFORM);
        OriginManager.RecenterPlan framePlan = manager.previewRecenter(PLAYER_POSITION).orElseThrow();
        return RebaseCoordinator.prepare(
                TRANSACTION_ID, 1234L, TRANSFORM, framePlan, PLAYER_ID, mountedPair()
        );
    }

    private static List<RebaseParticipantSnapshot> mountedPair() {
        RebaseParticipantSnapshot vehicle = new RebaseParticipantSnapshot(
                VEHICLE_ID,
                new LocalSpacePosition(20_000.5, 127.0, -17_600.25),
                35.0f,
                0.0f,
                new LocalSpacePosition(0.1, 0.0, 0.2),
                false,
                1.5f,
                false,
                false,
                false,
                false,
                false,
                null,
                List.of(PLAYER_ID)
        );
        RebaseParticipantSnapshot player = new RebaseParticipantSnapshot(
                PLAYER_ID,
                PLAYER_POSITION,
                91.0f,
                -12.0f,
                new LocalSpacePosition(0.25, -0.1, 0.5),
                false,
                2.75f,
                true,
                true,
                true,
                true,
                true,
                VEHICLE_ID,
                List.of()
        );
        return List.of(player, vehicle);
    }

    private static RebaseParticipantSnapshot find(
            List<RebaseParticipantSnapshot> participants,
            UUID entityId
    ) {
        return participants.stream()
                .filter(participant -> participant.entityId().equals(entityId))
                .findFirst()
                .orElseThrow();
    }
}
