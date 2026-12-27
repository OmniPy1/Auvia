# Background autonomy and cross-device continuity

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Keep appropriate work progressing with visible limits and reliable stop semantics.

## Scheduling contract

| Work | Placement | Loss of eligibility |
| --- | --- | --- |
| Visible chat and push to talk | Screen or live session coroutine | Stop capture and preserve draft |
| Deferred indexing or sync | Unique WorkManager request with network, battery and storage constraints | Resume from journal when scheduled, no exact deadline |
| User-visible eligible ongoing media | Matching foreground-service type, permissions and visible notification | End on timeout or restriction and checkpoint |
| Extended research or multi-device workflow | Explicitly authorized durable backend queue and leased workers | Pause on expired lease, grant, funds or unavailable approval |

Process death, dismissal from Recents and force-stop differ. Do not promise local progress after force-stop. Reconcile after user relaunch. OEM battery controls, Doze and quotas may delay work. Do not request blanket exemptions. If notification permission is denied show pending work in-app and avoid unattended work that depends on timely alerts. Never restart microphone capture at boot. A cloud job can continue independently only if delegated in advance. It cannot read a disconnected phone’s private files.

## Autonomous Operations Safety Layer

Level 0 suggests only. Level 1 prepares local drafts. Level 2 executes the exact approved step. Level 3 permits time-limited recurring low-risk work under a named account, destination, resource set and ceiling. Require fresh confirmation for irreversible, sensitive, financial, permission-expanding or new external communication actions. No unlimited level. Enforce maximum tokens, tools, bytes, concurrency, runtime, energy and currency across children. Stop on unknown prices for paid work.

Use a transactional outbox, expiring leases, monotonic fencing tokens, heartbeats and versioned checkpoints. A checkpoint records completed steps, input revisions, reservation, pending receipt and cursor without credentials. Back off transient safe retries with jitter and a deadline. On repeated failures open a circuit per account and adapter, then probe with a harmless read. Emergency stop advances a stop epoch, cancels queued work, requests active cancellation, denies new effects and reconciles outstanding receipts. Show local stop and remote acknowledgement separately. Remote leases expire without renewal. Never promise recall of an accepted effect.

## F48 · Durable background jobs

**APPROVED REQUIREMENT** · Leave a task, return to progress and approve a pending step.

**PROPOSED** · Phase 11

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Scheduler owns placements and depends on journal, WorkManager and optional backend. |
| Permission and boundary | Require explicit remote delegation. Notifications contain opaque IDs. |
| Offline and failure handling | Checkpoint offline. Revalidate grant, deadline and resource when resumed. |
| Performance | Coalesce work and yield under quota pressure. |
| Test and acceptance gate | Kill the process, force-stop, reopen and replay the outbox. No duplicate verified effect or false continuous-running claim. |
| RESEARCH REQUIRED | Which backend region and queue guarantee are affordable? |

## F49 · Autonomous Operations Safety Layer

**APPROVED REQUIREMENT** · Choose autonomy, set limits and inspect remaining spend.

**PROPOSED** · Phase 11

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Budget ledger owns reservations. Depends on gateway and current consent. |
| Permission and boundary | A child may consume only a reserved share. Reapprove expansions. |
| Offline and failure handling | Unavailable remote budget authority blocks new paid work. |
| Performance | Reserve atomically before fan-out and release unused allocation. |
| Test and acceptance gate | Race two workers against one remaining allowance. Only one can spend it. |
| RESEARCH REQUIRED | What daily defaults should apply? |

## F50 · Circuit breakers and emergency stop

**APPROVED REQUIREMENT** · Stop an account, task tree or all operations and see pending effects.

**PROPOSED** · Phase 11

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Controller owns stop epochs and depends on worker leases and receipts. |
| Permission and boundary | Local stop stays accessible. Require owner reauthorization to restart. |
| Offline and failure handling | Stop locally and mark remote stop pending until confirmed. |
| Performance | Prioritize cancellation over normal queues. |
| Test and acceptance gate | Disconnect during a remote write and stop. Show pending until receipt reconciliation and reject stale leases. |
| RESEARCH REQUIRED | What maximum remote lease duration is acceptable? |

## F51 · Cross-device continuity

**APPROVED REQUIREMENT** · Hand off a draft, selected model or checkpoint to an enrolled device.

**PROPOSED** · Phase 11

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Session service owns cursors and depends on sync, device registry and lease transfer. |
| Permission and boundary | New device unlock and fresh grant evaluation. No raw tokens or live microphone transfer. |
| Offline and failure handling | Keep independent drafts and reconcile before taking writer ownership. |
| Performance | Sync deltas and lazy-load heavy attachments. |
| Test and acceptance gate | Resume on a tablet while the phone reconnects. Only one holder can dispatch and unsupported choices prompt review. |
| RESEARCH REQUIRED | Which state should remain device-local? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Reliability And Recovery](RELIABILITY-AND-RECOVERY.md) · [Command Centers](COMMAND-CENTERS.md) · [Android Platform](../research/ANDROID-PLATFORM.md)
