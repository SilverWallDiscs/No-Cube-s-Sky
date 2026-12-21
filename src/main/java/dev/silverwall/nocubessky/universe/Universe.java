package dev.silverwall.nocubessky.universe;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import dev.silverwall.nocubessky.coordinates.PlanetGridAddress;

/**
 * Immutable logical universe catalogue. Coordinates and scales in this model are
 * independent of Minecraft BlockPos values.
 */
public record Universe(UUID id, String name, long seed, int schemaVersion, List<Galaxy> galaxies) {
    public static final int CURRENT_SCHEMA_VERSION = 3;

    public Universe {
        Objects.requireNonNull(id, "id");
        name = requireName(name, "universe");
        if (schemaVersion < 1) {
            throw new IllegalArgumentException("Universe schema version must be positive.");
        }
        galaxies = List.copyOf(Objects.requireNonNull(galaxies, "galaxies"));
        if (galaxies.isEmpty()) {
            throw new IllegalArgumentException("A universe must contain at least one galaxy.");
        }
    }

    public static long defaultPlanetSeed(long worldSeed) {
        long universeSeed = deriveSeed(worldSeed, "universe");
        String planetPath = "galaxy/prototype/system/prototype/planet/prototype";
        return deriveSeed(universeSeed, planetPath);
    }

    public static Universe createPrototype(long worldSeed) {
        return createPrototype(worldSeed, defaultPlanetSeed(worldSeed));
    }

    /**
     * Creates the prototype catalogue while using the supplied seed as the
     * actual terrain seed configured by the active native ChunkGenerator.
     */
    public static Universe createPrototype(long worldSeed, long primaryPlanetSeed) {
        long universeSeed = deriveSeed(worldSeed, "universe");
        UUID universeId = stableId(worldSeed, "universe");

        String galaxyPath = "galaxy/prototype";
        String systemPath = galaxyPath + "/system/prototype";
        String starPath = systemPath + "/star/primary";
        String planetPath = systemPath + "/planet/prototype";
        String moonPath = planetPath + "/moon/prototype";

        List<Region> initialRegions = new ArrayList<>();
        int regionsPerAxis = 256 / 64;
        for (int regionX = 0; regionX < regionsPerAxis; regionX++) {
            for (int regionZ = 0; regionZ < regionsPerAxis; regionZ++) {
                String regionPath = planetPath + "/sector/0,0/region/" + regionX + "," + regionZ;
                initialRegions.add(new Region(
                        stableId(worldSeed, regionPath),
                        regionX,
                        regionZ,
                        1
                ));
            }
        }
        Sector initialSector = new Sector(
                stableId(worldSeed, planetPath + "/sector/0,0"),
                0,
                0,
                initialRegions
        );

        long planetSeed = primaryPlanetSeed;
        Moon moon = new Moon(
                stableId(worldSeed, moonPath),
                "Prototype Moon",
                deriveSeed(planetSeed, moonPath),
                new Orbit(0.00257, 0.0549, 0.089, 0.0)
        );
        Planet planet = new Planet(
                stableId(worldSeed, planetPath),
                "Prototype Planet",
                planetSeed,
                256,
                "periodic_surface",
                new Orbit(1.0, 0.0167, 0.0, 0.0),
                List.of(moon),
                List.of(initialSector)
        );

        Star star = new Star(stableId(worldSeed, starPath), "Prototype Star", 1.0);
        StarSystem system = new StarSystem(
                stableId(worldSeed, systemPath),
                "Prototype System",
                star,
                List.of(planet)
        );
        Galaxy galaxy = new Galaxy(
                stableId(worldSeed, galaxyPath),
                "Prototype Galaxy",
                List.of(system)
        );
        return new Universe(
                universeId,
                "No Cube's Sky Universe",
                universeSeed,
                CURRENT_SCHEMA_VERSION,
                List.of(galaxy)
        );
    }

    public Galaxy primaryGalaxy() {
        return galaxies.get(0);
    }

    public StarSystem primarySystem() {
        return primaryGalaxy().starSystems().get(0);
    }

    public Planet primaryPlanet() {
        return primarySystem().planets().get(0);
    }

