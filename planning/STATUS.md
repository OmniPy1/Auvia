# Current status — feature/stable-migration

**Completed in this session (safe, non-breaking):**
- planning/MIGRATION.md — candidate to stable path
- planning/FEATURE-MATRIX.md — full directive mapping
- planning/CONNECTOR-DESIGN.md
- planning/NEXT-SLICES.md
- app/src/main/kotlin/dev/auvia/Connectors.kt — static directory + existing GitHubControls
- CHANGELOG updates
- CI workflow triggered (Android verification on this branch, run in progress)

**Already working in 0.11.0 (verified prior CI):**
- Core chat, streaming, history, projects, notes
- On-device GGUF + Nano, OpenRouter, servers
- Neural voice (Supertonic), single waveform, hands-free local
- File excerpts, PDF OCR, ZIP, image scan
- Themes, dock customization, gestures, settings search
- Encrypted chat/note backup
- GitHub read-only connector

**CI status:** Android verification workflow queued/running on feature/stable-migration (run 52332379298).

**Still open (requires owner key, OAuth clients, providers, or device testing):**
- Permanent signing key + in-place update
- Full OAuth for Drive/Gmail/Calendar
- Live in-chat search with real citations
- Voice barge-in / continuous interruption
- Semantic memory, versioned workspace, multimodal generation, agent swarms with tools, extension marketplace
- Full animation polish and initial setup screen
- Wiring ConnectorsDirectory into Studio UI
- Backup v2 expansion

Continuing with next safe increments on this branch. All existing features preserved.
