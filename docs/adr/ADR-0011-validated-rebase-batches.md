# ADR-0011: Validated floating-origin rebase batches

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

Versions 0.10.0 and 0.11.0 introduced mathematical coordinate-frame changes, a persisted logical origin frame and preview telemetry. A live rebase cannot safely move only the reference player: all affected entities, vehicles, passengers and projectiles must remain coherent, and the logical frame must not change if the captured world state becomes stale before the operation commits.

## Decision

- Represent every future rebase participant with an immutable snapshot containing identity, position, rotation, velocity, on-ground/fall state, fall-flying state, player flight permissions/state, sprinting state and vehicle/passenger identities.
- Prepare one immutable batch with before/after snapshots for every participant. The planned translation changes positions only; all other captured state must remain unchanged at the value-object level.
- Require the reference participant to match the OriginManager.RecenterPlan reference position.
- Validate mounted-entity relationships as a complete, reciprocal and acyclic graph. A referenced vehicle or passenger that is absent from the batch is a preparation error.
- Provide a pre-commit validation pass that rejects a changed origin frame, participant identity set, participant state or mount graph.
- Keep batch preparation and validation free of Minecraft world mutation. The transaction is not committed and does not move chunks, blocks, entities or clients in this increment.

## Consequences

- A future runtime integration has a concrete immutable contract for capturing and validating the objects it intends to move.
- Rotation, velocity, fall/flight state and mounted relationships are explicit invariants rather than assumptions.
- Entity additions, removals, movement, velocity changes or mount changes between preparation and commit invalidate the prepared batch.
- The implementation still needs a server-thread capture/apply strategy, chunk/block storage remapping, client synchronization, rollback, and in-game multiplayer validation before live recentring is enabled.

## Alternatives considered

- **Move only the command's player:** rejected because vehicles, passengers and nearby moving entities would be left behind.
- **Translate entities without a pre-commit snapshot check:** rejected because the world may change between planning and application.
- **Commit the logical frame before moving world state:** rejected because it would make universe positions inconsistent if any participant failed to move.
- **Treat a successful pure-Java plan as a completed world rebase:** rejected because it does not mutate Minecraft state.
