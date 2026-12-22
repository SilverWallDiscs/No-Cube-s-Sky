package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkSnapshotQueueTest {
    private static final UUID UNIVERSE =
            UUID.fromString("a0000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("b0000000-0000-0000-0000-000000000001");

    @Test
    void reservationsAreBoundedAndRejectDuplicateAddresses() {
        PlanetChunkSnapshotQueue queue = new PlanetChunkSnapshotQueue();
        PlanetChunkAddress first = new PlanetChunkAddress(UNIVERSE, PLANET, 0, 0);
        PlanetChunkAddress second = new PlanetChunkAddress(UNIVERSE, PLANET, 1, 0);
        PlanetChunkAddress third = new PlanetChunkAddress(UNIVERSE, PLANET, 2, 0);

        assertEquals(PlanetChunkSnapshotQueue.ReservationResult.RESERVED, queue.tryReserve(first));
        assertEquals(PlanetChunkSnapshotQueue.ReservationResult.ALREADY_PENDING, queue.tryReserve(first));
        assertEquals(PlanetChunkSnapshotQueue.ReservationResult.RESERVED, queue.tryReserve(second));
        assertEquals(PlanetChunkSnapshotQueue.ReservationResult.CAPACITY_REACHED, queue.tryReserve(third));
        assertEquals(2, queue.pendingCount());
        assertEquals(2, queue.capacity());
    }

    @Test
    void releasingReservationAllowsThatAddressToBeQueuedAgain() {
        PlanetChunkSnapshotQueue queue = new PlanetChunkSnapshotQueue();
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, -4, 8);

        assertEquals(PlanetChunkSnapshotQueue.ReservationResult.RESERVED, queue.tryReserve(address));
        assertTrue(queue.release(address));
        assertFalse(queue.release(address));
        assertFalse(queue.isPending(address));
        assertEquals(PlanetChunkSnapshotQueue.ReservationResult.RESERVED, queue.tryReserve(address));
    }

    @Test
    void differentLogicalPlanetsNeverShareReservations() {
        PlanetChunkSnapshotQueue queue = new PlanetChunkSnapshotQueue();
        PlanetChunkAddress first = new PlanetChunkAddress(UNIVERSE, PLANET, 3, 3);
        PlanetChunkAddress second = new PlanetChunkAddress(
                UNIVERSE, UUID.fromString("b0000000-0000-0000-0000-000000000002"), 3, 3
        );

        assertEquals(PlanetChunkSnapshotQueue.ReservationResult.RESERVED, queue.tryReserve(first));
        assertEquals(PlanetChunkSnapshotQueue.ReservationResult.RESERVED, queue.tryReserve(second));
        assertEquals(2, queue.pendingCount());
    }
}
