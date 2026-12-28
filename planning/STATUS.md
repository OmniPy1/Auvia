# Current status — feature/stable-migration (handoff)

**Completed in this session (safe, non-breaking):**
- planning/MIGRATION.md — candidate to stable path (signing key excluded per request)
- planning/FEATURE-MATRIX.md — full directive mapping
- planning/CONNECTOR-DESIGN.md
- planning/NEXT-SLICES.md
- app/src/main/kotlin/dev/auvia/Connectors.kt — static directory + existing GitHubControls
- CHANGELOG updates
- CI workflow triggered on this branch (Android verification, run 52332379298, still in progress)

**Already working in 0.11.0 (prior verified CI):**
- Core chat, streaming, history, projects, notes
- On-device GGUF + Nano, OpenRouter, servers
- Neural voice (Supertonic), single waveform, hands-free local
- File excerpts, PDF OCR, ZIP, image scan
- Themes, dock customization, gestures, settings search
- Encrypted chat/note backup
- GitHub read-only connector

**Remaining for full completion (hand off to ChatGPT or continue later):**
- Wire ConnectorsDirectory into the Studio UI
- Backup v2 (projects, themes, workflows, model manifests)
- Import warnings
- Full OAuth flow code once client IDs are available
- Live search/citation implementation once providers are connected
- Voice barge-in and continuous interruption (device testing required)
- Semantic memory, versioned workspace, multimodal generation
- Agent swarms with tools, extension marketplace
- Full Claude-style animation polish and animated first-run setup
- Physical OnePlus 15 verification of the CI APK

Branch is clean, existing features preserved, and ready for further work. CI APK will be available when the run finishes.
