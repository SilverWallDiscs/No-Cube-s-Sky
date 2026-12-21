package dev.silverwall.nocubessky.universe;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Persistent, server-authoritative discovery journals for each player/universe pair.
 * The state is stored in the Overworld so dimensions share one journal.
 */
public final class ExplorationProgressSavedData extends PersistentState {
    private static final String STORAGE_KEY = "no_cubes_sky_exploration";
    private static final int DATA_VERSION = 1;

    private final Map<UUID, Map<UUID, ExplorationProgress>> progressByPlayer;

    private ExplorationProgressSavedData() {
        this(new HashMap<>());
    }

    private ExplorationProgressSavedData(Map<UUID, Map<UUID, ExplorationProgress>> progressByPlayer) {
        this.progressByPlayer = progressByPlayer;
    }

    public static ExplorationProgressSavedData get(ServerWorld currentWorld) {
        ServerWorld overworld = currentWorld.getServer().getOverworld();
        return overworld.getPersistentStateManager().getOrCreate(
                ExplorationProgressSavedData::fromNbt,
                ExplorationProgressSavedData::new,
                STORAGE_KEY
        );
    }

    public ExplorationProgress getProgress(UUID playerId, UUID universeId) {
        Map<UUID, ExplorationProgress> universes = progressByPlayer.get(playerId);
        if (universes == null) {
            return ExplorationProgress.empty(playerId, universeId);
        }
        return universes.getOrDefault(universeId, ExplorationProgress.empty(playerId, universeId));
    }

    public boolean discoverBody(UUID playerId, UUID universeId, UUID bodyId, long firstDiscoveredAtMillis) {
        return update(playerId, universeId,
                progress -> progress.discoverBody(bodyId, firstDiscoveredAtMillis));
    }

    public boolean exploreRegion(UUID playerId, UUID universeId, UUID regionId, long firstExploredAtMillis) {
        return update(playerId, universeId,
                progress -> progress.exploreRegion(regionId, firstExploredAtMillis));
    }

    private boolean update(
            UUID playerId,
            UUID universeId,
            UnaryOperator<ExplorationProgress> mutation
    ) {
        Map<UUID, ExplorationProgress> universes = progressByPlayer.computeIfAbsent(
                playerId, ignored -> new HashMap<>()
        );
        ExplorationProgress previous = universes.getOrDefault(
                universeId, ExplorationProgress.empty(playerId, universeId)
        );
        ExplorationProgress updated = mutation.apply(previous);
        if (updated == previous) {
            return false;
        }
        universes.put(universeId, updated);
        markDirty();
        return true;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        nbt.putInt("data_version", DATA_VERSION);
        NbtList players = new NbtList();
        for (Map.Entry<UUID, Map<UUID, ExplorationProgress>> playerEntry : progressByPlayer.entrySet()) {
            NbtCompound playerNbt = new NbtCompound();
            playerNbt.putUuid("player_id", playerEntry.getKey());
            NbtList universes = new NbtList();
            for (ExplorationProgress progress : playerEntry.getValue().values()) {
                NbtCompound universeNbt = new NbtCompound();
                universeNbt.putUuid("universe_id", progress.universeId());
                universeNbt.put("discovered_bodies", writeTimestamps(
                        progress.discoveredBodies(), "discovered_at_ms"
                ));
                universeNbt.put("explored_regions", writeTimestamps(
                        progress.exploredRegions(), "first_explored_at_ms"
                ));
                universes.add(universeNbt);
            }
            playerNbt.put("universes", universes);
            players.add(playerNbt);
        }
        nbt.put("players", players);
        return nbt;
    }

    private static ExplorationProgressSavedData fromNbt(NbtCompound nbt) {
        int dataVersion = nbt.getInt("data_version");
        if (dataVersion != DATA_VERSION) {
            throw new IllegalStateException("Unsupported exploration data version: " + dataVersion);
        }

        Map<UUID, Map<UUID, ExplorationProgress>> progressByPlayer = new HashMap<>();
        NbtList players = nbt.getList("players", NbtElement.COMPOUND_TYPE);
        for (int playerIndex = 0; playerIndex < players.size(); playerIndex++) {
            NbtCompound playerNbt = players.getCompound(playerIndex);
            UUID playerId = requireUuid(playerNbt, "player_id");
            Map<UUID, ExplorationProgress> universes = new HashMap<>();
            NbtList universeList = playerNbt.getList("universes", NbtElement.COMPOUND_TYPE);
            for (int universeIndex = 0; universeIndex < universeList.size(); universeIndex++) {
                NbtCompound universeNbt = universeList.getCompound(universeIndex);
                UUID universeId = requireUuid(universeNbt, "universe_id");
                ExplorationProgress progress = new ExplorationProgress(
                        playerId,
                        universeId,
                        readTimestamps(universeNbt.getList("discovered_bodies", NbtElement.COMPOUND_TYPE),
                                "discovered_at_ms"),
                        readTimestamps(universeNbt.getList("explored_regions", NbtElement.COMPOUND_TYPE),
                                "first_explored_at_ms")
                );
                universes.put(universeId, progress);
            }
            progressByPlayer.put(playerId, universes);
        }
        return new ExplorationProgressSavedData(progressByPlayer);
    }

    private static NbtList writeTimestamps(Map<UUID, Long> timestamps, String timestampKey) {
        NbtList list = new NbtList();
        for (Map.Entry<UUID, Long> entry : timestamps.entrySet()) {
            NbtCompound value = new NbtCompound();
            value.putUuid("id", entry.getKey());
            value.putLong(timestampKey, entry.getValue());
            list.add(value);
        }
        return list;
    }

    private static Map<UUID, Long> readTimestamps(NbtList list, String timestampKey) {
        Map<UUID, Long> timestamps = new HashMap<>();
        for (int index = 0; index < list.size(); index++) {
            NbtCompound value = list.getCompound(index);
            timestamps.put(requireUuid(value, "id"), value.getLong(timestampKey));
        }
        return timestamps;
    }

    private static UUID requireUuid(NbtCompound nbt, String key) {
        if (!nbt.containsUuid(key)) {
            throw new IllegalStateException("Missing or invalid UUID in exploration data: " + key);
        }
        return nbt.getUuid(key);
    }
}
