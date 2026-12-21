# ADR-0012: Read-only capture of active Overworld rebase participants

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

Version 0.12.0 defined immutable rebase participant snapshots and a pre-commit validator, but it did not connect those value objects to the live Minecraft server. The next step must prove that the model can capture real entity state without applying a partial or unsafe world shift.

## Decision

- Capture entities through `ServerWorld.iterateEntities()` only when the Minecraft server reports that the current thread is its server thread.
- Restrict the command-facing capture to the Overworld, where the persisted floating-origin frame is anchored.
- Capture each registered, non-removed entity's UUID, position, yaw/pitch, velocity, on-ground state, fall distance, fall-flying state, sprinting state, player flight permissions/state and vehicle/passenger UUIDs.
- Validate the captured entity set as a complete, reciprocal and acyclic mount graph using the same validator as rebase batch planning.
- Expose the operation through `/ncs origin capture`; if the reference player is beyond the recenter threshold, prepare a `RebaseBatchPlan` from that live capture.
- Keep capture and preflight read-only. Do not move entities or change the saved origin frame.

## Consequences

- The transaction model now consumes live snapshots from the server's active Overworld entity set.
- The command provides observable participant counts and confirms whether a rebase batch can be prepared from the current state.
- Only entities currently registered in the Overworld are included. Unloaded chunk entities, block entities, other dimensions, chunks, block state, client-side state and rollback are outside this capture.
- This increment does not apply a rebase. Chunk/block coordinate remapping and synchronization remain prerequisites.

## Alternatives considered

- **Capture only the invoking player:** rejected because riding entities and other active entities in the same world must be included in a future atomic shift.
- **Capture from an asynchronous thread:** rejected because entity state is mutable and must be read on the authoritative server thread.
- **Apply the batch after a successful capture:** rejected because chunks, blocks, unloaded entity storage and clients are not yet mapped to the new local frame.
