package dev.silverwall.nocubessky.coordinates;

import dev.silverwall.nocubessky.universe.Universe;
import dev.silverwall.nocubessky.universe.UniversePosition;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Overworld-persisted logical origin frame and preview telemetry.
 *
 * <p>The saved transform is a coordinate contract only. Saving it does not
 * translate Minecraft chunks, block positions, entities or player state.</p>
 */
public final class FloatingOriginSavedData extends PersistentState {
    private static final String STORAGE_KEY = "no_cubes_sky_floating_origin";
    private static final int DATA_VERSION = 1;

    private final UUID universeId;
    private final CoordinateTransform transform;
    private final double recenterThresholdBlocks;
    private final double alignmentGridBlocks;
    private OriginTelemetry telemetry;

    private FloatingOriginSavedData(
            UUID universeId,
            CoordinateTransform transform,
            double recenterThresholdBlocks,
            double alignmentGridBlocks,
            OriginTelemetry telemetry
    ) {
        this.universeId = Objects.requireNonNull(universeId, "universeId");
        this.transform = Objects.requireNonNull(transform, "transform");
        if (!Double.isFinite(recenterThresholdBlocks) || recenterThresholdBlocks <= 0.0) {
            throw new IllegalArgumentException("Recenter threshold must be finite and positive.");
        }
        if (!Double.isFinite(alignmentGridBlocks) || alignmentGridBlocks <= 0.0) {
            throw new IllegalArgumentException("Alignment grid must be finite and positive.");
        }
        this.recenterThresholdBlocks = recenterThresholdBlocks;
        this.alignmentGridBlocks = alignmentGridBlocks;
        this.telemetry = Objects.requireNonNull(telemetry, "telemetry");
    }

    public static FloatingOriginSavedData get(ServerWorld currentWorld, Universe universe) {
        Objects.requireNonNull(currentWorld, "currentWorld");
        Objects.requireNonNull(universe, "universe");
        ServerWorld overworld = currentWorld.getServer().getOverworld();
        FloatingOriginSavedData saved = overworld.getPersistentStateManager().getOrCreate(
                FloatingOriginSavedData::fromNbt,
                () -> createInitial(universe),
                STORAGE_KEY
        );
        if (!saved.universeId.equals(universe.id())) {
            throw new IllegalStateException(
                    "Saved floating-origin frame belongs to a different universe. "
                            + "Refusing to silently replace the coordinate frame."
            );
        }
        return saved;
    }

    private static FloatingOriginSavedData createInitial(Universe universe) {
        CoordinateTransform transform = new CoordinateTransform(
                universe.primaryPlanetUniversePosition(),
                LocalSpacePosition.ZERO,
                CoordinateTransform.DEFAULT_BLOCKS_PER_LIGHT_YEAR
        );
        FloatingOriginSavedData saved = new FloatingOriginSavedData(
                universe.id(),
                transform,
                OriginManager.DEFAULT_RECENTER_THRESHOLD_BLOCKS,
                OriginManager.DEFAULT_ALIGNMENT_GRID_BLOCKS,
                OriginTelemetry.empty()
        );
        saved.markDirty();
        return saved;
    }

    public UUID universeId() {
        return universeId;
    }

    public CoordinateTransform transform() {
        return transform;
    }

    public OriginTelemetry telemetry() {
        return telemetry;
    }

    public OriginManager createManager() {
        return new OriginManager(transform, recenterThresholdBlocks, alignmentGridBlocks);
    }

