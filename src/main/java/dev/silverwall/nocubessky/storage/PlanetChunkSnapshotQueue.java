package dev.silverwall.nocubessky.storage;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Server-thread-owned reservation set for automatic unload snapshots.
 * Reservations bound retained compressed payloads and prevent duplicate commits.
 */
public final class PlanetChunkSnapshotQueue {
    public static final int MAX_PENDING_SNAPSHOTS = 2;

    private final Set<PlanetChunkAddress> pending = new HashSet<>();

    public ReservationResult tryReserve(PlanetChunkAddress address) {
        Objects.requireNonNull(address, "address");
        if (pending.contains(address)) {
            return ReservationResult.ALREADY_PENDING;
        }
        if (pending.size() >= MAX_PENDING_SNAPSHOTS) {
            return ReservationResult.CAPACITY_REACHED;
        }
        pending.add(address);
        return ReservationResult.RESERVED;
    }

    public boolean release(PlanetChunkAddress address) {
        Objects.requireNonNull(address, "address");
        return pending.remove(address);
    }

    public boolean isPending(PlanetChunkAddress address) {
        Objects.requireNonNull(address, "address");
        return pending.contains(address);
    }

    public int pendingCount() {
        return pending.size();
    }

    public int capacity() {
        return MAX_PENDING_SNAPSHOTS;
    }

    public enum ReservationResult {
        RESERVED,
        ALREADY_PENDING,
        CAPACITY_REACHED
    }
}
