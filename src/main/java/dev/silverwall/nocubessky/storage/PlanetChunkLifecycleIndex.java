package dev.silverwall.nocubessky.storage;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Runtime-only adapter between real server chunk lifecycle events and the
 * logical-identity/temporary-slot mapping index.
 *
 * <p>The current prototype deliberately maps the primary planet's logical
 * coordinates to the same Minecraft chunk coordinates. It tracks residency
 * only: it does not remap chunks, load payloads, or persist chunk data.</p>
 */
public final class PlanetChunkLifecycleIndex {
    private final UUID universeId;
    private final UUID planetId;
    private final PlanetChunkMappingIndex mappings = new PlanetChunkMappingIndex();

    public PlanetChunkLifecycleIndex(UUID universeId, UUID planetId) {
        this.universeId = Objects.requireNonNull(universeId, "universeId");
        this.planetId = Objects.requireNonNull(planetId, "planetId");
    }

    public boolean onChunkLoaded(int logicalChunkX, int logicalChunkZ, int slotX, int slotZ) {
        PlanetChunkAddress address = address(logicalChunkX, logicalChunkZ);
        PlanetChunkSlot slot = new PlanetChunkSlot(slotX, slotZ);
        boolean newMapping = mappings.slotOf(address) == null;
        mappings.bind(address, slot);
        return newMapping;
    }

    /** Removes a binding only when the unload callback still matches its expected slot. */
    public boolean onChunkUnloaded(int logicalChunkX, int logicalChunkZ, int expectedSlotX, int expectedSlotZ) {
        return mappings.unbind(
                address(logicalChunkX, logicalChunkZ),
                new PlanetChunkSlot(expectedSlotX, expectedSlotZ)
        );
    }

    public int activeChunkCount() {
        return mappings.size();
    }

    public long revision() {
        return mappings.revision();
    }

    public Map<PlanetChunkAddress, PlanetChunkSlot> snapshot() {
        return mappings.snapshot();
    }

    public UUID universeId() {
        return universeId;
    }

    public UUID planetId() {
        return planetId;
    }

    private PlanetChunkAddress address(int chunkX, int chunkZ) {
        return new PlanetChunkAddress(universeId, planetId, chunkX, chunkZ);
    }
}
