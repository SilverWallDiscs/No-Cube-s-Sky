package dev.silverwall.nocubessky.universe;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import dev.silverwall.nocubessky.NoCubesSky;
import dev.silverwall.nocubessky.worldgen.SquarePlanetChunkGenerator;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.PersistentState;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * World-persistent root catalogue for No Cube's Sky.
 *
 * <p>The state is stored through the Overworld's PersistentStateManager so
 * there is one catalogue per Minecraft save, not one per dimension.</p>
 */
public final class UniverseSavedData extends PersistentState {
    private static final String STORAGE_KEY = "no_cubes_sky_universe";
    private static final int DATA_VERSION = UniverseMigration.CURRENT_DATA_VERSION;

    private final Universe universe;

    UniverseSavedData(Universe universe) {
        this.universe = universe;
        markDirty();
    }

    public static UniverseSavedData get(ServerWorld currentWorld) {
        ServerWorld overworld = currentWorld.getServer().getOverworld();
        long worldSeed = overworld.getSeed();
        long activePlanetSeed = getActivePlanetSeed(overworld, worldSeed);
        UniverseSavedData data = overworld.getPersistentStateManager().getOrCreate(
                nbt -> fromNbt(nbt, activePlanetSeed),
                () -> new UniverseSavedData(Universe.createPrototype(worldSeed, activePlanetSeed)),
                STORAGE_KEY
        );

        if (data.universe.primaryPlanet().seed() != activePlanetSeed) {
            NoCubesSky.LOGGER.warn(
                    "Stored primary planet seed ({}) does not match the active ChunkGenerator seed ({}). "
                            + "Keeping the saved seed to avoid silently changing existing terrain.",
                    data.universe.primaryPlanet().seed(),
                    activePlanetSeed
            );
        }
        return data;
    }

    private static long getActivePlanetSeed(ServerWorld overworld, long worldSeed) {
        ChunkGenerator generator = overworld.getChunkManager().getChunkGenerator();
        if (generator instanceof SquarePlanetChunkGenerator planetGenerator) {
            return planetGenerator.getPlanetSeed();
        }
        return Universe.defaultPlanetSeed(worldSeed);
    }

    public Universe universe() {
        return universe;
    }

    public boolean matchesActivePlanetSeed(long activePlanetSeed) {
        return universe.primaryPlanet().seed() == activePlanetSeed;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        nbt.putInt("data_version", DATA_VERSION);
        nbt.putUuid("universe_id", universe.id());
        nbt.putString("name", universe.name());
        nbt.putLong("seed", universe.seed());
        nbt.putInt("schema_version", universe.schemaVersion());

        NbtList galaxies = new NbtList();
        for (Universe.Galaxy galaxy : universe.galaxies()) {
            galaxies.add(writeGalaxy(galaxy));
        }
        nbt.put("galaxies", galaxies);
        return nbt;
    }

    static UniverseSavedData fromNbt(NbtCompound nbt, long activePlanetSeed) {
        int dataVersion = nbt.getInt("data_version");
        List<Universe.Galaxy> galaxies = new ArrayList<>();
        NbtList galaxyList = nbt.getList("galaxies", NbtElement.COMPOUND_TYPE);
        for (int index = 0; index < galaxyList.size(); index++) {
            galaxies.add(readGalaxy(galaxyList.getCompound(index)));
        }
        Universe universe = new Universe(
                requireUuid(nbt, "universe_id"),
                nbt.getString("name"),
                nbt.getLong("seed"),
                nbt.getInt("schema_version"),
                galaxies
        );

        UniverseMigration.MigrationResult migration =
                UniverseMigration.migrate(universe, dataVersion, activePlanetSeed);
        if (migration.migrated()) {
            NoCubesSky.LOGGER.info(
                    "Migrated saved universe catalogue to data version {} and linked the primary planet seed to worldgen.",
                    DATA_VERSION
            );
        }
        return new UniverseSavedData(migration.universe());
    }

