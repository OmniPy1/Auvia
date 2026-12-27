# Feature inventory

**PROPOSED · NOT IMPLEMENTED**

**APPROVED REQUIREMENT** applies to each stated outcome in this baseline. All implementation states at blueprint publication are **NOT IMPLEMENTED**. Phase placement, controls and test designs are **PROPOSED**. IDs remain stable. Use the [acceptance register](../planning/ACCEPTANCE-CRITERIA.md) for the corresponding AC-F gate.

| ID | Phase | Subsystem | User outcome |
| --- | --- | --- | --- |
| F07 | 02 | [Auvia Trust Architecture](SECURITY-AND-PRIVACY.md) | See why an operation needs access and who can stop it. |
| F11 | 02 | [Threat Modeling Center](SECURITY-AND-PRIVACY.md) | Review open risks, affected versions and disabled features. |
| F02 | 03 | [Versioned local storage](ANDROID-ARCHITECTURE.md) | Keep preferences and eligible conversations through upgrades. |
| F03 | 03 | [Provider authentication](MULTI-ACCOUNT-IDENTITY.md) | Connect Google, Microsoft, GitHub, OpenAI, Anthropic, other AI services, storage, productivity, custom and self-hosted endpoints through supported methods. |
| F04 | 03 | [Multi-account switching](MULTI-ACCOUNT-IDENTITY.md) | Add several accounts per provider where permitted and select one per operation. |
| F05 | 03 | [Credential Lifecycle Manager](MULTI-ACCOUNT-IDENTITY.md) | Inspect scopes, rotate, revoke and reconnect without confusing identities. |
| F06 | 03 | [Account Access Timeline](MULTI-ACCOUNT-IDENTITY.md) | Review which account a device, agent or connector used and disconnect it. |
| F08 | 03 | [Independent Policy Enforcement Engine](SECURITY-AND-PRIVACY.md) | Receive a reasoned decision before data or actions leave a boundary. |
| F09 | 03 | [Context Firewall](SECURITY-AND-PRIVACY.md) | Inspect withheld fields before generation or tool use. |
| F12 | 03 | [Data Classification and Lifecycle Engine](DATA-GOVERNANCE.md) | See labels and expiry on saved objects. |
| F13 | 03 | [Privacy Impact Preview](DATA-GOVERNANCE.md) | Review the exact recipient, fields and cost before agreeing. |
| F14 | 03 | [Consent Ledger](DATA-GOVERNANCE.md) | Inspect and withdraw grants by purpose and account. |
| F01 | 04 | [Android shell and navigation](ANDROID-ARCHITECTURE.md) | Open a conversation or task from a verified link and return to the same workspace. |
| F52 | 04 | [Personal Command Center](COMMAND-CENTERS.md) | Start chat, choose a model, find recent work and inspect privacy. |
| F56 | 04 | [Design tokens and adaptive navigation](DESIGN-SYSTEM.md) | Use consistent readable components on phones, tablets and foldables. |
| F57 | 04 | [Appearance Studio and theme continuity](APPEARANCE-STUDIO.md) | Preview, apply and undo themes while continuing a session. |
| F59 | 04 | [Accessible interaction](ACCESSIBILITY.md) | Navigate, approve and stop using TalkBack, keyboard or Switch Access. |
| F60 | 04 | [Localization](ACCESSIBILITY.md) | Change language independently from model and speech locale. |
| F16 | 05 | [AI chat](AI-ECOSYSTEM.md) | Create, search, branch, edit, attach, stream, stop and resume conversations. |
| F17 | 05 | [Model marketplace](AI-ECOSYSTEM.md) | Compare, download, verify, update and remove local models or connect hosted ones. |
| F18 | 05 | [Local AI runtimes](AI-ECOSYSTEM.md) | Choose offline inference and see memory fit before loading. |
| F19 | 05 | [Cloud, custom and self-hosted models](AI-ECOSYSTEM.md) | Select a hosted provider or explicitly trusted private endpoint. |
| F20 | 05 | [Universal model router](MODEL-ROUTING.md) | Choose a pinned route or inspect an automatic recommendation. |
| F21 | 05 | [Model Drift Monitor](MODEL-ROUTING.md) | See warnings and pin or retire a deteriorating revision. |
| F58 | 05 | [Device adaptation](DEVICE-INTELLIGENCE.md) | See why an effect or model is limited and choose a lower load. |
| F65 | 05 | [Prompt Regression Testing](TESTING-AND-QUALITY.md) | Review quality changes before a model or prompt update. |
| F15 | 06 | [Data Flow Explorer](DATA-GOVERNANCE.md) | Follow a result from source to model, tool and storage. |
| F22 | 06 | [Personal memory](MEMORY-AND-KNOWLEDGE.md) | Pin, correct, forget or pause saved facts and inspect their source. |
| F23 | 06 | [Personal knowledge](MEMORY-AND-KNOWLEDGE.md) | Import selected documents and search with source passages. |
| F24 | 06 | [Knowledge graph](MEMORY-AND-KNOWLEDGE.md) | Browse relationships and distinguish explicit links from suggestions. |
| F25 | 06 | [Selective Memory Deletion](MEMORY-AND-KNOWLEDGE.md) | Erase a fact and see derivative and remote cleanup progress. |
| F67 | 06 | [Citation Verification](TESTING-AND-QUALITY.md) | Follow claims to accessible passages with dates. |
| F26 | 07 | [Local and cloud speech recognition](VOICE-ECOSYSTEM.md) | Select input language, see a microphone indicator and edit the transcript. |
| F27 | 07 | [Voice playback and identity](VOICE-ECOSYSTEM.md) | Preview voices and interrupt local or cloud speech. |
| F28 | 07 | [Assistant Identity Studio](VOICE-ECOSYSTEM.md) | Create and compare personas with explicit voice and memory choices. |
| F10 | 08 | [Agent and Tool Isolation](SECURITY-AND-PRIVACY.md) | Inspect the tools and datasets available to each participant. |
| F29 | 08 | [Agent Studio](AGENT-AND-SWARM-SYSTEM.md) | Define agents, simulate a goal and inspect version differences. |
| F30 | 08 | [Skills Studio](AGENT-AND-SWARM-SYSTEM.md) | Compose reusable typed steps with test cases. |
| F31 | 08 | [Agents and subagents](AGENT-AND-SWARM-SYSTEM.md) | Delegate a step and inspect responsibility, cost and progress. |
| F32 | 08 | [Teams and swarm orchestration](AGENT-AND-SWARM-SYSTEM.md) | Compare parallel findings and resolve disagreement. |
| F53 | 08 | [Mission Control](COMMAND-CENTERS.md) | Inspect a task tree, approvals, evidence and stop controls. |
| F68 | 08 | [Agent Completion Verification](TESTING-AND-QUALITY.md) | Distinguish complete, partial and uncertain outcomes. |
| F33 | 09 | [Workflow and agent marketplace](AGENT-AND-SWARM-SYSTEM.md) | Review, install, pin, fork and roll back reusable workflows and agents. |
| F34 | 09 | [Universal execution engine](UNIVERSAL-EXECUTION-ENGINE.md) | Preview, approve, track and verify one action or a sequence. |
| F35 | 09 | [Browser operation](UNIVERSAL-EXECUTION-ENGINE.md) | Review an origin, inspect a proposed change and take over. |
| F36 | 09 | [Computer operation](UNIVERSAL-EXECUTION-ENGINE.md) | Pair a supported host and approve a visible, scoped session. |
| F37 | 09 | [Action Undo Manager](UNIVERSAL-EXECUTION-ENGINE.md) | See undo availability, deadline and remaining effects. |
| F38 | 09 | [Universal connectors](CONNECTOR-ECOSYSTEM.md) | Connect productivity, storage, developer and model services and inspect per-action support. |
| F39 | 09 | [Connector Supply-Chain Security](CONNECTOR-ECOSYSTEM.md) | Review risk, update differences and quarantine status. |
| F40 | 09 | [Publisher verification and signed packages](CONNECTOR-ECOSYSTEM.md) | Inspect publisher evidence, signature status and version history. |
| F66 | 09 | [Tool Accuracy Testing](TESTING-AND-QUALITY.md) | See which actions have verified contract support. |
| F41 | 10 | [Image Studio](STUDIOS.md) | Generate, mask, edit, compare and export image revisions. |
| F42 | 10 | [Video Studio](STUDIOS.md) | Arrange clips, storyboard, caption, preview and render. |
| F43 | 10 | [Document Studio](STUDIOS.md) | Extract, annotate, draft and export with page references. |
| F44 | 10 | [Coding Studio](STUDIOS.md) | Explain a selected project, propose diffs and review test results. |
| F45 | 10 | [Research Studio](STUDIOS.md) | Plan queries, compare conflicting evidence and export cited findings. |
| F46 | 10 | [Translation Studio](STUDIOS.md) | Translate segments, edit a glossary and compare originals. |
| F47 | 10 | [Creative Studio](STUDIOS.md) | Develop briefs, outlines, storyboards and alternate drafts. |
| F48 | 11 | [Durable background jobs](BACKGROUND-AUTONOMY.md) | Leave a task, return to progress and approve a pending step. |
| F49 | 11 | [Autonomous Operations Safety Layer](BACKGROUND-AUTONOMY.md) | Choose autonomy, set limits and inspect remaining spend. |
| F50 | 11 | [Circuit breakers and emergency stop](BACKGROUND-AUTONOMY.md) | Stop an account, task tree or all operations and see pending effects. |
| F51 | 11 | [Cross-device continuity](BACKGROUND-AUTONOMY.md) | Hand off a draft, selected model or checkpoint to an enrolled device. |
| F54 | 11 | [Background Job Dashboard](COMMAND-CENTERS.md) | Filter by device, account, next eligible run, cost and failure. |
| F61 | 11 | [Sync and Conflict Resolution Engine](RELIABILITY-AND-RECOVERY.md) | Compare versions, resolve conflicts and remove enrolled devices. |
| F55 | 12 | [AI Activity Replay](COMMAND-CENTERS.md) | Follow inputs by reference, decisions, tool results, redactions and outcomes. |
| F62 | 12 | [Backup Integrity Verification](RELIABILITY-AND-RECOVERY.md) | See backup age, included data and last restore drill. |
| F63 | 12 | [Disaster recovery and rollback](RELIABILITY-AND-RECOVERY.md) | Restore selected content and see unrecovered items. |
| F64 | 12 | [Diagnostics and reliability](RELIABILITY-AND-RECOVERY.md) | Inspect failures and export a redacted support bundle. |
| F69 | 13 | [Android Compatibility Lab](COMPATIBILITY-MATRIX.md) | See support and limitations per device and feature. |
| F70 | 14 | [Reproducible Release Engineering](RELEASE-ENGINEERING.md) | Inspect source revision, signer, provenance and known issues. |
| F71 | 14 | [Software Bill of Materials](RELEASE-ENGINEERING.md) | Review dependencies and notices per distributed variant. |
| F72 | 14 | [Dependency and license scanning](RELEASE-ENGINEERING.md) | Understand blocked components and approved exceptions. |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Implementation Roadmap](IMPLEMENTATION-ROADMAP.md)