    public OriginTelemetry recordPreview(
            UUID playerId,
            LocalSpacePosition referencePosition,
            Optional<OriginManager.RecenterPlan> plan,
            long previewAtMillis
    ) {
        telemetry = telemetry.recordPreview(playerId, previewAtMillis, referencePosition, plan, transform);
        markDirty();
        return telemetry;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        nbt.putInt("data_version", DATA_VERSION);
        nbt.putUuid("universe_id", universeId);
        nbt.putDouble("universe_origin_x_ly", transform.universeOrigin().xLightYears());
        nbt.putDouble("universe_origin_y_ly", transform.universeOrigin().yLightYears());
        nbt.putDouble("universe_origin_z_ly", transform.universeOrigin().zLightYears());
        nbt.putDouble("local_origin_x", transform.localOrigin().x());
        nbt.putDouble("local_origin_y", transform.localOrigin().y());
        nbt.putDouble("local_origin_z", transform.localOrigin().z());
        nbt.putDouble("blocks_per_light_year", transform.blocksPerLightYear());
        nbt.putDouble("recenter_threshold_blocks", recenterThresholdBlocks);
        nbt.putDouble("alignment_grid_blocks", alignmentGridBlocks);

        nbt.putLong("preview_count", telemetry.previewCount());
        nbt.putLong("last_preview_at_ms", telemetry.lastPreviewAtMillis());
        nbt.putBoolean("has_preview", telemetry.previewCount() > 0L);
        if (telemetry.lastPreviewPlayer() != null) {
            nbt.putUuid("last_preview_player", telemetry.lastPreviewPlayer());
        }
        writeLocalPosition(nbt, "last_reference", telemetry.lastReferencePosition());
        writeLocalPosition(nbt, "last_shift", telemetry.lastPlannedShift());
        writeLocalPosition(nbt, "last_reference_after", telemetry.lastReferenceAfter());
        nbt.putDouble("maximum_axis_offset_blocks", telemetry.maximumAxisOffsetBlocks());
        nbt.putDouble("maximum_roundtrip_error_blocks", telemetry.maximumRoundTripErrorBlocks());
        return nbt;
    }

    private static FloatingOriginSavedData fromNbt(NbtCompound nbt) {
        int dataVersion = nbt.getInt("data_version");
        if (dataVersion != DATA_VERSION) {
            throw new IllegalStateException("Unsupported floating-origin data version: " + dataVersion);
        }
        if (!nbt.containsUuid("universe_id")) {
            throw new IllegalStateException("Missing universe identity in floating-origin data.");
        }

        CoordinateTransform transform = new CoordinateTransform(
                new UniversePosition(
                        nbt.getDouble("universe_origin_x_ly"),
                        nbt.getDouble("universe_origin_y_ly"),
                        nbt.getDouble("universe_origin_z_ly")
                ),
                new LocalSpacePosition(
                        nbt.getDouble("local_origin_x"),
                        nbt.getDouble("local_origin_y"),
                        nbt.getDouble("local_origin_z")
                ),
                nbt.getDouble("blocks_per_light_year")
        );

        boolean hasPreview = nbt.getBoolean("has_preview");
        UUID lastPlayer = hasPreview && nbt.containsUuid("last_preview_player")
                ? nbt.getUuid("last_preview_player")
                : null;
        if (hasPreview && lastPlayer == null) {
            throw new IllegalStateException("Missing player identity in floating-origin telemetry.");
        }
        OriginTelemetry telemetry = new OriginTelemetry(
                nbt.getLong("preview_count"),
                nbt.getLong("last_preview_at_ms"),
                lastPlayer,
                readLocalPosition(nbt, "last_reference"),
                readLocalPosition(nbt, "last_shift"),
                readLocalPosition(nbt, "last_reference_after"),
                nbt.getDouble("maximum_axis_offset_blocks"),
                nbt.getDouble("maximum_roundtrip_error_blocks")
        );
        return new FloatingOriginSavedData(
                nbt.getUuid("universe_id"),
                transform,
                nbt.getDouble("recenter_threshold_blocks"),
                nbt.getDouble("alignment_grid_blocks"),
                telemetry
        );
    }

    private static void writeLocalPosition(NbtCompound nbt, String prefix, LocalSpacePosition position) {
        nbt.putDouble(prefix + "_x", position.x());
        nbt.putDouble(prefix + "_y", position.y());
        nbt.putDouble(prefix + "_z", position.z());
    }

    private static LocalSpacePosition readLocalPosition(NbtCompound nbt, String prefix) {
        return new LocalSpacePosition(
                nbt.getDouble(prefix + "_x"),
                nbt.getDouble(prefix + "_y"),
                nbt.getDouble(prefix + "_z")
        );
    }
}
