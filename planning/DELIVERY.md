# What remains for private daily use

**Updated December 30, 2026** · Private Android candidate · [Current features](../PREVIEW.md) · [Executed checks](VERIFICATION.md) · [All 29 sections](DIRECTIVE-AUDIT.md)

The order below is **PROPOSED**. The underlying requirements remain approved. This queue groups related user journeys so each can be tested in one focused change. A partial capability never closes its entire row. Keep the [72 original gates](ACCEPTANCE-CRITERIA.md) and the expanded directive together.

## Current private release scope

The independently verified 0.18–0.22 candidates address project knowledge, model-marketplace discovery, reviewed connected work, release hardening, scoped GitHub development tools, and the custom connector marketplace with offline AI tool suggestions and supervised sequential workflows. The full numbered release sequence through 0.25.0 is recorded in VERIFICATION.md. Verify the exact source and CI evidence in [VERIFICATION.md](VERIFICATION.md). The user elected a new personal package, `dev.auvia.personal`, with encrypted migration from older installs. Owner signing credentials and physical phone/tablet acceptance remain separate requirements; the ephemeral-signed candidates and the unsigned owner handoff are not durable owner installs. Online routes are direct providers only; the historical OpenRouter references below are superseded. No public marketplace service, hosted backend or account registration was authorized.

## Owner-approved numbered roadmap and final acceptance

The [1.0.0 release completion contract](RELEASE-1.0.0.md) restores the owner's original milestone order and requires all original and additive feature requirements to be verified complete. Passing candidates do not close partial scope. Keep the 72 original gates and expanded 29-section audit active.

- **0.23.0 · Verified candidate (392 tests):** bounded offline catalog paging, task/license/quantization filters, device-fit explanation, provider-specific name/description matching, median benchmark measurement, workspace persistence repair and shared widget branding. Interactive creation studios and other earlier scope gaps remain open, including combined cross-provider discovery and physical-device benchmarks.
- **0.24.0 · Verified candidate (398 tests):** Android share text/image review and session/tool/schema-bound MCP request approval. Permission-bound live capture, additional Android actions, sequential MCP-connected workflows and real-account authorization checks remain open; carry forward without claiming complete feature scope.
- **0.25.0 · Verified candidate (404 tests):** one-time authenticated encrypted Wi-Fi chat/note exchange, explicit review, conflict copies and no overwrite. Persistent authenticated pairing, full data sync, revocation, offline continuity, and actual OnePlus/tablet acceptance remain open. Establish durable owner signing and migration without losing data. No unapproved hosted server.
- **0.26.0 · Performance, security, animations and design refinements (candidate verification pending):** motion profiles, stable lazy scrolling, reduced-motion and speed controls, and fail-closed stable signing/publication protection. Close the remaining measurable device, accessibility, security, cohesion and stability gaps.
- **1.0.0 · Complete verified stable release:** every earlier and subsequent approved feature, tweak and integration is verified complete, including physical-device and live-account requirements. No partial feature, placeholder, skipped acceptance gate or unapproved scope reduction can be treated as done.

Use the fast development path for routine changes and retain the independent full verification gate per numbered release. External OAuth registration and user authorizations remain prerequisites; scope, licensing, platform restrictions and owner/device access must be resolved rather than silently omitted.

## 0.10 daily-use checks (historical, superseded where noted)

See the [product review](PRODUCT-REVIEW.md) for the proposed order of work. Start on an actual phone with a fresh install. Verify permissions, expiry and drafts under each case.

| Check | Required evidence |
| --- | --- |
| Key-only online chat | Use a restricted direct-provider API key in Models. Check the provider catalog, costs, review the prompt and approve one synthetic message. Restart and recheck the stored selection and cost. Remove and revoke the key. |
| Speech | Use a regular blank chat, speak and wait for final text. Try a longer pause, interrupted audio, denied microphone, a draft already in progress, an attachment and a temporary chat. Confirm no silent external send. |
| Weather | Ask for weather without a city. Deny location and enter a city. Then allow approximate access and check an actual nearby forecast, including timestamp. Repeat offline and with a named place. Confirm no extra GPS request or chat content in the lookup. |
| Browser handoff | Preview a synthetic news query, cancel, then choose to open it in the browser. Confirm the draft remains and no web answer was added by Auvia. |

## 0.9 daily-use gates

| Check | Pass condition | Status |
| --- | --- | --- |
| Spoken chat | Start with a ready local model, decline and grant the mic, cancel a turn, opt in to hands-free, interrupt playback and leave the app. Confirm no restart after leaving or a focus loss. | RESEARCH REQUIRED on the OnePlus 15 |
| Neural speech | Compare the same paragraph against installed Android voices, including names, long pauses and questions. Verify heat and memory when the text model stays resident. | RESEARCH REQUIRED on actual hardware |
| Visual continuity | Repeat both recording paths with animation enabled, large type and reduced motion. Check the last tab, back gesture, sheet dismissal and the draft under a keyboard. | RESEARCH REQUIRED beyond emulator |
| Upgrade | Confirm a protected, recoverable owner signer, then test an in-place upgrade including the database. Earlier candidate apps use separate package names and keys. | BLOCKED for a durable release |
| Full directive | Keep the capability and dependency gaps below open until implemented with evidence. | NOT IMPLEMENTED in full |

## Personal installation first

The owner intends to use Auvia privately. No store listing, public registration, public distribution or public marketplace operation is planned for this milestone. Keep the repository and build artifacts private. No cloud server is required for local notes or recipes. Cloud jobs and cross-device sync are separate opt-in objectives. Keep the broader roadmap for later.

