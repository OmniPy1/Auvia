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

## Second integration tranche (CI pending)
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
- Semantic vector memory and expiration, connector marketplace and execution, interactive
  workspace revision history, research and multi-model comparison.
- Advanced scheduling, backup recovery, history retention, comprehensive
  strict offline enforcement and network audit.
- Tablet/refresh-rate benchmarks, owner-signed production update migration.
- Continue each master directive section against fresh code and test results.
  Never mark unsupported features as working.
