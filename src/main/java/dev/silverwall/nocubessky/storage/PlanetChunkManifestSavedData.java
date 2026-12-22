package dev.silverwall.nocubessky.storage;

import dev.silverwall.nocubessky.universe.Universe;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Overworld-persisted manifest of logical planet chunks for one universe.
 *
 * <p>Only stable chunk identities are stored. Runtime Minecraft slots are
 * intentionally rebuilt; compressed NBT payloads are maintained by the separate
 * {@link PlanetChunkPayloadStore} archive.</p>
 */
public final class PlanetChunkManifestSavedData extends PersistentState {
    private static final String STORAGE_KEY = "no_cubes_sky_planet_chunk_manifest";
    private static final int DATA_VERSION = 1;

    private PlanetChunkManifest manifest;

    private PlanetChunkManifestSavedData(PlanetChunkManifest manifest) {
        this.manifest = Objects.requireNonNull(manifest, "manifest");
        markDirty();
    }

    public static PlanetChunkManifestSavedData get(ServerWorld currentWorld, Universe universe) {
        Objects.requireNonNull(currentWorld, "currentWorld");
        Objects.requireNonNull(universe, "universe");
        ServerWorld overworld = currentWorld.getServer().getOverworld();
        PlanetChunkManifestSavedData saved = overworld.getPersistentStateManager().getOrCreate(
                PlanetChunkManifestSavedData::fromNbt,
                () -> new PlanetChunkManifestSavedData(PlanetChunkManifest.empty(universe.id())),
                STORAGE_KEY
        );
        if (!saved.manifest.universeId().equals(universe.id())) {
            throw new IllegalStateException(
                    "Saved planet-chunk manifest belongs to a different universe. "
                            + "Refusing to overwrite chunk ownership metadata."
            );
        }
        return saved;
    }

    public PlanetChunkManifest manifest() {
        return manifest;
    }

    public boolean register(UUID planetId, int chunkX, int chunkZ) {
        PlanetChunkManifest updated = manifest.register(planetId, chunkX, chunkZ);
        if (updated == manifest) {
            return false;
        }
        manifest = updated;
        markDirty();
        return true;
    }

    public boolean unregister(UUID planetId, int chunkX, int chunkZ) {
        PlanetChunkManifest updated = manifest.unregister(planetId, chunkX, chunkZ);
        if (updated == manifest) {
            return false;
        }
        manifest = updated;
        markDirty();
        return true;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        nbt.putInt("data_version", DATA_VERSION);
        nbt.putUuid("universe_id", manifest.universeId());
        nbt.putLong("revision", manifest.revision());

        NbtList chunks = new NbtList();
        manifest.chunks().stream()
                .sorted((left, right) -> {
                    int planetOrder = left.planetId().toString().compareTo(right.planetId().toString());
                    if (planetOrder != 0) {
                        return planetOrder;
                    }
                    int xOrder = Integer.compare(left.chunkX(), right.chunkX());
                    return xOrder != 0 ? xOrder : Integer.compare(left.chunkZ(), right.chunkZ());
                })
                .forEach(address -> {
                    NbtCompound entry = new NbtCompound();
                    entry.putUuid("planet_id", address.planetId());
                    entry.putInt("chunk_x", address.chunkX());
                    entry.putInt("chunk_z", address.chunkZ());
                    chunks.add(entry);
                });
        nbt.put("chunks", chunks);
        return nbt;
    }

    private static PlanetChunkManifestSavedData fromNbt(NbtCompound nbt) {
        int dataVersion = nbt.getInt("data_version");
        if (dataVersion != DATA_VERSION) {
            throw new IllegalStateException("Unsupported planet-chunk manifest data version: " + dataVersion);
        }
        UUID universeId = requireUuid(nbt, "universe_id");
        long revision = nbt.getLong("revision");
        if (revision < 0L) {
            throw new IllegalStateException("Planet-chunk manifest revision must not be negative.");
        }

        Set<PlanetChunkAddress> addresses = new HashSet<>();
        NbtList chunks = nbt.getList("chunks", NbtElement.COMPOUND_TYPE);
        for (int index = 0; index < chunks.size(); index++) {
            NbtCompound entry = chunks.getCompound(index);
            PlanetChunkAddress address = new PlanetChunkAddress(
                    universeId,
                    requireUuid(entry, "planet_id"),
                    entry.getInt("chunk_x"),
                    entry.getInt("chunk_z")
            );
            if (!addresses.add(address)) {
                throw new IllegalStateException("Duplicate logical chunk address in saved manifest: " + address);
            }
        }
        return new PlanetChunkManifestSavedData(new PlanetChunkManifest(universeId, addresses, revision));
    }

    private static UUID requireUuid(NbtCompound nbt, String key) {
        if (!nbt.containsUuid(key)) {
            throw new IllegalStateException("Missing or invalid UUID in planet-chunk manifest: " + key);
        }
        return nbt.getUuid(key);
    }
}
