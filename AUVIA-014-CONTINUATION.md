# Auvia 0.14 integration
Base: 3f016ea1e5194fda5e0eeec4cff7f7646714053a (0.13.22, 227 tests).
Production remains dev.auvia and must retain its original certificate.
Candidate dev.auvia.candidate14 is a separate install.

## This iteration
Weather conversation and speech cleanup; follow-up context; expandable original
source details; compact composer details; searchable voice library, favorites
and recents; improved WAV decoding; external Android TTS setup; new direct
providers with protocol fixtures; local model recommendation; device credential
lock, screenshot protection and Quick Settings tile.

## Second integration tranche (verified: 253 tests, run 52502480979)
- Automatic local-only routing (no cloud fallback), existing manual selection
  retained; new automatic voice submission defaults off; saved opt-in retained;
  likely sensitive transcripts require review. Heuristic, not a secret detector.
- Bounded PPTX and plain text excerpt search; preserves existing DOCX/XLSX/PDF
  paths. Embedded objects and speaker notes are not parsed.
- Scope-aware memory, explicit saved fact provenance, query-ranked lexical
  retrieval, duplicate prevention, project rename preservation, bounded imports.
- Device-display preferences based on reported modes; OS controls actual Hz;
  no guarantee of matching FPS. Hide widget/notification details with app lock.
- Private CI adds source archive (tracked source only) alongside candidate APK.
- Production signing unchanged; no migration of candidate data to production.

## 0.14.1 tranche (264 tests passed, run 52573572852)
- Strict offline policy applies to app-owned HTTP clients, cancels in-flight HTTP,
  blocks network handoffs and model downloads. Android and third-party services
  are not fully controlled.
- Memory provenance and expiration, bounded imports, encrypted backup v4 and
  workspace v11 read older formats. No downgrade compatibility guarantee.
- Media metadata and sampled video frames, optional reviewed OCR, no speech
  transcription or semantic video analysis.
- Pronunciation dictionary, additional four voice visual modes and opt-in saved-city
  scheduled weather refresh.
- Candidate dev.auvia.candidate141 stays separate; release version code 38.

## 0.14.2 tranche (274 / 275 tests passed, run 52581272160; candidate withheld)
- Owner screenshots: composer and Add to chat layout; remove individual black tile
  backgrounds and provide a usable draft width.
- Native selected-provider search for recognized live questions, explicit city
  review when needed, and source-required answers. OpenAI, xAI, Anthropic and
  Perplexity existing search protocols; no silent provider fallback. No fresh
  general data when offline. Direct lookup fallback retained.
- Opt-in continuous online voice for same model/destination, headset sound
  interruption with hardware-dependent capture and AEC.
- Scoped Google read-only metadata search for Drive, Gmail and Calendar; remote
  MCP discoverable in connector catalog. OAuth account registration required.
- Structured locally rendered extended forecast, with a show-all control; original
  facts, source details and speech retained.
- Private candidate dev.auvia.candidate142 (version code 39). Production key is
  still unavailable; original certificate SHA-256
  e212ef41651155964653dbf5dcdc3b816a821a23e6dd03eec1de20958f951eaf.
  Existing app must not be uninstalled or resigned.

## 0.14.3 tranche (verification pending)
- Actual 0.14.2 emulator captures confirm attachment tiles have no black backs,
  draft uses the full width, and suggestions are distinct controls.
- Updated offline picker regression coverage for the accessible icon-only UI;
  test still checks model digest, readiness, selection, and removal.
- Selected AI search offers city entry for nearby businesses, without automatic
  sharing of device coordinates. Direct map lookup is available separately.
- Location resolves recent valid coarse fixes, with sequential active provider
  fallback; no precise permission is requested. No physical-device verification.
- Typed direct live answers now show the question and phrase-paced response;
  sources stay behind a single source control. Search-prefixed fallback works.
- Relevant/pinned/scoped memory retrieval, accent-insensitive search, explicit
  simple contradiction review and expired fact removal. No schema change.
- Existing neural packs now check files and model hashes before initial synthesis,
  with manual verify and repair, plus cancellable downloads. No new engine.
- Candidate dev.auvia.candidate143 version code 40 uses a disposable test key.
  Production signing key still required.

## 0.14.4 tranche (verification pending)
- Sourced AI weather follow-ups reuse only a previously explicitly supplied
  city, never infer coordinates or locations from generated answers.
- Dictation endpoint uses partial updates and audio activity; interrupted
  hypotheses remain recoverable only as drafts. No unfinalized auto-submission.
- Accessible jump-to-latest with reduced-motion support and manual scroll
  anchor regression coverage.
- Encrypted local workspace v12 adds per-note revision history (8 revisions,
  160k chars aggregate), undo/redo and confirmed deletion. Legacy global
  histories remain unassigned recovery copies. Existing encrypted transfer
  exports current notes only. No downgrade compatibility guarantee.
- Candidate dev.auvia.candidate144 version code 41. Production signing unchanged.

## Verification
Run Android CI with lint, JVM and emulator tests, native build, signature and
checksum checks. Inspect actual screenshots. Physical-device microphone,
location, authentication, Bluetooth, refresh rates and real provider accounts
still require physical-device validation.

## Remaining master directive work
- Native Kokoro/Pocket/Piper/Kitten/ZipVoice integration, pack integrity,
  dedicated wake engine and continuous/background voice.
