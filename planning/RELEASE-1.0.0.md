# Auvia 1.0.0 — owner-approved release completion contract

**December 30, 2026 · Authoritative numbered roadmap and acceptance requirement.**

The owner requires the final 1.0.0 version to deliver **all previously approved features, tweaks, modifications, animations, integrations and reliability requirements fully, not partially**. This restores the owner's original numbered roadmap (as supplied in the screenshot) without removing additions implemented during intervening development. The latest verified build is 0.25.0, but a passing candidate is not proof of complete feature scope. Earlier partial features remain open and must be completed before stable 1.0.0.

## Consolidated delivery · January 1, 2027

The owner has superseded per-milestone full builds: develop the remaining requirements together on `integration/auvia-1.0-final`. This branch is intentionally outside the automated push triggers for both Android workflows. Use local focused tests and source reviews during implementation, without creating or distributing a separate APK for each change. Once all integrated implementation work is ready, push the complete source and run **one full candidate verification** from the exact integration HEAD. If it fails, fix the cause and reverify the corrected integrated commit; never waive installed or visual tests.

From a clean clone checked out to the pushed integration branch (Python 3.11+ and authenticated GitHub CLI required), the single verification and retrieval command is:

```bash
python3 scripts/verify-integrated-candidate.py
````

This dispatches the full Android verification with signing and publishing disabled, checks the successful run and installed/visual steps on the exact source commit, and downloads an ordinary unencrypted candidate APK with matching checksum and test evidence. To recover an existing dispatch, use `--run-id <id>` instead of dispatching again. The output is a test APK, not the durable owner-signed 1.0.0 release. The repository is public by owner choice; the ordinary CI artifact is accessible through Actions. Keep user data, provider credentials and signing secrets protected. This change does not disable encrypted user-data backups or secure storage.

All mandatory feature contracts and acceptance requirements remain in force. The earlier per-milestone verification cadence below is superseded, not the feature scope. Actual provider calls, real OnePlus/tablet testing, permanent signing, migration/upgrade verification and owner acceptance cannot be inferred from this command. Do not sign or publish stable 1.0.0 until those gates are fulfilled.

## Single installation deliverable

Deliver one cumulative, owner-signed Auvia Personal 1.0.0 APK. All numbered milestones are internal development and verification checkpoints. The owner must not need to install a chain of intermediate APKs. Preserve the verified 0.26.0 baseline and later composer, navigation, widget, voice and data-preservation corrections. Test the combined source together after the last functional change. Record the exact tested commit, package, version, signing certificate fingerprint, APK checksum and acceptance evidence before release.

Include the approved model catalog and routing, connector marketplace and reviewed GitHub operations, voice, live camera and screen assistance, file and media interpretation, project memory and continuity, research, coding and creative studios, Council, Swarm, routines, Mission Control, Android actions, diagnostics, offline capabilities and sync. Verify interactions across features, including switching models during a project, preserving drafts through keyboard and tab changes, cancelling a connected task, and recovering offline without duplicate writes. Keep optional weights and voice packs downloadable from the app. Disclose service authorization, device support and costs before use.

Verify encrypted migration from the original installation to dev.auvia.personal without requiring intermediate installations. Keep the original data available until recovery is confirmed. Verify subsequent same-signer updates preserve chats, settings and projects. Internal CI artifacts are not release deliverables. The full acceptance requirements below still apply.

## Numbered roadmap and carryover

| Version | Owner's original milestone | Present status / unfinished work to reconcile |
| --- | --- | --- |
| 0.14.8 | Stability, permanent installation and recovery | Candidate verified; durable personal signer, encrypted migration and same-signer upgrade/recovery on real devices remain open. |
| 0.15.0 | Universal intelligence and conversation continuity | Candidate verified; complete cross-model, voice, task, attachment and project continuity; durable context, safe routing and explicit recovery. |
| 0.16.0 | Advanced voice and voice marketplace | Candidate verified; actual offline speech and recognition, voice-pack lifecycle, supported languages, interruptions, Bluetooth, continuous conversation, VAD, permissions, persistent global selected visual and cohesive motion. |
| 0.17.0 | Deep research and live intelligence | Candidate verified; source-backed in-chat research, citations, weather, news, sports, local information, search, freshness, unsupported/offline handling and provenance. |
| 0.18.0 | Semantic memory and personal knowledge | Candidate verified; scoped semantic retrieval, provenance, knowledge graph, deletion, import/export and account/project isolation. |
| 0.19.0 | Complete connector marketplace | Candidate verified; usable native and custom connectors, discovery, permissions, OAuth where supported, token expiry/revocation, MCP/schema validation, actual account operations, safe writes and reconciliation. |
| 0.20.0 | Universal audio, video and file understanding | Candidate verified with separate hardening additions; complete supported file parsing, media analysis/transcription, PDF/office/ZIP/images, privacy, limits, provenance and reviewed file exports. |
| 0.21.0 | Multi-model intelligence and Council | Candidate verified with GitHub additions; distinct model/route comparison, verified capabilities, explicit consent/cost, policy-bound Council, deliberation and evidence-linked synthesis; no silent fallback. |
| 0.22.0 | Advanced agents, Swarm and automation | Candidate verified with connected-work additions; bounded parallel/sequential/hierarchical worker teams, approval, durable scheduling, checkpoint/stop/resume, scoped tool actions, logs and uncertain-outcome recovery. |
| 0.23.0 | Interactive creation studios | Candidate verified (392 tests) with model marketplace/persistence/widget improvements; complete requested interactive creation workflows, editable documents/code/data/media, versioned work products, real outputs and independently verified exports. |
| 0.24.0 | Android assistant and live screen intelligence | Candidate verified (398 tests): Android Share review and exact single-request MCP approval. Explicit platform-supported live screen capture/analysis, additional Android actions, accessibility, sequential MCP workflows and live-account verification remain open. |
| 0.25.0 | Cross-device synchronization | Candidate verified (404 tests): opt-in authenticated encrypted direct Wi-Fi chat/note transfer and reviewed non-overwriting merge; persistent pairing, revocation, full data sync, recovery, offline continuity and actual OnePlus/tablet transfer checks remain open. Preserve device-first storage; no hosted Auvia server or unapproved account registration. Manual backup alone is not synchronization. |
| 0.26.0 | Performance, security, animations and design refinements | Candidate in verification: bounded motion profiles and repeat-entrance repair; remaining adaptive performance, measured hardware behavior, battery/thermal limits, accessible responsive layouts, cohesive Option B art and motion on every surface, distinct bounded motion profiles, stable scrolling without repeat entry animations, global voice animation, startup/setup transition, privacy/security hardening, and regression fixes. |
| 0.27.0 | Intelligence, reliability and customization | Internal checkpoint only. All [expanded acceptance cases](FINAL-ADDITIONS.md) are required in the same cumulative 1.0.0 build. |
| 1.0.0 | Complete verified stable release | Blocked until every approved requirement and all acceptance gates below are independently verified. |

All previously verified candidates are preserved. New functionality in prior versions (direct model/provider marketplace, GitHub actions, custom connectors, signed shortcuts, recovery, Option B brand, workspace persistence, and improved fast CI) remains part of the final scope. The model marketplace must distinguish **offline-installable weights** and **online provider access**, include search, actual installation where compatible, license/hardware metadata, model details, compare/benchmark, update/remove/favorites, and clearly disclose provider availability and cost. No OpenRouter or silent rerouting.

## Mandatory completion gate

The source of truth includes all [72 feature contracts](../docs/COMPLETE-FEATURE-INVENTORY.md), [72 acceptance gates](ACCEPTANCE-CRITERIA.md), all [29 expanded directive sections](DIRECTIVE-AUDIT.md), the [original architecture phases](../docs/IMPLEMENTATION-ROADMAP.md), [approved interface references](INTERFACE-REFERENCES.md), and all explicitly approved subsequent additions. A test count, a screen, a mock, a disabled button, a placeholder, a local-only simulation of a remote action, or a successful compilation is not evidence that the feature works. All existing working features must remain working.

For each requirement, maintain a traceable entry: original requirement ID/section, numbered milestone, implementation path, supported capability and limits, regression test, exact build commit and successful workflow, observed device or service acceptance where relevant, result and reviewer. States are **not started**, **in progress**, **implemented but unverified**, **blocked**, **verified complete**. Only the last counts. Unknown/partial/blocked requirements prevent the stable release. A third-party limitation or missing credential must be explicitly resolved, with owner approval if any requirement changes; do not silently narrow the scope. No mock can substitute for a necessary live integration or hardware test.

Before declaring or publishing 1.0.0:

- Every approved requirement reconciled against source and evidence; no unexplained gaps, unused controls, placeholder or partial workflows, skipped acceptance categories or known release-blocking defects.
- The complete integrated source passes one full verification after the last functional change; fast development checks and exact-source promotion evidence are not substitutes for missing installed/visual release checks.
- Permanent owner-controlled signing for the new personal package, recoverable key procedure, encrypted backup from old installs, restore and successful same-signer in-place upgrades verified without losing conversations/settings. No claim that a new key can update a differently signed package.
- Real test journeys on the OnePlus 15 and Galaxy Tab S7, including screen sizes, navigation, accessibility, reduced motion, voice/microphone/Bluetooth, resource pressure, actual model loads, battery/thermal behavior, widget refresh and cross-device synchronization. Measure performance; do not promise unsupported FPS.
- Real supported provider and connector account authorization, read/write effects, charges, disconnect, revocation and denial checked with owner-controlled test accounts and explicit approvals. No API key disclosure, unattended consequential actions, silent data egress or automatic paid requests.
- Appropriate dependency/license and security review, secret protection, provenance/checksums, recovery, privacy, offline operation, retention/deletion, and reproducible release evidence. Preserve earlier verified artifacts and test records.
- Owner acceptance of the complete original and additive roadmap. No stable label, tag or publication while a mandatory acceptance requirement is incomplete.

External credentials, physical devices, provider entitlements, approved data-sharing choices and platform restrictions are real dependencies. This contract does not authorize cloud provisioning, public distribution, payments or access to private account data; request approval when needed. It is a release acceptance requirement, not a claim that the remaining work is already complete.

## Execution and verification

Use the [delivery queue](DELIVERY.md) for tasks, [development workflow](DEVELOPMENT-WORKFLOW.md) for fast vs. full builds, and [verification record](VERIFICATION.md) for evidence. Carry unfinished 0.14.8–0.23.0 features forward as explicitly tracked work before 1.0.0. Do not reset version history or omit the 0.24, 0.25 or 0.26 requirements; these are internal milestones, not separate installation deliverables. The final stable dispatch must additionally require a completed evidence register and owner acceptance; an automated final-release guard must be wired and exercised before enabling 1.0.0 signing/publication.