| Personal priority | Pass condition |
| --- | --- |
| 1 · Get an answer | Install on the OnePlus 15, check Nano availability and complete a real prompt. If unsupported, evaluate an alternative route explicitly before sending any text. |
| 2 · Keep work safe | Save a draft and a note, relaunch, restore a selected encrypted copy, then test an in-place update using the same protected Auvia signer. Verify that a cancelled or interrupted job leaves the draft unchanged. |
| 3 · Validate daily controls | Try dictation, playback, stop, theme switching, a skill and a role run with synthetic data. Enable only accounts the owner uses and verify disconnect. |

The longer queue below tracks full product scope. Items for external distribution can be deferred. Local privacy, dependency safety, model license checks and update continuity still apply to the personal version.

## Local model checks

On the OnePlus 15, download each catalog entry and record bytes, digest, peak memory, first-token delay, throughput, heat and a short answer. Confirm airplane-mode chat after relaunch, then test a trusted offline import, a broken template, a cancelled transfer, low storage, a model change during playback and removal. Verify instructions and voice bindings for two file hashes. Confirm blocked transfers do not activate partial files. Test stop, history overflow, process death, draft retention and no automatic cloud fallback. The native service test uses only a tiny synthetic fixture. Actual model quality and physical phone performance remain open.

## Capture and workflow checks

Record a synthetic chat on the OnePlus 15. Move through settings, profile, file preview and a reply while recording, then play back the clip. Verify that the screen never goes black and password fields stay masked. Try both navigation modes and reduced motion. Check that an outdated workflow cannot replace a changed draft. Test deletion, relaunch, transfer and recovery of saved skills and workflows. Do not use real secrets in these checks.

## Candidate integration gates

Use the [setup guide](../MODEL-GUIDE.md) with synthetic inputs. Check that live listings, user permissions and prices agree at the point of use. Compare a free and a paid listing without incurring charges. Verify key removal, session separation and explicit confirmation on the intended endpoint. Test a small file with a known phrase and check retrieval, retained data, deletion, rejected format, poor connectivity, cancellation and server upload limits. Compare installed voices by listening on the target phone. No hardware or hosted account is implied by a passing emulator suite.

## First decision

Prove a complete conversation on the target phone before investing in new providers. Use a synthetic draft and a trusted test endpoint only. If Nano is unsupported, record the actual capability result. Keep local-only mode enforced and provide an explicit choice of an eligible alternative. Do not assume that a phone model or a paid chat subscription entitles the app to an inference API.

| Order and risk | Current boundary | Remaining acceptance evidence |
| --- | --- | --- |
| 1 · High · Installation and core loop | Temporary signing, API 35 emulator, threaded text and device-specific speech | Establish protected Auvia-only signing and update continuity. Verify fresh install, draft, reply, stop, theme, dictation, speak, edit, export, cold start and an upgrade on OnePlus 15 with Android 17 and OxygenOS. Repeat on a tablet and verify offline failure and recovery. |
| 2 · Critical · Identity, permissions and data | Single workspace, isolated GitHub token store, manual notes and selective transfers | Register real provider clients. Verify Google, Microsoft, GitHub and AI-provider account binding, expiry and revocation. Partition projects, files, memory, indexes, tasks and results. Test denied scopes, wrong-account attempts, deletion propagation and restore after revocation. Prove consent, independent policy, context filtering and account audit events. |
| 3 · High · Models, chat and voice | Local GGUF, Nano, direct providers and separate server protocols, small exact-match benchmark and model-specific offline voices | Validate local runtime and model licenses, resource limits, download integrity and rollback. Exercise provider adapters, capability and budget routing, explicit fallback, multimodal attachments, citations, math and long context. Test offline voice packs, streaming, interruption, profiles, audio focus and Bluetooth. |
| 4 · Critical · Tools and automation | User-approved local roles, bounded skills, metadata-only GitHub client and local review queue | Isolate each tool and child agent. Verify signed extension updates, publisher trust, MCP and connector admission. Test swarm delegation, limits, action previews, approval expiry, cancellation, evidence, rollback and reconciliation of uncertain effects. Keep browser and computer operations scoped to supported interfaces. |
| 5 · Critical · Durable work and recovery | Local draft checks and exported text copies | Select hosting region and spending ceiling before provisioning. Test job leases, idempotency, revocation, checkpoints, notifications, emergency stop, interrupted sync, conflicts, device loss, force-stop, reboot and restoration without resurrecting deleted data. |
| 6 · High · Shared product experience | Folder projects, notes, command center, local text studios, draft workflows, searchable settings, ten presets and named themes | Complete projects, knowledge graph, cross-workspace search, dashboards, collaboration, marketplace lifecycle and each creative, coding, research, document and media workflow. Verify provenance, permissions, accessible controls, playback and state continuity across every handoff. |
| 7 · High · Release | Private release candidate workflow with temporary signing and runtime inventory | Run the full device matrix, adaptive layouts, screen reader and localization checks. Measure frame times, sustained heat, battery and startup. Complete security review, dependency and secret scans, licensing, provenance, reproducible rebuild, production signing, platform policy and rollback drills. |

## Keep subsequent work bounded

1. Start from the [verification record](VERIFICATION.md). Check the current main SHA and inspect changed files since the verified source. Reuse the audit unless the repository has diverged.
2. Choose one row and one failing journey. State its device, inputs, expected output and failure case. Keep credentials out of chat and test fixtures.
3. Run targeted tests, then one combined CI build for the candidate. Review the failed step before retrying. Reuse the existing APK for manual checks on unchanged code.
4. Record observed results, blockers and source SHA. Stop at a decision on hosting, billing, release keys or distribution. No provider registration, spending or publishing is implied by a private build.
