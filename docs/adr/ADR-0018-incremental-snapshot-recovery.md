# ADR-0018: Incremental snapshot recovery on server ticks

- **Status:** Accepted
- **Date:** 2026-12-21
- **Related release:** 0.19.0

## Context

Release 0.18.0 scanned all retained snapshot journals and synchronously loaded and verified each referenced payload during the server-start callback. This was correct for recovery but could produce a long, concentrated startup stall when a save contains many large snapshots.

## Decision

Keep journal enumeration at server start, but convert payload verification and manifest reconciliation into a retained recovery session. Register the session when the server starts, then process at most one journal payload per ServerTickEvents.END_SERVER_TICK. The session stores a deterministic cursor and aggregate counters. It validates payload identity, source coordinates, capture timestamp, payload length and SHA-256 before registering a logical chunk.

The Overworld PersistentStateManager is explicitly saved once after the final record has been processed. If the server stops or the process fails before completion, retained journals remain available and the next server startup begins a fresh scan.

## Consequences

- Large archives no longer require every payload to be read in one startup callback.
- Recovery work is spread over server ticks, with a deliberate throughput limit of one payload per tick.
- A very large journal set can take a long time to complete; throughput tuning requires measurement and should remain configurable or bounded.
- Journal directory enumeration still happens during startup and is not yet streamed incrementally.
- Recovery still reconciles only the logical chunk manifest; it does not restore chunk NBT, POI or entity-region data, and does not replace vanilla region files.
- In-game restart, interrupted recovery and TPS measurements remain required before closing the phase.
