# Current status — feature/stable-migration

**Completed in this session (safe, non-breaking):**
- planning/MIGRATION.md — candidate to stable path
- planning/FEATURE-MATRIX.md — full directive mapping
- planning/CONNECTOR-DESIGN.md
- planning/NEXT-SLICES.md
- app/src/main/kotlin/dev/auvia/Connectors.kt — static directory + existing GitHubControls
- CHANGELOG updates

**Already working in 0.11.0 (verified CI):**
- Core chat, streaming, history, projects, notes
- On-device GGUF + Nano, OpenRouter, servers
- Neural voice (Supertonic), single waveform, hands-free local
- File excerpts, PDF OCR, ZIP, image scan
- Themes, dock customization, gestures, settings search
- Encrypted chat/note backup
- GitHub read-only connector

**Still open (cannot fully complete here):**
- Permanent signing key + in-place update (owner secure store)
- Full OAuth for Drive/Gmail/Calendar (client registration + your approval)
- Live in-chat search with real citations (provider keys)
- Voice barge-in / continuous interruption (device testing on your OnePlus 15)
- Semantic memory, versioned workspace, multimodal generation, agent swarms with tools, extension marketplace
- Physical device performance/animation verification

**Next safe code I can still push:**
- Wire ConnectorsDirectory into StudioHome or ToolScreen
- Backup v2 schema expansion (projects/themes/workflows)
- Import warning UI
- Additional documentation for animation and setup flow

All existing features preserved. Branch is ready for CI and your device testing.