    /**
     * Resolves the primary planet's logical universe position from the galaxy,
     * star-system and orbital coordinate frames. The result is measured in light-years.
     */
    public UniversePosition primaryPlanetUniversePosition() {
        return primaryGalaxy().position()
                .add(primarySystem().position())
                .add(primaryPlanet().orbit().offsetFromFocus());
    }

    public UniversePosition primaryMoonUniversePosition() {
        if (primaryPlanet().moons().isEmpty()) {
            throw new IllegalStateException("The primary planet has no moon.");
        }
        Universe.Moon moon = primaryPlanet().moons().get(0);
        return primaryPlanetUniversePosition().add(moon.orbit().offsetFromFocus());
    }

    /**
     * Returns a copy whose primary planet seed matches the active chunk generator.
     * Stable object identities and the universe seed are intentionally preserved.
     */
    public Universe withPrimaryPlanetSeed(long planetSeed) {
        Planet currentPlanet = primaryPlanet();
        if (currentPlanet.seed() == planetSeed && schemaVersion == CURRENT_SCHEMA_VERSION) {
            return this;
        }

        Planet updatedPlanet = new Planet(
                currentPlanet.id(),
                currentPlanet.name(),
                planetSeed,
                currentPlanet.size(),
                currentPlanet.generatorProfile(),
                currentPlanet.orbit(),
                currentPlanet.moons(),
                currentPlanet.sectors()
        );

        StarSystem currentSystem = primarySystem();
        List<Planet> planets = new ArrayList<>(currentSystem.planets());
        planets.set(0, updatedPlanet);
        StarSystem updatedSystem = new StarSystem(
                currentSystem.id(),
                currentSystem.name(),
                currentSystem.position(),
                currentSystem.primaryStar(),
                planets
        );

        Galaxy currentGalaxy = primaryGalaxy();
        List<StarSystem> systems = new ArrayList<>(currentGalaxy.starSystems());
        systems.set(0, updatedSystem);
        Galaxy updatedGalaxy = new Galaxy(
                currentGalaxy.id(),
                currentGalaxy.name(),
                currentGalaxy.position(),
                systems
        );

        List<Galaxy> updatedGalaxies = new ArrayList<>(galaxies);
        updatedGalaxies.set(0, updatedGalaxy);
        return new Universe(
                id,
                name,
                seed,
                CURRENT_SCHEMA_VERSION,
                updatedGalaxies
        );
    }

