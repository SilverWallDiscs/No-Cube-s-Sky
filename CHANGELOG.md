# Changelog

All notable changes to No Cube's Sky are documented here.

## [0.2.0] - 2026-12-21

### Added
- Experimental 512x512 square-planet test session, centered on the player.
- Server-side north/south and east/west edge wrapping, including diagonal corners.
- `/ncs planet test`, `edge`, `status` and `exit` commands.
- Unit tests for boundaries, all four edges, corners, repeated wrapping and invalid coordinates.

### Changed
- CI now reads the MAJOR.MINOR.PATCH version from `gradle.properties` instead of hardcoding an artifact version.

## [0.1.0] - 2026-12-21

### Added
- Initial Fabric mod project for Minecraft 1.20.1 and Java 17.
- Separate common, client and dedicated-server entrypoints.
- `/ncs info` command for installation and version smoke tests.
- Strict MAJOR.MINOR.PATCH version parser and unit tests.
- Gradle build bootstrap and GitHub Actions build workflow.
