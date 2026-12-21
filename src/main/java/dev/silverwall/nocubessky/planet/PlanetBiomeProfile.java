package dev.silverwall.nocubessky.planet;

/** Surface profile selected from the planet's periodic climate fields. */
public enum PlanetBiomeProfile {
    OCEAN("Ocean"),
    GRASSLAND("Grassland"),
    DESERT("Desert"),
    TUNDRA("Tundra"),
    HIGHLANDS("Highlands"),
    WETLAND("Wetland");

    private final String displayName;

    PlanetBiomeProfile(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
