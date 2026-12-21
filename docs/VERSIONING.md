# Versioning policy

No Cube's Sky uses **MAJOR.MINOR.PATCH** version numbers.

- **MAJOR**: incompatible changes to saved universe data, world formats, APIs or configuration.
- **MINOR**: new functionality that remains compatible with the current save format and public interfaces.
- **PATCH**: backward-compatible fixes, corrections and small improvements.

While the project is pre-1.0.0:

- `0.MINOR.PATCH` communicates that the project is still in initial development.
- Increment MINOR when a roadmap phase adds a user-visible capability.
- Increment PATCH for fixes that do not add a new capability.
- Do not mark a roadmap phase complete merely because the code compiles.
- A release candidate must have a successful build, automated checks and documented in-game verification.

## Current version

**0.8.0** — minor release adding logical universe coordinates in light-years, AU-based planet/moon orbital offsets, planet-local X/Z wrapping, sector/region addressing, catalogue inspection commands, and data/schema version 3 migration. Manual save/reload and dedicated-server validation remain pending.

## Release checklist

- [ ] Update `mod_version` in `gradle.properties`.
- [ ] Keep the version in the build workflow artifact path/name in sync.
- [ ] Ensure `fabric.mod.json` expands the version from Gradle.
- [ ] Run `./gradlew build`.
- [ ] Verify the packaged JAR and SHA-256.
- [ ] Update `CHANGELOG.md`.
- [ ] Tag the release with the same version, prefixed by `v`.
