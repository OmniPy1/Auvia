# Personal Command Center and Mission Control

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Separate starting work from supervising active and historical operations.

Home presents the active account, private or hosted route, resume cards, pinned tools and budget summary. Mission Control opens from the same navigation shell and exposes the task graph, approvals, activity, access history and recovery. Redact notifications and revalidate deep links. Use text and icons for waiting, uncertain, blocked, complete and stopped states. Replay reconstructs observable events and receipts, excluding private model reasoning and secrets.

## F52 · Personal Command Center

**APPROVED REQUIREMENT** · Start chat, choose a model, find recent work and inspect privacy.

**PROPOSED** · Phase 04

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Home projection depends on session and feature availability. User owns pins. |
| Permission and boundary | Show only unlocked workspace items. |
| Offline and failure handling | Load local recents and date cached budgets. |
| Performance | Lazy-load previews. |
| Test and acceptance gate | Switch workspaces. No previous pin, thumbnail or draft remains. |
| RESEARCH REQUIRED | Which actions deserve primary placement? |

## F53 · Mission Control

**APPROVED REQUIREMENT** · Inspect a task tree, approvals, evidence and stop controls.

**PROPOSED** · Phase 08

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Supervisor reads journal and owner-scoped receipts. |
| Permission and boundary | Only owners approve. Recheck every deep link. |
| Offline and failure handling | Present cached state with freshness and pending stop. |
| Performance | Stream deltas and collapse completed branches. |
| Test and acceptance gate | Open an expired approval. No execution occurs and the plan can be reviewed anew. |
| RESEARCH REQUIRED | Which alerts need escalation? |

## F54 · Background Job Dashboard

**APPROVED REQUIREMENT** · Filter by device, account, next eligible run, cost and failure.

**PROPOSED** · Phase 11

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Job projection depends on lease and scheduler records. |
| Permission and boundary | No credentials in notifications. Unlock for detail. |
| Offline and failure handling | Flag stale remote status. Show OS restrictions. |
| Performance | Page history and group repeated failures. |
| Test and acceptance gate | Deny notifications and verify all pending approvals remain discoverable in-app. |
| RESEARCH REQUIRED | What alert cadence avoids fatigue? |

## F55 · AI Activity Replay

**APPROVED REQUIREMENT** · Follow inputs by reference, decisions, tool results, redactions and outcomes.

**PROPOSED** · Phase 12

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Replay projection depends on scoped journal and deletion ledger. |
| Permission and boundary | Read-only view. Rerun requires a new task and policy decision. |
| Offline and failure handling | Label missing or deleted evidence and avoid remote reads by default. |
| Performance | Fetch bounded event windows. |
| Test and acceptance gate | Replay a past write. No network mutation occurs and deleted content is absent. |
| RESEARCH REQUIRED | What trace retention is appropriate? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Data Governance](DATA-GOVERNANCE.md) · [Background Autonomy](BACKGROUND-AUTONOMY.md)
