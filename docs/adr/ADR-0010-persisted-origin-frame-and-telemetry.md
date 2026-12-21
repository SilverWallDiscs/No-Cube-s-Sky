# ADR-0010: Persisted floating-origin frame and preview telemetry

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

Version 0.10.0 introduced pure-Java coordinate conversion and recenter plans, but each diagnostic rebuilt the transform from defaults and discarded its measurements when the command ended. The floating-origin model needs a save-scoped coordinate anchor and precision history before any world mutation is attempted.

## Decision

- Persist one logical origin frame in the Overworld `PersistentState`, keyed by the persistent universe UUID.
- Save the universe-space origin, local-space origin, blocks-per-light-year scale, recenter threshold and alignment grid.
- Refuse to silently reuse an origin frame whose universe UUID does not match the current saved universe.
- Persist diagnostic telemetry for every `/ncs origin preview`: player UUID, timestamp, reference local position, planned local shift, projected post-shift reference, maximum axis offset seen and maximum round-trip error in blocks.
- Keep the origin frame immutable in this increment. Preview telemetry is not an applied transformation, and the command must state that it does not move world state.
- Store the logical frame and telemetry through the Overworld's `PersistentStateManager` so the data remains available regardless of current dimension.

## Consequences

- The initial logical coordinate frame survives normal save/restart and is not recreated on each command.
- Preview measurements can be inspected after a restart, supporting future threshold and precision tuning.
- Existing universe catalogue data and schema version 3 remain unchanged; the origin frame uses its own data key and data version 1.
- The actual chunk/block-coordinate mapping, entity translation, player orientation/velocity/flying-state preservation, passengers, projectiles and client synchronization are still not implemented.
- A future live-rebase transaction must update this frame only when every affected server-side object and client can be moved atomically.

## Alternatives considered

- **Recreate the frame on every command:** rejected because preview measurements and any future persisted offset would be lost.
- **Persist one global frame without a universe ID:** rejected because a save must detect mismatched or replaced universe catalogues rather than silently applying the wrong transform.
- **Apply preview plans directly to the saved frame:** rejected until the Minecraft world can be shifted consistently; changing only the transform would move every object's logical position without moving the objects.