    private static NbtCompound writeGalaxy(Universe.Galaxy galaxy) {
        NbtCompound nbt = new NbtCompound();
        nbt.putUuid("id", galaxy.id());
        nbt.putString("name", galaxy.name());
        writePosition(nbt, galaxy.position());
        NbtList systems = new NbtList();
        for (Universe.StarSystem system : galaxy.starSystems()) {
            systems.add(writeSystem(system));
        }
        nbt.put("star_systems", systems);
        return nbt;
    }

    private static Universe.Galaxy readGalaxy(NbtCompound nbt) {
        List<Universe.StarSystem> systems = new ArrayList<>();
        NbtList list = nbt.getList("star_systems", NbtElement.COMPOUND_TYPE);
        for (int index = 0; index < list.size(); index++) {
            systems.add(readSystem(list.getCompound(index)));
        }
        return new Universe.Galaxy(
                requireUuid(nbt, "id"),
                nbt.getString("name"),
                readPosition(nbt),
                systems
        );
    }

    private static NbtCompound writeSystem(Universe.StarSystem system) {
        NbtCompound nbt = new NbtCompound();
        nbt.putUuid("id", system.id());
        nbt.putString("name", system.name());
        writePosition(nbt, system.position());
        nbt.put("primary_star", writeStar(system.primaryStar()));
        NbtList planets = new NbtList();
        for (Universe.Planet planet : system.planets()) {
            planets.add(writePlanet(planet));
        }
        nbt.put("planets", planets);
        return nbt;
    }

    private static Universe.StarSystem readSystem(NbtCompound nbt) {
        List<Universe.Planet> planets = new ArrayList<>();
        NbtList list = nbt.getList("planets", NbtElement.COMPOUND_TYPE);
        for (int index = 0; index < list.size(); index++) {
            planets.add(readPlanet(list.getCompound(index)));
        }
        return new Universe.StarSystem(
                requireUuid(nbt, "id"),
                nbt.getString("name"),
                readPosition(nbt),
                readStar(nbt.getCompound("primary_star")),
                planets
        );
    }

    private static void writePosition(NbtCompound nbt, UniversePosition position) {
        nbt.putDouble("position_x_ly", position.xLightYears());
        nbt.putDouble("position_y_ly", position.yLightYears());
        nbt.putDouble("position_z_ly", position.zLightYears());
    }

    /**
     * Version 1/2 catalogues did not store spatial coordinates. Missing fields
     * deliberately migrate to the origin rather than inventing world positions.
     */
    private static UniversePosition readPosition(NbtCompound nbt) {
        if (!nbt.contains("position_x_ly")
                && !nbt.contains("position_y_ly")
                && !nbt.contains("position_z_ly")) {
            return UniversePosition.ORIGIN;
        }
        return new UniversePosition(
                nbt.getDouble("position_x_ly"),
                nbt.getDouble("position_y_ly"),
                nbt.getDouble("position_z_ly")
        );
    }

    private static NbtCompound writeStar(Universe.Star star) {
        NbtCompound nbt = new NbtCompound();
        nbt.putUuid("id", star.id());
        nbt.putString("name", star.name());
        nbt.putDouble("relative_mass", star.relativeMass());
        return nbt;
    }

    private static Universe.Star readStar(NbtCompound nbt) {
        return new Universe.Star(
                requireUuid(nbt, "id"),
                nbt.getString("name"),
                nbt.getDouble("relative_mass")
        );
    }

    private static NbtCompound writePlanet(Universe.Planet planet) {
        NbtCompound nbt = new NbtCompound();
        nbt.putUuid("id", planet.id());
        nbt.putString("name", planet.name());
        nbt.putLong("seed", planet.seed());
        nbt.putInt("size", planet.size());
        nbt.putString("generator_profile", planet.generatorProfile());
        nbt.put("orbit", writeOrbit(planet.orbit()));

        NbtList moons = new NbtList();
        for (Universe.Moon moon : planet.moons()) {
            moons.add(writeMoon(moon));
        }
        nbt.put("moons", moons);

        NbtList sectors = new NbtList();
        for (Universe.Sector sector : planet.sectors()) {
            sectors.add(writeSector(sector));
        }
        nbt.put("sectors", sectors);
        return nbt;
    }

