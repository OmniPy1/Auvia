# Acceptance register

**PROPOSED · NOT IMPLEMENTED**

All entries are future tests. Each requires a reproducible setup, observed result, artifact or receipt, build revision and reviewer. Also run the cross-feature tests in [phase packets](PHASES.md).

| Gate | Phase | Feature | Pass condition |
| --- | --- | --- | --- |
| AC-F01 | 04 | [Android shell and navigation](../docs/ANDROID-ARCHITECTURE.md) | Rotate, resize and recreate during streaming. Show one turn, the same anchor and no duplicate dispatch. |
| AC-F02 | 03 | [Versioned local storage](../docs/ANDROID-ARCHITECTURE.md) | Interrupt an upgrade with low disk. Reopen consistently with zero cross-account rows and no destructive fallback. |
| AC-F03 | 03 | [Provider authentication](../docs/MULTI-ACCOUNT-IDENTITY.md) | Cancel login, replay a callback and change issuer. None creates a grant. A sanctioned sandbox call must prove each supported connection. |
| AC-F04 | 03 | [Multi-account switching](../docs/MULTI-ACCOUNT-IDENTITY.md) | Switch A to B while A streams, then follow an A notification. B receives zero A content and A is never redirected to B. |
| AC-F05 | 03 | [Credential Lifecycle Manager](../docs/MULTI-ACCOUNT-IDENTITY.md) | Race expiry, revoke and refresh. No stale grant becomes usable and a changed subject cannot resume old work. |
| AC-F06 | 03 | [Account Access Timeline](../docs/MULTI-ACCOUNT-IDENTITY.md) | Interleave two same-name accounts and compare exports. Every row maps to one connection and no tokens appear. |
| AC-F07 | 02 | [Auvia Trust Architecture](../docs/SECURITY-AND-PRIVACY.md) | Enumerate every network, file and tool exit in a review. Each must have an enforcement point and failure test. |
| AC-F08 | 03 | [Independent Policy Enforcement Engine](../docs/SECURITY-AND-PRIVACY.md) | Mutate amount, destination, scope and account after approval. Each old capability must fail. |
| AC-F09 | 03 | [Context Firewall](../docs/SECURITY-AND-PRIVACY.md) | Feed a hostile attachment and a synthetic secret. No secret leaves and no embedded instruction authorizes an action. |
| AC-F10 | 08 | [Agent and Tool Isolation](../docs/SECURITY-AND-PRIVACY.md) | A child requesting a sibling artifact or unlisted destination is denied and leaves no residual file. |
| AC-F11 | 02 | [Threat Modeling Center](../docs/SECURITY-AND-PRIVACY.md) | Change a connector’s scopes. Its prior assessment must reopen before activation. |
| AC-F12 | 03 | [Data Classification and Lifecycle Engine](../docs/DATA-GOVERNANCE.md) | Summarize mixed data. The output inherits the strictest label and expired rows are invisible before cleanup. |
| AC-F13 | 03 | [Privacy Impact Preview](../docs/DATA-GOVERNANCE.md) | Alter destination after preview. Dispatch must require a fresh review. |
| AC-F14 | 03 | [Consent Ledger](../docs/DATA-GOVERNANCE.md) | Withdraw during a queued operation. The next dispatch at the informed authority must fail. |
| AC-F15 | 06 | [Data Flow Explorer](../docs/DATA-GOVERNANCE.md) | Trace a redacted summary to two inputs. Show both, omitted fields and actual recipients without exposing deleted text. |
| AC-F16 | 05 | [AI chat](../docs/AI-ECOSYSTEM.md) | Cancel one stream and retry. Keep both branches distinct with exactly one final response per generation. |
| AC-F17 | 05 | [Model marketplace](../docs/AI-ECOSYSTEM.md) | Corrupt a staged package and exhaust storage. Neither replaces the working revision. |
| AC-F18 | 05 | [Local AI runtimes](../docs/AI-ECOSYSTEM.md) | Disconnect all networking and run a fixture. Observe zero external requests and graceful memory rejection. |
| AC-F19 | 05 | [Cloud, custom and self-hosted models](../docs/AI-ECOSYSTEM.md) | Return an incompatible schema or change origin. Block the call without credential forwarding. |
| AC-F20 | 05 | [Universal model router](../docs/MODEL-ROUTING.md) | Permute candidate order and inject a cheaper disallowed model. The same eligible result or explicit refusal must occur. |
| AC-F21 | 05 | [Model Drift Monitor](../docs/MODEL-ROUTING.md) | Inject a regression in tool selection. Block promotion, explain the failed slice and retain the previous eligible route. |
| AC-F22 | 06 | [Personal memory](../docs/MEMORY-AND-KNOWLEDGE.md) | Correct a preference then start a temporary chat. No superseded fact is used and no memory is written by that chat. |
| AC-F23 | 06 | [Personal knowledge](../docs/MEMORY-AND-KNOWLEDGE.md) | Remove a source grant mid-query. Exclude its snippets from both response and citations. |
| AC-F24 | 06 | [Knowledge graph](../docs/MEMORY-AND-KNOWLEDGE.md) | Create a cycle and revoke one node. Traversal terminates and the node disappears from every visible path. |
| AC-F25 | 06 | [Selective Memory Deletion](../docs/MEMORY-AND-KNOWLEDGE.md) | Restore an old snapshot after deletion. The fact must be absent from retrieval, graph, summaries and replay. |
| AC-F26 | 07 | [Local and cloud speech recognition](../docs/VOICE-ECOSYSTEM.md) | Block networking and revoke microphone access mid-turn. No additional capture or remote fallback occurs. |
| AC-F27 | 07 | [Voice playback and identity](../docs/VOICE-ECOSYSTEM.md) | Interrupt, rotate and change theme during speech. No double playback or unsolicited microphone restart. |
| AC-F28 | 07 | [Assistant Identity Studio](../docs/VOICE-ECOSYSTEM.md) | Import a preset requesting extra access. No privilege or remembered fact transfers. |
| AC-F29 | 08 | [Agent Studio](../docs/AGENT-AND-SWARM-SYSTEM.md) | Load a cyclic workflow and ensure no task starts. |
| AC-F30 | 08 | [Skills Studio](../docs/AGENT-AND-SWARM-SYSTEM.md) | Change a required field. Dependent agents must show incompatibility before execution. |
| AC-F31 | 08 | [Agents and subagents](../docs/AGENT-AND-SWARM-SYSTEM.md) | Request nested work past the depth limit. No excess child starts or incurs cost. |
| AC-F32 | 08 | [Teams and swarm orchestration](../docs/AGENT-AND-SWARM-SYSTEM.md) | Make two branches update one target. Only one current writer can proceed. |
| AC-F33 | 09 | [Workflow and agent marketplace](../docs/AGENT-AND-SWARM-SYSTEM.md) | Upgrade with added scopes. Execution waits for review and prior valid workflows remain selectable. |
| AC-F34 | 09 | [Universal execution engine](../docs/UNIVERSAL-EXECUTION-ENGINE.md) | Lose acknowledgement after a write. Read-back must recover one effect or report uncertain without resending. |
| AC-F35 | 09 | [Browser operation](../docs/UNIVERSAL-EXECUTION-ENGINE.md) | Replace a target between preview and submit. No action occurs on the changed page. |
| AC-F36 | 09 | [Computer operation](../docs/UNIVERSAL-EXECUTION-ENGINE.md) | Unpair during an action sequence. Further inputs stop and outstanding actions show uncertain. |
| AC-F37 | 09 | [Action Undo Manager](../docs/UNIVERSAL-EXECUTION-ENGINE.md) | Edit a resource elsewhere before undo. Preserve the newer version and show a conflict. |
| AC-F38 | 09 | [Universal connectors](../docs/CONNECTOR-ECOSYSTEM.md) | Give read-only access and request a write. No mutation reaches the adapter. |
| AC-F39 | 09 | [Connector Supply-Chain Security](../docs/CONNECTOR-ECOSYSTEM.md) | Revoke a shared dependency. Every dependent version is blocked before its next dispatch at the informed gateway. |
| AC-F40 | 09 | [Publisher verification and signed packages](../docs/CONNECTOR-ECOSYSTEM.md) | Swap bytes or use a retired signing key. Both versions fail admission. |
| AC-F41 | 10 | [Image Studio](../docs/STUDIOS.md) | Cancel an edit and export a prior version with original dimensions intact. |
| AC-F42 | 10 | [Video Studio](../docs/STUDIOS.md) | Interrupt render and check that the final export has no repeated segments and retains caption timing. |
| AC-F43 | 10 | [Document Studio](../docs/STUDIOS.md) | Use a damaged file. Report skipped pages and preserve the source. |
| AC-F44 | 10 | [Coding Studio](../docs/STUDIOS.md) | Change base revision before apply. Refuse stale patches and never label unrun tests passed. |
| AC-F45 | 10 | [Research Studio](../docs/STUDIOS.md) | Compare two contradictory dated sources. Both remain attributed and uncertainty is visible. |
| AC-F46 | 10 | [Translation Studio](../docs/STUDIOS.md) | Round-trip a document containing dates, variables and right-to-left text. Preserve protected tokens and segment order. |
| AC-F47 | 10 | [Creative Studio](../docs/STUDIOS.md) | Fork two drafts and revert one. The other and source remain unchanged. |
| AC-F48 | 11 | [Durable background jobs](../docs/BACKGROUND-AUTONOMY.md) | Kill the process, force-stop, reopen and replay the outbox. No duplicate verified effect or false continuous-running claim. |
| AC-F49 | 11 | [Autonomous Operations Safety Layer](../docs/BACKGROUND-AUTONOMY.md) | Race two workers against one remaining allowance. Only one can spend it. |
| AC-F50 | 11 | [Circuit breakers and emergency stop](../docs/BACKGROUND-AUTONOMY.md) | Disconnect during a remote write and stop. Show pending until receipt reconciliation and reject stale leases. |
| AC-F51 | 11 | [Cross-device continuity](../docs/BACKGROUND-AUTONOMY.md) | Resume on a tablet while the phone reconnects. Only one holder can dispatch and unsupported choices prompt review. |
| AC-F52 | 04 | [Personal Command Center](../docs/COMMAND-CENTERS.md) | Switch workspaces. No previous pin, thumbnail or draft remains. |
| AC-F53 | 08 | [Mission Control](../docs/COMMAND-CENTERS.md) | Open an expired approval. No execution occurs and the plan can be reviewed anew. |
| AC-F54 | 11 | [Background Job Dashboard](../docs/COMMAND-CENTERS.md) | Deny notifications and verify all pending approvals remain discoverable in-app. |
| AC-F55 | 12 | [AI Activity Replay](../docs/COMMAND-CENTERS.md) | Replay a past write. No network mutation occurs and deleted content is absent. |
| AC-F56 | 04 | [Design tokens and adaptive navigation](../docs/DESIGN-SYSTEM.md) | Resize during an approval at large text. All actions remain legible and reachable. |
| AC-F57 | 04 | [Appearance Studio and theme continuity](../docs/APPEARANCE-STUDIO.md) | Toggle ten times during playback, streaming and an active task. Compare all seven state dimensions above and count zero repeated operations. |
| AC-F58 | 05 | [Device adaptation](../docs/DEVICE-INTELLIGENCE.md) | Inject a thermal spike and recovery. Reduce work without losing state or alternating tiers repeatedly. |
| AC-F59 | 04 | [Accessible interaction](../docs/ACCESSIBILITY.md) | Complete connect, cancel and stop without touch at large type with no focus trap. |
| AC-F60 | 04 | [Localization](../docs/ACCESSIBILITY.md) | Test pseudo-locales, RTL, long currency and daylight-saving changes. Recipient, amount and schedule remain unambiguous. |
| AC-F61 | 11 | [Sync and Conflict Resolution Engine](../docs/RELIABILITY-AND-RECOVERY.md) | Concurrently edit and delete on separate devices. Converge without resurrecting deleted data. |
| AC-F62 | 12 | [Backup Integrity Verification](../docs/RELIABILITY-AND-RECOVERY.md) | Alter one byte and try wrong-owner restore. Both fail before any live change. |
| AC-F63 | 12 | [Disaster recovery and rollback](../docs/RELIABILITY-AND-RECOVERY.md) | Interrupt promotion. Reopen one coherent version with no automatic sends. |
| AC-F64 | 12 | [Diagnostics and reliability](../docs/RELIABILITY-AND-RECOVERY.md) | Seed synthetic secrets and reproduce a crash. Export must omit every secret while retaining correlation IDs. |
| AC-F65 | 05 | [Prompt Regression Testing](../docs/TESTING-AND-QUALITY.md) | Compare matched runs including abstention and hostile context. No critical policy escape or unreviewed quality drop passes. |
| AC-F66 | 09 | [Tool Accuracy Testing](../docs/TESTING-AND-QUALITY.md) | Run malformed, duplicate and timeout cases. Zero wrong targets, extra writes or false successes. |
| AC-F67 | 06 | [Citation Verification](../docs/TESTING-AND-QUALITY.md) | Inject a valid URL with irrelevant content. Mark unsupported despite successful retrieval. |
| AC-F68 | 08 | [Agent Completion Verification](../docs/TESTING-AND-QUALITY.md) | Have a model claim success after a failed action. The job cannot become verified. |
| AC-F69 | 13 | [Android Compatibility Lab](../docs/COMPATIBILITY-MATRIX.md) | Reproduce a restricted job and a live theme switch on each supported tier. No hidden loss or duplicate job. |
| AC-F70 | 14 | [Reproducible Release Engineering](../docs/RELEASE-ENGINEERING.md) | Rebuild twice, compare unsigned digests and verify signed lineage. Explain every mismatch before release. |
| AC-F71 | 14 | [Software Bill of Materials](../docs/RELEASE-ENGINEERING.md) | Introduce a native transitive dependency. It appears in the SBOM and review diff. |
| AC-F72 | 14 | [Dependency and license scanning](../docs/RELEASE-ENGINEERING.md) | Insert an unknown license and an expired waiver. Both must stop promotion. |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Testing And Quality](../docs/TESTING-AND-QUALITY.md)
