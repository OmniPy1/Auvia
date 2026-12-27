# Master directive audit • pre-change baseline

**2026-12-26** · [Source examined](https://github.com/OmniPy1/Auvia/tree/96f0a839ac0c6c2c12f31e579fa75b12f7d4a042) · 79 tracked files · Git tree `3a5cf952c9695012c0cf4fc39632b9f50c5cf1bd`

For progress since this snapshot see the [delivery queue](DELIVERY.md) and [current preview](../PREVIEW.md).

This is the starting inventory for the expanded directive. An approved target does not count as a working feature. The 72 original [feature contracts](../docs/COMPLETE-FEATURE-INVENTORY.md) are a baseline. The new scope below is additive. Retain both sets of acceptance obligations. See [prior verification](VERIFICATION.md) for the precise scope of earlier tests.

## Engineering inventory before changes

- Build root uses Gradle 8.11.1 via Actions, JDK 17, AGP 8.9.2 and Kotlin 2.1.20. The Android app uses API 26–35 as min and compile levels, target 35. Package dev.auvia.debug uses a temporary debug signer. No durable update key or release infrastructure was found. A new debug signer may prevent an in-place upgrade.
- App owns a single ComponentActivity and AndroidViewModel. Compose BOM 2025.05.01, Material 3, Activity Compose 1.10.1 and Lifecycle 2.9.0 provide navigation by index and observable state. No navigation graph, dependency injection framework, account broker, backend, Room or WorkManager is installed. Core is a Kotlin/JVM library with request binding and text ranking.
- DataStore Preferences 1.1.7 stores a single version-1 JSON snapshot encrypted with an Android Keystore key. Old turns are isolated question/answer pairs capped at 20. The preview has no database migrations. Opening an unknown schema fails closed. Live fields, including model choice and drafts, were session-only.
- Engines uses ML Kit genai-prompt 1.0.0 and OkHttp 4.12.0. Both paths buffer full answers. Remote calls require exact consent and HTTPS. No API keys or automatic provider fallback. TTS reads a truncated preview through the first available offline voice. Manifest has Internet and a TTS query, no microphone permission. Only local lexical ranking works independently of inference services.
- Nine JVM tests and one Android 15 recreation test. Build 2 passed, with no real provider, physical device, cold restart or multi-account tests. Missing credential configuration is separate from missing provider code.

## Section-by-section gap map

All rows represent **APPROVED REQUIREMENT**. The middle column is the evidence before this iteration. Missing items remain **NOT IMPLEMENTED** until separately evidenced. Section numbers match the owner's expanded directive.

| Section | Baseline | Delivery and acceptance obligations |
| --- | --- | --- |
| 1 | Disconnected single-turn preview | Shared account, project, conversation and task context. Measure latency, discoverability, control and state retention through complete journeys. |
| 2 | Dark palette, five tints, AMOLED and vector | Ten presets, semantic roles, controlled glass, surfaces, depth, motion, adaptive icon and splash. Test across each surface and live session. |
| 3 | Draft, shortcuts and flat history | Greeting, recent and pinned assistants/chats, drawer, contextual tools, attachments, camera/gallery, speech, streaming, rich Markdown, math, code, tables, image/audio/video/document evidence, branching, regeneration, folders, reactions, transforms, temporary sessions, search, export and capability-aware switching. |
| 4 | Nano probe/install and one manual HTTPS Ollama server | GGUF, quantized, embedding, speech, image and hosted routes. Official OpenAI, Anthropic, Google and compatible custom connections require approved auth. Marketplace search/filter, compare, favorites, full lifecycle, tests, licenses and hardware fit. Apply privacy and budget gates before local/free/quality/speed/cost policies or fallback. Measure health, outages, versions, caching, context, accuracy, reasoning, coding, completion, hallucinations, citations, tools, voice, latency and cost with repeatable evidence. |
| 5 | Short TTS preview | Rights-cleared local neural packs, offline recognition, streaming speech, favorite voice profiles, pronunciation, rate, pitch, language, accent, expressiveness, distinct reactive identities, listening, thinking, interruption, audio focus, echo, VAD, Bluetooth, deletion and spoken-action approval. Never record silently. |
| 6 | Absent | Multiple assistant identities with names, greeting, nickname, pronunciation, personality, style, voice, avatar, model and scoped access. No context loss or authority changes on switch. |
| 7 | Absent | Versioned agent lifecycle, bounded children, parallel/sequential/hierarchical/hybrid swarms, role teams, budgets, pause, retry, checkpoints, challenges, voting, critique and evidence-based synthesis in Live Agent Operations Center. Enforce isolation outside the model. |
| 8 | Absent | Skills Studio with examples, schema, tools, permissions, validation, trusted SKILL.md/MCP interchange, tests, dependencies, publishing and marketplace. No implicit execution rights. |
| 9 | Absent | Auvia Labs centralizes add-ons, modules, mods, tweaks, feature packs, developer tools, experiments, updates, compatibility and integrations. Bind only approved extension points to actual consumers. Validate metadata, permissions, dependencies, publisher and rollback before activation. |
| 10 | Sentence ranking | Shared project artifacts across coding and repository review, image editing and generation, video/transcripts/dubbing, PDF/Office/OCR/conversion, source-led research, notebooks, quizzes, podcasts, translation, automation, creative, knowledge, prompts, workflow and data analysis. Verify each export independently. |
| 11 | No execution gateway | OpenAPI, MCP, REST, SDK and schema-based connector builder. Discover, plan, authorize, execute, verify, reconcile and report. Assisted browser and desktop handoff only where supported. |
| 12 | Single device workspace | Authenticate, bind per project or job, inspect, reconnect, revoke and isolate multiple accounts per eligible issuer. Never substitute a display label for a verified identity. |
| 13 | Manual notes and text search | Scoped personal, chat, project and agent memory with upload, semantic retrieval, graph, provenance, edit, expiry, importance, access controls, import/export and derivative erasure. Reject untrusted updates. |
| 14 | Sixty redacted events | Personal Command Center and Mission Control need priorities, tasks, deadlines, approvals, resources, cost, operator, authority and next step. |
| 15 | In-process job | Durable jobs, compliant scheduling, alerts, idempotent retries, leases, cloud orchestration, checkpoints and cross-device resume. Test force-stop and disconnection. |
| 16 | Window width adaptation only | Probe real OS, OEM, CPU/GPU, accelerators, RAM, storage, network, refresh, temperature and battery. Validate Maximum Performance, Balanced, Battery Intelligent, Thermal Protection and Custom with measured workload adaptation. |
| 17 | Encrypted snapshot and request-bound approval | Separate read, create, edit, delete, send and publish. Complete threat controls, firewall, secrets, revocation, agent isolation, poisoning defenses, governance, export and recovery before privileged access. |
| 18 | Error strings and CI | Reliability Center and QA Lab need crash, ANR, offline, service, resource, database, integration, job and backup health. Exercise migrations, restart, reboot, thermal behavior and failure recovery. |
| 19 | One shared ViewModel | Preserve context across model, voice, agent, add-on, navigation, theme and file handoffs. Report lost capabilities and safe recovery explicitly. |
| 20 | Default navigation selection pill violates requirement | No visible active indicator. Verify interruptible, gesture-aware motion, reduced motion, haptics, back, composer, streaming, control, voice and real task feedback. |
| 21 | Accent and black settings | Library, color, wallpaper, type, shape, surface, motion, glass, navigation, playground, saved presets, icons, preview/apply distinction, import, export and reset. |
| 22 | TTS stop only | Shared media state and controls for play, pause, stop, seek, speed, volume, routing, background, mini-player and PiP where allowed. |
| 23 | Partial overlap with original planning | See the connected expansion register below. |
| 24 | App and core modules | Retain working boundaries. Introduce repositories and typed state before more providers. Add storage, navigation, DI, media and scheduling components only with a tested need. |
| 25 | Baseline inventoried above | Each change must identify state owner, persistence, consuming code, error handling and regression evidence. No decorative controls. |
| 26 | JVM, emulator, lint, signature and digest checks | Add device matrix, accessibility, security, dependency, license, secret and performance checks, independent rebuild, SBOM, provenance and protected signing. |
| 27 | Earlier roadmap has 14 review gates | Use the ten delivery phases below without dropping earlier gates. |
| 28 | No full subsystem accepted | Require working journeys including failure, persistence, accessibility, theme, integration, documentation and supported-device evidence. |
| 29 | Private test distribution | Retain explicit limits, review verified behavior before expanding and measure product polish with real users. |

## Expansion register and interfaces

These dependencies are **PROPOSED**. Each row requires an integration test of the stated boundary.

| Systems | Shared interface and acceptance check |
| --- | --- |
| Android Intelligence Bridge, Living Interface Engine, Adaptive Workspace, Accessibility and Adaptive Experience Center | Platform capabilities and user overrides flow to layout and motion. Unsupported probes degrade without changing grants. |
| Context Firewall, Account and Identity Center, Dedicated Agent Security Architecture | Bind minimized inputs to an authenticated actor. A child cannot inherit a second account or elevate authority. |
| Intent Continuity Engine, Project Lifecycle Manager, Offline Continuity Manager | Resume versioned work from checkpoints. A conflict produces a choice and never repeats an effect. |
| Workflow Marketplace, Personal Simulation Lab | Admit signed recipes into a dry run. Simulation cannot call live write targets. |
| Model Truth and Benchmark Center, Model Update Intelligence, AI Cost Forecasting, Decision Transparency | Attach a revision, fixture, observed measurement, cost assumption and routing reason. Missing evidence appears unknown. |
| Personal Command Center, AI Event Intelligence, Universal Notification Intelligence | Deduplicate owner-scoped events and redact locked notifications. A stale approval cannot execute. |
| Data Exchange, Universal Search Index, Personal Knowledge Vault, Personal Data Governance Center | Share only selected artifacts. Expired or deleted content disappears from results, caches and eligible restore paths. |
| Complete Backup and Disaster Recovery, Recovery Assistant, Reliability Center, Quality Assurance Lab | Validate staging integrity, current revocations and recoverability. Prove safe rollback on an interrupted restore. |
| AI Collaboration Rooms, Personal AI Environment | Grant explicit project membership. Removing membership blocks subsequent shared reads while private work stays separate. |

## Connector admission queue

These are candidates only. Each needs official API and terms review, registered credentials when required, least-privilege scopes, read/write capability fixtures, account switching tests, revocation and evidence of effect.

- Development — GitHub, GitLab, Bitbucket, Jira, Linear and Docker.
- Google — Gmail, Drive, Calendar, Docs, Sheets and YouTube.
- Microsoft — Outlook, OneDrive, Excel, Word, Teams and SharePoint.
- Productivity — Notion, Slack, Trello, Asana, Todoist and Airtable.
- Creative — Figma, Canva and Adobe services.
- Infrastructure — AWS, Azure, Google Cloud, databases and hosting.
- Device and communication — user-selected files, messages, contacts, photos, calendars and notifications.

## Dependency order

1. Foundation • audited inventory, state migration, permission boundaries, navigation, theme and regression fixtures.
2. AI core • conversation ownership and provider verification precede multi-account routing, memory or marketplace admission.
3. Voice • bind capture and playback to shared state and support explicit interruption.
4. Agents and swarm • simulate scoped tasks before any live action.
5. Labs • verify extension provenance and limits before allowing installation.
6. Studios • reuse project files, routing and export controls. Gate remote actions on phase 7.
7. Integrations • authorize each real connector and reconcile effects. Earlier account and policy work is a prerequisite.
8. Autonomy • require verified connectors, limits and checkpoints before unattended use.
9. Reliability and security • expand continuous controls into recovery drills, platform and incident tests.
10. Final integration • close every [original gate](ACCEPTANCE-CRITERIA.md) and additional requirement above with evidence. No release on unresolved critical findings.