    private static Universe.Planet readPlanet(NbtCompound nbt) {
        List<Universe.Moon> moons = new ArrayList<>();
        NbtList moonList = nbt.getList("moons", NbtElement.COMPOUND_TYPE);
        for (int index = 0; index < moonList.size(); index++) {
            moons.add(readMoon(moonList.getCompound(index)));
        }

        List<Universe.Sector> sectors = new ArrayList<>();
        NbtList sectorList = nbt.getList("sectors", NbtElement.COMPOUND_TYPE);
        for (int index = 0; index < sectorList.size(); index++) {
            sectors.add(readSector(sectorList.getCompound(index)));
        }

        return new Universe.Planet(
                requireUuid(nbt, "id"),
                nbt.getString("name"),
                nbt.getLong("seed"),
                nbt.getInt("size"),
                nbt.getString("generator_profile"),
                readOrbit(nbt.getCompound("orbit")),
                moons,
                sectors
        );
    }

    private static NbtCompound writeMoon(Universe.Moon moon) {
        NbtCompound nbt = new NbtCompound();
        nbt.putUuid("id", moon.id());
        nbt.putString("name", moon.name());
        nbt.putLong("seed", moon.seed());
        nbt.put("orbit", writeOrbit(moon.orbit()));
        return nbt;
    }

    private static Universe.Moon readMoon(NbtCompound nbt) {
        return new Universe.Moon(
                requireUuid(nbt, "id"),
                nbt.getString("name"),
                nbt.getLong("seed"),
                readOrbit(nbt.getCompound("orbit"))
        );
    }

    private static NbtCompound writeOrbit(Universe.Orbit orbit) {
        NbtCompound nbt = new NbtCompound();
        nbt.putDouble("semi_major_axis", orbit.semiMajorAxis());
        nbt.putDouble("eccentricity", orbit.eccentricity());
        nbt.putDouble("inclination_radians", orbit.inclinationRadians());
        nbt.putDouble("phase_radians", orbit.phaseRadians());
        return nbt;
    }

    private static Universe.Orbit readOrbit(NbtCompound nbt) {
        return new Universe.Orbit(
                nbt.getDouble("semi_major_axis"),
                nbt.getDouble("eccentricity"),
                nbt.getDouble("inclination_radians"),
                nbt.getDouble("phase_radians")
        );
    }

    private static NbtCompound writeSector(Universe.Sector sector) {
        NbtCompound nbt = new NbtCompound();
        nbt.putUuid("id", sector.id());
        nbt.putInt("grid_x", sector.gridX());
        nbt.putInt("grid_z", sector.gridZ());
        NbtList regions = new NbtList();
        for (Universe.Region region : sector.regions()) {
            NbtCompound regionNbt = new NbtCompound();
            regionNbt.putUuid("id", region.id());
            regionNbt.putInt("grid_x", region.gridX());
            regionNbt.putInt("grid_z", region.gridZ());
            regionNbt.putInt("generator_version", region.generatorVersion());
            regions.add(regionNbt);
        }
        nbt.put("regions", regions);
        return nbt;
    }

    private static Universe.Sector readSector(NbtCompound nbt) {
        List<Universe.Region> regions = new ArrayList<>();
        NbtList list = nbt.getList("regions", NbtElement.COMPOUND_TYPE);
        for (int index = 0; index < list.size(); index++) {
            NbtCompound region = list.getCompound(index);
            regions.add(new Universe.Region(
                    requireUuid(region, "id"),
                    region.getInt("grid_x"),
                    region.getInt("grid_z"),
                    region.getInt("generator_version")
            ));
        }
        return new Universe.Sector(
                requireUuid(nbt, "id"),
                nbt.getInt("grid_x"),
                nbt.getInt("grid_z"),
                regions
        );
    }

    private static UUID requireUuid(NbtCompound nbt, String key) {
        if (!nbt.containsUuid(key)) {
            throw new IllegalStateException("Missing or invalid UUID in No Cube's Sky universe data: " + key);
        }
        return nbt.getUuid(key);
    }
}
