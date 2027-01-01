# Auvia

**Your Personal AI Ecosystem**

*Your AI. Your models. Your rules.*

Intelligence without boundaries.

Auvia is a native Android project for choosing models, managing personal knowledge, creating across media and supervising delegated tasks. A user should always know which account will act, what data will leave the device and how to stop the work.

**Private Android 0.25.0 · Verified candidate**

Last independently verified candidate: 0.25.0 (404 tests; [run 52887460674](https://github.com/OmniPy1/Auvia/actions/runs/52887460674)). All requested versions 0.14.7–0.25.0 passed in order. [Candidate archive](https://github.com/OmniPy1/Auvia/actions/runs/52887460674/artifacts/18299645354). One-time encrypted direct Wi-Fi chat/note exchange has explicit review and non-overwriting merge; persistent full sync and physical-device verification remain open. Option B branding is shared across launcher, startup, setup, empty chat and widgets.

[Owner-approved 1.0.0 completion contract](planning/RELEASE-1.0.0.md) · [Two-stage development workflow](planning/DEVELOPMENT-WORKFLOW.md) · [Product review and 16 prioritized updates](planning/PRODUCT-REVIEW.md) · [Verification record](planning/VERIFICATION.md)

Tap the magnifier for conversation search. Drag across the icons to preview a destination and lift to switch. Open **Settings → Personal → Navigation & layout** to change the shortcuts, feedback, starting tab or full-screen chat.

Open Studio → Connectors to search built-in connectors, install endpoint configurations, or build a bounded approved workflow. The on-device model can propose tool choices, not run them. Every action requires exact review; the encrypted history records outcomes and flags interrupted writes for reconciliation. Custom endpoints support HTTPS JSON GET/POST/PUT/PATCH with optional bearer or supported key headers; not arbitrary OAuth, file uploads, or every API protocol. Remote MCP and Google read-only controls remain separate.

For GitHub developer tools, open Studio → System → GitHub → Manage connections. Choose a scoped account and repository, review the exact operation, and approve each request. Read code and logs, prepare a diagnosis draft, and explicitly submit file commits, branches, issues, pull requests or workflow dispatches. Provider permissions and live account checks still apply.

For online chat, tap the model name or icon → **Online models**. Choose a direct provider and securely save your own API key. Optional local or Open WebUI servers are separate. For a live forecast, ask “What's the weather?” and choose a city or approximate location. See [live lookups](MODEL-GUIDE.md#live-lookups).

Strict offline mode is available in Privacy. It blocks Auvia-controlled network traffic, but is not device-wide airplane mode.

For offline chat, tap the model in the composer and choose **Download or import**. See [setup, limits and model sources](MODEL-GUIDE.md). Before building, run `bash scripts/prepare-models.sh --test` and follow the [build instructions](PREVIEW.md).

For neural speech, open **Settings → Personal → Voice → Voices → Get voices**. Review the terms before downloading the English Supertonic 2 or 3 pack. Tap the single waveform in Chat to speak. [Voice setup and controls](MODEL-GUIDE.md#give-a-model-a-voice) includes the conditions for hands-free use.

Auvia allows screenshots and screen recording across chat, voice, and Live, even with app lock enabled. Anything visible may appear in captures. Android system prompts and other apps may restrict capture. The [installation guide](PREVIEW.md) explains how to keep earlier data and how to try draft workflows.

The [planning baseline](https://github.com/OmniPy1/Auvia/tree/1189d83f478b6c3fc5e3a26b155f6571c6d9d6ed) predates implementation. The specifications below describe the full target. See [installation and feature coverage](PREVIEW.md) and the [model, voice and file guide](MODEL-GUIDE.md) before using private data.

| Start here | What to review |
| --- | --- |
| [Interface reference](planning/INTERFACE-REFERENCES.md) | Chat, voice, navigation and settings design intent from the private screenshots |
| [Remaining delivery work](planning/DELIVERY.md) and [expanded audit](planning/DIRECTIVE-AUDIT.md) | Current gaps, priority order and evidence needed across all 29 sections |
| [Build and validation record](planning/VERIFICATION.md) | Build outcomes, checksums and outstanding checks |
| [Master blueprint](docs/MASTER-BLUEPRINT.md) | Scope, decision rules and complete reading map |
| [Product vision](docs/PRODUCT-VISION.md) and [feature inventory](docs/COMPLETE-FEATURE-INVENTORY.md) | 72 outcomes and subsystem specifications |
| [System architecture](docs/SYSTEM-ARCHITECTURE.md) | State ownership and six architecture views |
| [Trust architecture](docs/SECURITY-AND-PRIVACY.md) and [governance](docs/DATA-GOVERNANCE.md) | Access, privacy and accountability |
| [Roadmap](docs/IMPLEMENTATION-ROADMAP.md) and [acceptance register](planning/ACCEPTANCE-CRITERIA.md) | 14 phases and evidence gates |
| [Research](docs/RESEARCH-REFERENCES.md) and [open decisions](docs/RISKS-AND-OPEN-DECISIONS.md) | Evidence, compatibility and unresolved questions |

[Contributing](CONTRIBUTING.md) · [Security](SECURITY.md) · [Licensing](LICENSE-DECISION.md) · [Change history](CHANGELOG.md)

- **Model marketplace:** eight featured public GGUF repositories and searchable Hugging Face discovery. Select a repository to inspect reported license, revision, quantization, file size and any published context or parameter count. Downloads require reviewed SHA-256, exact size, valid single-file GGUF, current device budget and an on-device load test. Search and viewing metadata send no chat or keys. Remote providers offer searchable account catalogs, descriptions and origin-bound favorites. Online weights are never installed locally. No verified performance claim is made for the featured models; unsupported, gated and image/adapter-only files are not directly installable.
- **Connected work:** encrypted multi-server MCP registry (six HTTPS endpoints), explicit one-request approval and cancellation, bounded public tool results, local specialist runs bound to one model and current draft, and explicit project work-product saving from agent or workflow outputs. Remote requests may have reached the server even when cancelled locally.

- **Release hardening:** private release discovery selects the newest published personal version and requires exact GitHub asset byte count and SHA-256 in addition to same-package, same-signer and newer-APK checks. Downloads/copies are cancellable before installer commit, and Android still requires confirmation. A signed local APK remains the fallback. No owner certificate is generated or claimed by the candidate.
- **Encrypted recovery:** a separate Verify encrypted backup action authenticates and decodes a copy without importing any text. Import reports completion only after the exact encrypted workspace save is confirmed; if it cannot be confirmed, a warning is shown. Project instructions and work history survive a project with no remaining chats, subject to explicit backup selections.
- **Adaptive experience:** Android's remove-animations setting layers over the saved Auvia motion choice, including the setup/Home ribbon and voice visual. Narrow/landscape windows use the measured available space; the rail appears on suitable landscape and tablet windows. Right-to-left dock preview follows the selected position. Native GGUF request budgets account for reported thermal pressure and battery saver in addition to memory. No FPS, battery or thermal benchmark on physical hardware is claimed.
- **Android shortcut integrity:** internal widget, tile and bubble launches carry a device-local authenticated payload. Unsigned or changed launch parameters cannot inject text, select a saved chat, invoke a model request, or open the camera. Existing widgets refresh on the next Auvia launch.
