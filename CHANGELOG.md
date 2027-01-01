# Change history

## 2027-01-01 · Cumulative 1.0 integration work (not a verified release)

- Added explicitly selected 3-, 10-, or 30-minute Live call limits, with bounded context compression, clear API charge notice and no automatic reconnect. Provider-side limits may end a call early; real service testing remains required.
- Distinguish credential, permission, rate-limit, unavailable model, invalid configuration and server errors without returning raw provider diagnostics to the UI.
- Three new Android/JVM regressions for duration and error handling, plus three offline Python tests for the single-run full verification/download command. All Android checks are deferred until the combined integration source is ready.

## 2027-01-01 · 0.26.0 cohesive Live and downloadable candidate (new verification pending)

- The previous cohesive Live candidate (commit `41149c97a371fad14d12b3878e931ed9b8a19801`, [run 53097067834](https://github.com/OmniPy1/Auvia/actions/runs/53097067834)) executed 17 core, 370 app and 62 installed-app tests without failures or skips, with a separate visual-flow pass. It includes the theme-aware compact Live surface, single voice animation and visible video/screen entries.
- Mute now flushes a transmitted audio stream using the Gemini Live WebSocket protocol and rejects microphone reads that span a mute/resume boundary. Two new JVM tests cover the gate and the wire packet. Live service/device acceptance remains open.
- Public CI produces an ordinary signed test APK and non-secret checksum/test/build metadata only after the full candidate gate; private retrieval encryption is no longer used. No owner signing material is exposed and no stable release is published. The one-run test certificate does not support durable in-place upgrades.

## 2026-12-30 · 0.26.0 motion and release-safety candidate (full verification pending)

- Ten distinct, bounded navigation and feature motion profiles; no spring overshoot. Press feedback uses opacity, chip selection changes fill, the composer resizes smoothly, and lazy settings/activity/notes rows no longer replay entrances when scrolling. Voice selection keeps the global visual and reduces carousel emphasis. Appearance previews respect speed and reduced motion.
- Four motion-profile JVM regressions passed in the 354-test development run; full independent release verification is required. Device-level frame pacing and remaining animation surfaces, performance and security work remain open.
- Fail closed for stable 1.x+ owner signing and publication until a complete evidence-register gate and owner acceptance are implemented. Private pre-1.0 personal signing remains available under the existing pinned signer controls. This does not establish that a personal signer is configured.

## 2026-12-30 · 0.25.0 direct Wi-Fi synchronization candidate (404 tests passed)

- In Backups, start a one-time paired session between two Auvia devices on the same private IPv4 Wi-Fi subnet. Authenticate both peers with a random 128-bit one-time code and fresh challenges; encrypt the explicitly selected chat/note text with the existing AES-GCM backup codec and authenticate direction-bound frames. No DNS, public addresses, cloud server, credentials or unattended background listener. Strict offline mode closes the active session.
- Review incoming items before keeping them. Exclude existing exact text copies and preserve changed versions separately, with no overwrite, deletion or automatic import. No implied persistent pairing, device-history tracking, deletion propagation or database identity synchronization.
- Six new JVM tests check private network address restrictions, replay/direction binding, a real local socket exchange with encrypted payloads, wrong-code rejection, conflict-copy/deduplication and strict-offline cancellation. Full Android candidate verification passed (run 52887460674); actual OnePlus/tablet Wi-Fi acceptance, full data scope and conflict-aware continuous sync remain open.

## 2026-12-30 · 0.24.0 Android assistant candidate (398 tests passed)

- Register Android's Share target for one plain-text item or supported content-URI image. Review and edit text before adding it to the exact active draft or open the existing screenshot/image review; no automatic inference, upload, tool execution, external link access or persistent URI grant. Reject unsupported/multiple inputs and changed drafts. This is the first cross-app assistant integration, not live MediaProjection or background screen monitoring.
- Bind remote MCP request review to the exact server URL, protocol, session, method, request ID, body and selected tool descriptor, with a two-minute local expiry and checks before dispatch. Reject missing reviewable input schemas; no token exposure or auto retry. Server-side schema and real service authorization remain required. Sequential MCP workflow execution remains open.
- Add three Android share regression tests and three MCP review JVM tests. Keep all full release gates. Broader original 0.24 requirements, remaining earlier milestone gaps and the final 1.0.0 contract remain active.

## 2026-12-30 · 0.23.0 model discovery candidate (392 tests passed)

- Use the same transparent Option B terracotta-and-sage `brand_foreground` vector on all four widget layouts, including their launcher preview, with corrected icon sizing and explicit package-update refresh. An Android test compares the actual inflated widget drawable pixels against the shared artwork. Widget buttons and outer card remain unchanged; launcher-specific cache behavior requires a physical-device check.

- Harden encrypted workspace saves: optional reminder/brief initialization cannot terminate the save consumer, widget publication is separate and best effort, and save failures report a redacted diagnostic. The older duplicate CI run 52868886899 failed the offline picker cleanup wait, not model inference or assembly. Strengthen the cleanup test to reopen encrypted storage, verify restored model and chat state, and explicitly fail on storage errors. Exact reason for the original timeout is not established; the corrected candidate passed fresh full verification.

- Search up to 96 public GGUF repositories per query; reveal results in groups of 24. Filter by reported task and known license. Filter weight files by quantization and the measured current file budget. Show storage, RAM allowance, and the limiting factor, not a speed or loading guarantee.
- Online catalog search matches across reported descriptions and model-ID separators. It stays scoped to the selected provider; online access is not local installation. No new entitlement or free-tier availability is assumed.
- Benchmark shows observed median request duration in addition to existing exact-match totals. Seven new regression tests cover discovery, filtering, file budget, metadata, and median calculation. Full release checks remain mandatory. Overall 0.23 scope still requires combined cross-provider discovery and actual device benchmarks; this is a candidate, not stable approval.

## 2026-12-30 · 0.22.0 connector marketplace candidate (384 tests passed)

- Search and configure custom public HTTPS JSON endpoints, with scoped credentials and explicit non-GET permissions; starter GitLab public projects, Notion identity and Slack identity configurations. No request is sent at installation.
- Build up to five sequential GitHub/API steps, optionally ask the current ready local model for a restricted tool-ID sequence, fill fields manually, approve each exact action. No automatic previous-result forwarding or write replay.
- Encrypted metadata-only execution history, cancellation, unresolved-write blocking and manual verified-outcome reconciliation. Generic HTTP acceptance is not proof of a business effect. Native Google reads and manually reviewed MCP remain separate; arbitrary service/OAuth support is not claimed.

## 2026-12-30 · 0.21.0 GitHub developer candidate (375 tests passed)

- Adds reviewed direct repository reads, text file commits, branch creation, issue changes, PR creation, Actions lists/logs/dispatch. Fine-grained scoped token, no automatic write retries or token sharing with AI. A user can edit a read result before inserting it into a diagnosis draft.
- 0.20 repair: the initial run 52814528725 assembled and passed lint/JVM but failed two emulator tests. Repair uses a deterministic landscape viewport and tests authenticated intent delivery without launching a duplicate activity. The later exact 0.20/0.21/0.22 sources passed all required independent CI gates. See planning/VERIFICATION.md for evidence.

## 2026-12-30 · 0.20.0 release-hardening candidate (366 tests passed)

- **Release hardening:** private release discovery selects the newest published personal version and requires exact GitHub asset byte count and SHA-256 in addition to same-package, same-signer and newer-APK checks. Downloads/copies are cancellable before installer commit, and Android still requires confirmation. A signed local APK remains the fallback. No owner certificate is generated or claimed by the candidate.
- **Encrypted recovery:** a separate Verify encrypted backup action authenticates and decodes a copy without importing any text. Import reports completion only after the exact encrypted workspace save is confirmed; if it cannot be confirmed, a warning is shown. Project instructions and work history survive a project with no remaining chats, subject to explicit backup selections.
- **Adaptive experience:** Android's remove-animations setting layers over the saved Auvia motion choice, including the setup/Home ribbon and voice visual. Narrow/landscape windows use the measured available space; the rail appears on suitable landscape and tablet windows. Right-to-left dock preview follows the selected position. Native GGUF request budgets account for reported thermal pressure and battery saver in addition to memory. No FPS, battery or thermal benchmark on physical hardware is claimed.
- **Android shortcut integrity:** internal widget, tile and bubble launches carry a device-local authenticated payload. Unsigned or changed launch parameters cannot inject text, select a saved chat, invoke a model request, or open the camera. Existing widgets refresh on the next Auvia launch.

## 0.19.0 marketplace and connected work candidate

Eight featured GGUF repository listings, live searchable catalog discovery, exact reviewed size and digest checks, direct provider search/details/favorites, encrypted multi-server MCP registry, per-request cancellation, on-device specialist review and project work-product export. See the verification record for actual checks.

## 0.18.0 project knowledge candidate

Selected source-labeled file excerpts, scoped project search and explicit draft inclusion, editable work products with bounded revision history, and encrypted selective backup/restore. See the verification record for actual checks.

## 2026-12-29 · 0.14.7 private candidate (verification pending)

Owner-approved Option B uses the original Auvia vector with terracotta arch and sage waveform bars. The launcher has no baked-in background; OS launchers may mask, theme or cache the icon. Setup, welcome, Home and startup share the vector and an animated terracotta-to-sage ribbon that carries through the measured setup-to-Home handoff. Reduced motion remains static. Added motion/palette tests and capture checks, and made the disposable emulator wait for initial SDK setup before testing. No app test is skipped. The source is a candidate, not a stable release.

The preceding 0.14.6 work preserved the selected voice visual across voice/model choices and playback, expanded encrypted note-history export and the connector catalog, and added release evidence checks. Compilation, lint, packaging, signature and 274 JVM tests passed; Android instrumentation did not start because the emulator was still provisioning. See [verification](planning/VERIFICATION.md).

## 2026-12-28 · 0.12.0 private candidate

Settings includes a Connectors directory. GitHub still uses the device-keystore connection. Open-Meteo and the device clock are available without an account. Drive, Gmail and Calendar stay not connected: this build has no OAuth client and does not pretend otherwise.

Personal memory can store 24 individual facts. A fact can be left out of new prompts or deleted without erasing the summary. Facts are added only to regular on-device chats, and only while saved memory is on.

Encrypted export writes an AUVIA-PACK-2 file when memory, project instructions or local skills exist. Older AUVIA-TEXT-1 files still open. API keys, GitHub tokens and server addresses are not written. Import keeps memory and instructions already on the device.

Short clock, weather and web questions show which path they will take before they are sent. Other questions still use the selected model. No price is estimated.

The private candidate package remains `dev.auvia.candidate12`. A durable owner signing key and registered Google OAuth clients are still required before those parts can work. See [verification](planning/VERIFICATION.md).

## 2026-12-28 · 0.11.0 private candidate

Redesigned the chat header, drawer, expanding composer, grouped settings, search fields and tab bar. Added drag previews, page swipes, optional haptics, startup destination, full-screen chat, conversation outline and editable answer copies. Added a foreground voice session, partial recovery, a voice carousel and transcript controls. Added model favorites, free-only controls, paid web search review, phone time, project instructions, Android action drafts, archive search and PDF batches. See [usage and limits](PREVIEW.md) and [verification](planning/VERIFICATION.md).

## 2026-12-27 · 0.10.0 private candidate

Online setup now starts with an OpenRouter key. Added key verification, automatic account discovery, publisher filters and price refresh on restored selections. Ordinary spoken prompts now start local generation or online review. Added a separate Open-Meteo forecast path for typed and spoken questions, optional coarse location, city fallback and an explicit browser handoff for common web searches. See [setup and privacy](MODEL-GUIDE.md#live-lookups).

## 2026-12-27 · 0.9.0 private candidate

Replaced dual voice buttons with a single waveform. Added on-device Supertonic 2 speech, ten optional English speaker styles, pause and resume, longer-pause recognition hints and an opt-in hands-free session for ready local models. Split chat attachments and tools, grouped voice and model choices into tabs, consolidated response actions and switched to shared bottom sheets. Replaced rectangular press feedback on custom rows. Kept screenshot support and remote review.

The package installs alongside 0.8.0. Follow the [backup and installation steps](PREVIEW.md) before switching.

## 2026-12-27 · 0.8.0 private candidate

Restored the missing chat, notes, activity and tool screens after the [failed build](https://github.com/OmniPy1/Auvia/actions/runs/52133905196). Restored workspace and key lookup compatibility and removed the silent fallback to an empty workspace on decryption errors. Removed app-imposed screenshot and recording restrictions from the activity and six dialogs. Password and token inputs remain masked.

Added a model sheet, a swipeable speaker preview, a narrower dismissible drawer, and on-device text inference with a pinned [llama.cpp revision](https://github.com/ggml-org/llama.cpp/tree/fd36a77cf9f29abaabf0ab43dbd0667110077e15). Added six pinned GGUF file choices, offline import, a model probe and per-file speech and instruction preferences.

Refreshed the greeting, typography, palette, composer, library entry and settings. Added settings search, a sixth accent and local workflow editing, preview, transfer and undo. See [build evidence](planning/VERIFICATION.md) and [migration guidance](PREVIEW.md).

## 2026-12-27 · 0.7.0 private candidate

Added projects, workspace search, a command center, six text studios, named themes and higher contrast. Added OpenRouter catalog filtering, pricing and key controls, llama.cpp and Open WebUI server connections, model instructions and voice choices. Chat can review arbitrary file excerpts, browse ZIP entries, read PDF pages and submit a whole file to a configured Open WebUI server. The private candidate uses a separate app ID and disposable key. See the [setup guide](MODEL-GUIDE.md), [installation notes](PREVIEW.md) and [test evidence](planning/VERIFICATION.md).

## 2026-12-27 · 0.6.0 private preview

Added Photos and Camera to the chat tool sheet for bundled Latin text recognition. A review dialog checks the destination, draft and length before inserting edited text. Camera capture uses a narrowly scoped file provider. See [scan details](PREVIEW.md).

## 2026-12-27 · 0.5.0 private preview

Moved the composer to the bottom of Chat, added model and tool menus, compact conversation history, grouped settings and contextual previews. Added a private name and photo, a manually edited local memory summary and three speech visuals. Automatic reading of regular answers is opt-in. See the [visual brief](planning/INTERFACE-REFERENCES.md) and [verification record](planning/VERIFICATION.md).

## 2026-12-27 · 0.4.0 private preview

Added a floating dock and tablet rail with two to six shortcuts, 22 icon choices, reordering and optional labels. Studio groups the current tools into Personal, Workspace, AI tools and System. Applied margins, section spacing and field corners are stored separately from theme files. Workspace schema 4 preserves older chats, recipes and roles. See [customization instructions](PREVIEW.md).

## 2026-12-27 · 0.3.0 private preview

Added role-based on-device runs, local draft recipes, WorkManager checks, selective encrypted text transfer, GitHub identity and repository listing, an on-device benchmark, Studio shortcuts, note editing and a debug runtime inventory. See [verification](planning/VERIFICATION.md) for actual coverage.

## 0.2.0 private preview

Added threaded conversations, temporary chats, streaming adapters, text import and export, assistant profiles, device speech controls, ten theme presets, adaptive branding and resource readings.

## 2026-12-26 · Android development preview

After blueprint verification the owner authorized Android development and a private test APK. Added Kotlin and Compose modules, inference adapters, local workspace, route tests and a private build workflow. See [preview coverage](PREVIEW.md).

## 2026-12-26 · Planning baseline

Added the product blueprint, feature contracts, architecture views, governance, primary-source research, acceptance gates and delivery sequence. Status at this revision is **NOT IMPLEMENTED**. Earlier approvals outside the available directive still require reconciliation.