- Privacy-aware online automatic model routing, verified pricing and spending budgets, OAuth
  registration, live provider credential tests.
- Broader live search, interactive cards, live camera/screen assistance and
  universal audio/video/document understanding.
- Semantic vector memory, connector marketplace and execution, interactive
  workspace revision history, research and multi-model comparison.
- More scheduled tasks, backup recovery, history retention, comprehensive
  physical-device network audit.
- Tablet/refresh-rate benchmarks, owner-signed production update migration.
- Continue each master directive section against fresh code and test results.
  Never mark unsupported features as working.

## 0.14.5 tranche (verification pending)
- Optional user-key Brave Search LLM Context API, direct HTTPS fixed destination; explicitly approved lookup can pass bounded retrieved sources to the selected local/direct model without chat history, attachments or GPS. Native provider search remains preferred. No OpenRouter or Auvia backend. Search key encrypted separately. Strict offline and unverified-charge blocking apply; search results and model answers are not independently fact-checked. Real-key end-to-end testing remains necessary. Official API: https://api-dashboard.search.brave.com/app/documentation/llm-context.
- Private photo and screenshot picking, preview, adjustable region selection, explicit OCR, and separate approval for selected image pixels to supported online vision. No live screen capture.
- Local document question/evidence ranking, source-labelled selected excerpts, bounded review and draft insertion. Lexical, not semantic embeddings; no automatic file transmission.
- Supertonic multilingual selection and persistent per-model language, previews, library filters, punctuation-aware chunking. Kokoro/Piper external engine options, not bundled implementations.
- Added JVM and device tests; run the existing verification workflow before claiming success.
- Candidate dev.auvia.candidate145 code 42. Existing production signing unchanged. No production install or physical device test performed.
- Outstanding: full production signing identity, broader provider/connector live credential tests, native alternative voices, live camera/MediaProjection, audio/video transcription, semantic retrieval, rich workspaces and research across sources, additional integrations/automation, physical device visual/performance verification.

- Follow-up: CI 52630071575 failed compiling the jump-to-latest AnimatedVisibility inside BoxScope. Qualified the top-level composable to avoid the enclosing ColumnScope receiver; rerun pending. 0.14.3 CI 52627218355 passed.

- CI 52632497476 compiled successfully; 264 of 265 JVM tests passed. The remaining DockPrefsTest still rejected schema 12, now the supported note-history schema. Updated test to preserve schema 3 migration and check current round-trip plus rejection of unknown schema 13. Full verification pending.

- CI 52633412079: all 265 unit tests, release compilation, lint and signature checks passed; 38/39 instrumentation tests passed. CaptureTest failed at first chat pixel check. Failure artifacts show an Android Quickstep ANR overlay on initial setup during screenshot collection. This supports an emulator problem; not confirmed as sole cause of the earlier test failure. CI now restarts and verifies launcher readiness before instrumentation and standalone capture, stops unused Gradle daemons, records ANR diagnostics and requires the actual app foreground before screenshot pixel assertions. No test failures are ignored. Full rerun pending.

## 0.14.6 tranche (verification pending)
- Previous 0.14.5 recovery: private Android verification run 52637846524 succeeded with 14 core JVM, 251 app JVM and 39 installed emulator tests (304 total), no failures or skips. Native assembly, lint, APK signature and screenshot checks passed.
- The same selected voice visual is used for compact and expanded listening, speaking, thinking, previews and voice-library playback. Audio traces drive the selected renderer instead of replacing it with bars or an orb. Pausing retains the selected shape; reduced motion freezes animation. Added JVM and UI regression checks.
- Optional encrypted version-5 pack copies preserve the selected notes' undo/redo history, including duplicate note text with separate histories. History is explicitly opt-in on export because it can include removed text. Legacy packs v1–4 and plain encrypted text copies remain readable. Import keeps existing note histories and enforces current caps. Settings-only exports now work; existing customized settings remain protected.
- Remote MCP catalog adds bounded searchable tool metadata, input schema review, explicit pagination approvals and reviewed tool-result insertion into the current draft. No automatic execution or transmission from the draft; strict offline remains enforced. External servers and real credentials still need end-to-end verification.
- Candidate CI derives and verifies APK identity against the source version, checks artifact checksums and requires test counts at least equal to the last verified suite. Owner signing gate remains unchanged.
- Candidate dev.auvia.candidate146, version code 43, label Auvia Test 29. Separate test app; no production data migration or owner release. Added test coverage must run before this candidate is marked verified.

### Release gates still open
- Production APK must retain the original dev.auvia signing certificate; owner key availability, physical in-place upgrade and data recovery remain blocking.
- Physical phone/tablet layout, refresh rate/frame pacing, microphone/audio focus, Bluetooth, provider accounts, real network conditions and permissions still require device testing.
- Full alternative native neural speech engines, dedicated wake word/background voice, semantic retrieval, live camera/screen and audio/video transcription, broader live structured intelligence, multi-model research, verified connector OAuth/account integrations, cost controls, autonomous tasks, richer workspaces and cross-device continuity remain incomplete. No controls should imply an unimplemented service is operational.

- Follow-up after video review: run 52672152877 failed compilation at the optional history checkbox. Explicitly typed the change callback. Voice preview cards now reserve separate measured space for the selected animation and longer voice labels to prevent overlap. Full rebuild pending.
