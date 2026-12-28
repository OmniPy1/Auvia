# Auvia feature matrix vs Master Completion Directive

**Baseline:** main @ 1fc317038f5f241de65f9c9ba41cd73b0ff0b6bc (docs) / verified source 1e5f0f7e9611db72781180da7e6bb68f97bb60be
**Branch:** feature/stable-migration
**Date:** 2026-12-28

Legend: ✅ Implemented & tested paths exist · 🟡 Partial · ❌ Missing / later · 🚫 Blocked (owner/key/device)

| # | Directive area | Status | Source / notes |
|---|----------------|--------|----------------|
| 01 | Permanent install & updates | 🟡 / 🚫 | Signing path ready (owner env). Candidate package separate. Backup = chats+notes. See planning/MIGRATION.md and NEXT-SLICES.md |
| 02 | Universal connector ecosystem | 🟡 | GitHubAccounts.kt (read-only, working). New Connectors.kt static directory scaffold (includes GitHubControls). Full OAuth for Drive/Gmail/Calendar still needs owner client registration |
| 03 | Live intelligence & routing | 🟡 | Lookup.kt (weather), ModelMarket.kt, free-only. Scaffolding planned. No in-chat citations yet |
| 04 | Advanced voice | ✅ / 🟡 | NeuralVoice.kt, VoiceController, single waveform, hands-free. Missing barge-in, continuous interruption. User on OnePlus 15 for testing |
| 05 | Interface refinement | ✅ / 🟡 | Design.kt, FloatingDock.kt, gestures, themes, settings search. Full Claude-style polish + initial animated setup still open |
| 06 | Universal files | 🟡 | AnyFile.kt, PdfReader.kt, ScanText.kt, ZIP excerpts. Full multi-file + provenance + image understanding partial |
| 07 | Personal memory | 🟡 | PersonalContext.kt, projectBriefs. No semantic searchable durable memory with forget/export |
| 08 | Interactive workspace | 🟡 | Notes, answer editing, Labs/Workflow.kt, Workbenches.kt. No versioned document/code/chart canvas |
| 09 | Android integration | 🟡 | PhoneActions (drafts). No widgets, full calendar/alarms, share-in |
| 10 | Privacy & spending | 🟡 | Encrypted workspace, free-only, consent. No dashboard, budgets, audit trail |
| 11 | Offline model manager | 🟡 | DeviceModels.kt, LocalCatalog.kt. No resumable downloads, fit estimates, hardware benchmarks on device |
| 12 | Advanced customization | 🟡 | Themes, dock, motion. No font packs, wallpapers, layout profiles, haptics presets |
| 13 | Personal automation | 🟡 | BackgroundSkills.kt, Activity. No recurring routines, morning forecast scheduling |
| 14 | Multimodal | 🟡 | Image OCR. No camera conversation, screen understanding, generation |
| 15 | Advanced agents | 🟡 | AgentStudio.kt sequential local. No multi-model, tools, verification, swarm |
| 16 | Extension ecosystem | ❌ | Labs safe recipes only. No signed packs, rollback, marketplace |

**Verified evidence:** planning/VERIFICATION.md (CI run 52241865152). Physical device available (OnePlus 15). Paid providers and permanent key still open.

**Progress on branch:** migration docs, feature matrix, connector design, next slices, Connectors.kt scaffold. GitHub connector remains fully functional.
