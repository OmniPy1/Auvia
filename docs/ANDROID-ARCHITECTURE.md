# Android architecture

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Give every screen one observable source of truth and keep long operations independent of composable lifetimes.

## State and module rules

Native Kotlin and Jetpack Compose are the target. Validate the future project’s SDK, Gradle, Android Gradle Plugin, JDK, Kotlin, Compose compiler, BOM and native ABIs together before picking versions. Start with a single activity and feature navigation graphs. Screen-level MVVM uses unidirectional data flow. A user event enters a ViewModel, a use case checks the active account and calls a repository, and the UI collects immutable StateFlow with lifecycle awareness. Derive the UI from persisted operation IDs so a collector restart cannot resend a tool call.

Use structured coroutines. Scope screen reads to the ViewModel and cancel old account collectors before binding the next session. Run blocking IO off main, bound CPU jobs separately and propagate cancellation. Inject repositories, dispatchers, clocks, policy and network transports at the composition root. Evaluate Hilt against build cost. Scope credential handles to an account session and workers to a job. Never inject a raw token into a ViewModel.

## Durable boundaries

Room transactions own relational events, outbox entries and indexes. DataStore holds versioned preferences with typed defaults and a migration marker. Never use a preference write as proof of a Room commit. Store only opaque route IDs in Navigation and saved state. Resolve after unlock and authorize every incoming deep link. Rebuild panes from destination plus selection on resize. Keep playback and voice session owners outside theme composition.

Network adapters enforce authenticated TLS, origin restrictions, bounded bodies, timeouts, schema checks and cancellation. Reject cross-origin credential forwarding. Map errors to denied, expired, throttled, incompatible or uncertain. The repository decides whether to retry through the task journal. A composable never calls an SDK directly.

For each schema change retain fixtures from every supported version, export schema, back up eligible data, verify free space, migrate transactionally and compare counts plus tenant ownership. Quarantine unexpected future schemas. Restore a compatible snapshot in staging on failure. Never silently drop a database or roll back a revocation.

## F01 · Android shell and navigation

**APPROVED REQUIREMENT** · Open a conversation or task from a verified link and return to the same workspace.

**PROPOSED** · Phase 04

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | The shell owns destinations. Feature repositories own content and depend on the session registry. |
| Permission and boundary | No permission on launch. Reject foreign account routes before fetching titles. |
| Offline and failure handling | Restore authorized local routes. A missing item returns to that account’s list with an explanation. |
| Performance | Page long histories and conflate token paints at the frame boundary. |
| Test and acceptance gate | Rotate, resize and recreate during streaming. Show one turn, the same anchor and no duplicate dispatch. |
| RESEARCH REQUIRED | Which navigation library version passes predictive back on the selected targets? |

## F02 · Versioned local storage

**APPROVED REQUIREMENT** · Keep preferences and eligible conversations through upgrades.

**PROPOSED** · Phase 03

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | An account partition owns Room records. Settings repository owns DataStore versions and depends on key access. |
| Permission and boundary | Private storage and account-scoped encryption. No secrets in preferences or platform backup. |
| Offline and failure handling | Use committed local versions. On a failed migration preserve the prior store for recovery. |
| Performance | Measure migration time and disk headroom at the largest fixture. |
| Test and acceptance gate | Interrupt an upgrade with low disk. Reopen consistently with zero cross-account rows and no destructive fallback. |
| RESEARCH REQUIRED | Which encrypted database option meets licensing and recovery constraints? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Design System](DESIGN-SYSTEM.md) · [Security And Privacy](SECURITY-AND-PRIVACY.md) · [Module Boundaries](../architecture/module-boundaries.md) · [Android Platform](../research/ANDROID-PLATFORM.md)
