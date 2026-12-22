# ADR-0017: Automatic startup reconciliation of chunk snapshot journals

- **Status:** Accepted
- **Date:** 2026-12-22
- **Related release:** 0.18.0

## Context

The 0.17.0 snapshot journal made each chunk snapshot transaction recoverable, but recovery was manual and limited to the player's current chunk. A server restart could therefore leave valid payloads and journal intents that had not yet been reconciled into the persistent logical chunk manifest.

## Decision

At ServerLifecycleEvents.SERVER_STARTED, scan the save's .snapshot-journal tree for the current universe. Enumerate planet UUID directories and canonical <chunkX>_<chunkZ>.txn filenames without following symbolic links. Validate each fixed-size journal record independently. For every valid record, load the external payload and compare its identity, source coordinates, capture timestamp, byte length and SHA-256 against the journal before registering the logical chunk.

Apply all valid registrations to the Overworld manifest and persist the PersistentStateManager once after the scan. Malformed journals and missing or mismatched payloads are logged and skipped individually; they do not prevent other valid records from being reconciled or the server from continuing startup.

## Consequences

- A valid, committed snapshot can repair a missing manifest entry automatically after restart.
- Recovery is idempotent because manifest registration is idempotent and retained journal records are read-only.
- Recovery never modifies the vanilla region store and never deserializes archived NBT into a live chunk.
- POI, entity-region data, live chunk remapping and full transactional restoration remain separate future work.
- In-game restart and abrupt-shutdown tests remain required before this phase can be closed.
