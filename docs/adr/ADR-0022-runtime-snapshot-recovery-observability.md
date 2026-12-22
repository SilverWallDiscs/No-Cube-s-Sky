# ADR-0022: Runtime observability for snapshot recovery

- Status: Accepted
- Version: 0.23.0

## Context

Snapshot recovery now streams journal scan and payload-verification outcomes through a bounded queue and applies a fixed number of outcomes per server tick. Until now, operators could see initial and final log messages, but could not inspect live progress while recovery was running.

## Decision

Add the read-only command `/ncs storage recovery`. It reports the active session's counters, worker activity, queue occupancy/capacity, and per-tick application limit. The command is available to players and server console. It does not perform filesystem I/O, wait for the worker, mutate the manifest, or force a save.

When no session is active, it explains that recovery is not currently running; the session is not retained after completion.

## Consequences

- Operators can observe whether recovery is progressing and whether the bounded queue is filling.
- The output exposes operational counters without coupling the command to worker internals.
- Manual tests remain necessary to validate live progress, back-pressure behavior, and completion messaging.