    public static UUID stableId(long seed, String path) {
        String value = "no-cubes-sky:" + seed + ":" + requireName(path, "identity path");
        return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));
    }

    public static long deriveSeed(long seed, String path) {
        byte[] bytes = requireName(path, "seed path").getBytes(StandardCharsets.UTF_8);
        long hash = seed ^ 0xcbf29ce484222325L;
        for (byte value : bytes) {
            hash ^= value & 0xffL;
            hash *= 0x100000001b3L;
        }
        hash ^= hash >>> 30;
        hash *= 0xbf58476d1ce4e5b9L;
        hash ^= hash >>> 27;
        hash *= 0x94d049bb133111ebL;
        return hash ^ (hash >>> 31);
    }

    private static String requireName(String value, String field) {
        Objects.requireNonNull(value, field);
        String normalized = value.trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(field + " must not be blank.");
        }
        return normalized;
    }

    public record Galaxy(UUID id, String name, UniversePosition position, List<StarSystem> starSystems) {
        public Galaxy(UUID id, String name, List<StarSystem> starSystems) {
            this(id, name, UniversePosition.ORIGIN, starSystems);
        }

        public Galaxy {
            Objects.requireNonNull(id, "id");
            name = requireName(name, "galaxy");
            Objects.requireNonNull(position, "position");
            starSystems = List.copyOf(Objects.requireNonNull(starSystems, "starSystems"));
            if (starSystems.isEmpty()) {
                throw new IllegalArgumentException("A galaxy must contain at least one star system.");
            }
        }
    }

    public record StarSystem(
            UUID id,
            String name,
            UniversePosition position,
            Star primaryStar,
            List<Planet> planets
    ) {
        public StarSystem(UUID id, String name, Star primaryStar, List<Planet> planets) {
            this(id, name, UniversePosition.ORIGIN, primaryStar, planets);
        }

        public StarSystem {
            Objects.requireNonNull(id, "id");
            name = requireName(name, "star system");
            Objects.requireNonNull(position, "position");
            Objects.requireNonNull(primaryStar, "primaryStar");
            planets = List.copyOf(Objects.requireNonNull(planets, "planets"));
            if (planets.isEmpty()) {
                throw new IllegalArgumentException("A star system must contain at least one planet.");
            }
        }
    }

    public record Star(UUID id, String name, double relativeMass) {
        public Star {
            Objects.requireNonNull(id, "id");
            name = requireName(name, "star");
            if (!Double.isFinite(relativeMass) || relativeMass <= 0.0) {
                throw new IllegalArgumentException("Star relative mass must be finite and greater than zero.");
            }
        }
    }

    public record Planet(
            UUID id,
            String name,
            long seed,
            int size,
            String generatorProfile,
            Orbit orbit,
            List<Moon> moons,
            List<Sector> sectors
    ) {
        public Planet {
            Objects.requireNonNull(id, "id");
            name = requireName(name, "planet");
            if (size < 64 || size > 4096 || size % 16 != 0) {
                throw new IllegalArgumentException("Planet size must be a multiple of 16 between 64 and 4096.");
            }
            generatorProfile = requireName(generatorProfile, "generator profile");
            Objects.requireNonNull(orbit, "orbit");
            moons = List.copyOf(Objects.requireNonNull(moons, "moons"));
            sectors = List.copyOf(Objects.requireNonNull(sectors, "sectors"));
        }

        /**
         * Resolves a registered region from a canonical planet grid address.
         * Sector coordinates are global; region coordinates are local to a sector.
         */
        public Optional<Region> regionAt(PlanetGridAddress address) {
            Objects.requireNonNull(address, "address");
            for (Sector sector : sectors) {
                if (sector.gridX() != address.sectorX() || sector.gridZ() != address.sectorZ()) {
                    continue;
                }
                for (Region region : sector.regions()) {
                    if (region.gridX() == address.regionX() && region.gridZ() == address.regionZ()) {
                        return Optional.of(region);
                    }
                }
            }
            return Optional.empty();
        }
    }

    public record Moon(UUID id, String name, long seed, Orbit orbit) {
        public Moon {
            Objects.requireNonNull(id, "id");
            name = requireName(name, "moon");
            Objects.requireNonNull(orbit, "orbit");
        }
    }

    /**
     * Orbital values use astronomical units (AU). Phase is the true-anomaly
     * angle in the local X/Z orbital plane; inclination rotates the plane around X.
     */
    public record Orbit(
            double semiMajorAxis,
            double eccentricity,
            double inclinationRadians,
            double phaseRadians
    ) {
        public Orbit {
            if (!Double.isFinite(semiMajorAxis) || semiMajorAxis <= 0.0) {
                throw new IllegalArgumentException("Semi-major axis must be finite and positive.");
            }
            if (!Double.isFinite(eccentricity) || eccentricity < 0.0 || eccentricity >= 1.0) {
                throw new IllegalArgumentException("Orbit eccentricity must be in [0, 1).");
            }
            if (!Double.isFinite(inclinationRadians) || !Double.isFinite(phaseRadians)) {
                throw new IllegalArgumentException("Orbit angles must be finite.");
            }
        }

        public UniversePosition offsetFromFocus() {
            double radiusAu = semiMajorAxis * (1.0 - eccentricity * eccentricity)
                    / (1.0 + eccentricity * Math.cos(phaseRadians));
            double planarX = radiusAu * Math.cos(phaseRadians);
            double planarZ = radiusAu * Math.sin(phaseRadians);
            double xAu = planarX;
            double yAu = planarZ * Math.sin(inclinationRadians);
            double zAu = planarZ * Math.cos(inclinationRadians);
            return UniversePosition.fromAstronomicalUnits(xAu, yAu, zAu);
        }
    }

    public record Sector(UUID id, int gridX, int gridZ, List<Region> regions) {
        public Sector {
            Objects.requireNonNull(id, "id");
            regions = List.copyOf(Objects.requireNonNull(regions, "regions"));
        }
    }

    public record Region(UUID id, int gridX, int gridZ, int generatorVersion) {
        public Region {
            Objects.requireNonNull(id, "id");
            if (generatorVersion < 1) {
                throw new IllegalArgumentException("Region generator version must be positive.");
            }
        }
    }
}
