package dev.silverwall.nocubessky.storage;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Thread-safe bijective mapping between stable planet chunk identities and
 * temporary Minecraft chunk slots.
 *
 * <p>This is an in-memory coordination primitive, not a chunk data backend.
 * It prevents two logical chunks from claiming the same live slot and allows
 * a complete mapping to be replaced atomically after validation.</p>
 */
public final class PlanetChunkMappingIndex {
    private final Map<PlanetChunkAddress, PlanetChunkSlot> byAddress = new LinkedHashMap<>();
    private final Map<PlanetChunkSlot, PlanetChunkAddress> bySlot = new HashMap<>();
    private long revision;

    public synchronized long revision() {
        return revision;
    }

    public synchronized int size() {
        return byAddress.size();
    }

    public synchronized void bind(PlanetChunkAddress address, PlanetChunkSlot slot) {
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(slot, "slot");

        PlanetChunkSlot currentSlot = byAddress.get(address);
        if (currentSlot != null && !currentSlot.equals(slot)) {
            throw new IllegalStateException("Logical chunk is already bound to another Minecraft slot.");
        }
        PlanetChunkAddress currentAddress = bySlot.get(slot);
        if (currentAddress != null && !currentAddress.equals(address)) {
            throw new IllegalStateException("Minecraft slot is already occupied by another logical chunk.");
        }
        if (currentSlot == null) {
            byAddress.put(address, slot);
            bySlot.put(slot, address);
            revision++;
        }
    }

    /**
     * Removes a mapping only if it still matches the caller's expected slot.
     * This prevents a stale unload callback from releasing a slot reassigned
     * to a different logical chunk.
     */
    public synchronized boolean unbind(PlanetChunkAddress address, PlanetChunkSlot expectedSlot) {
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(expectedSlot, "expectedSlot");
        PlanetChunkSlot current = byAddress.get(address);
        if (!expectedSlot.equals(current)) {
            return false;
        }
        byAddress.remove(address);
        bySlot.remove(expectedSlot);
        revision++;
        return true;
    }

    public synchronized PlanetChunkSlot slotOf(PlanetChunkAddress address) {
        return byAddress.get(Objects.requireNonNull(address, "address"));
    }

    public synchronized PlanetChunkAddress addressAt(PlanetChunkSlot slot) {
        return bySlot.get(Objects.requireNonNull(slot, "slot"));
    }

    public synchronized Map<PlanetChunkAddress, PlanetChunkSlot> snapshot() {
        return Map.copyOf(byAddress);
    }

    /**
     * Atomically replaces the full active mapping. Validation is performed
     * before mutating either index, so collisions leave the previous mapping
     * and revision untouched.
     */
    public synchronized void replaceAll(Map<PlanetChunkAddress, PlanetChunkSlot> replacement) {
        Objects.requireNonNull(replacement, "replacement");
        Map<PlanetChunkSlot, PlanetChunkAddress> reverse = new HashMap<>();
        Map<PlanetChunkAddress, PlanetChunkSlot> forward = new LinkedHashMap<>();

        for (Map.Entry<PlanetChunkAddress, PlanetChunkSlot> entry : replacement.entrySet()) {
            PlanetChunkAddress address = Objects.requireNonNull(entry.getKey(), "address");
            PlanetChunkSlot slot = Objects.requireNonNull(entry.getValue(), "slot");
            PlanetChunkAddress previous = reverse.putIfAbsent(slot, address);
            if (previous != null && !previous.equals(address)) {
                throw new IllegalArgumentException("Replacement contains a Minecraft slot collision: " + slot);
            }
            forward.put(address, slot);
        }

        if (!byAddress.equals(forward)) {
            byAddress.clear();
            byAddress.putAll(forward);
            bySlot.clear();
            bySlot.putAll(reverse);
            revision++;
        }
    }
}
