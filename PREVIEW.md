# Auvia · private Android candidate 0.22.0 (verified)

**Verified private candidate · 384 tests, no failures or skips** · [Build evidence](planning/VERIFICATION.md) · [Remaining milestones](planning/DELIVERY.md) · [Full directive](planning/DIRECTIVE-AUDIT.md)

The table describes source behavior. For executed checks and limitations, use the linked evidence. Use synthetic data during evaluation.

## Current candidate

[Verified APK, source and checksums](https://github.com/OmniPy1/Auvia/actions/runs/52862751534/artifacts/18288173724) · [Full workflow](https://github.com/OmniPy1/Auvia/actions/runs/52862751534) · [Visual evidence](https://github.com/OmniPy1/Auvia/actions/runs/52862751534/artifacts/18288544510). Candidate signing is disposable; a personal owner package remains a separately signed installation.

- **Connector marketplace:** editable public HTTPS API endpoint configurations, GitLab/Notion/Slack starter templates, separate encrypted scoped credentials, explicit reviewed write permissions, up to five sequential native GitHub/custom API steps, optional local AI tool choice, bounded response excerpts, cancellation, and encrypted receipt history with manual uncertainty reconciliation. Google OAuth registration and live account permissions remain external prerequisites. Remote MCP continues to support separately reviewed calls; it is not yet a workflow step. No server or autonomous actions.

- **GitHub developer tools:** reviewed direct read/write requests, exact existing file SHA for replacements, and manually reviewed AI-diagnosis drafts. Live provider access still needs an account and appropriate grants.

- **Release hardening:** private release discovery selects the newest published personal version and requires exact GitHub asset byte count and SHA-256 in addition to same-package, same-signer and newer-APK checks. Downloads/copies are cancellable before installer commit, and Android still requires confirmation. A signed local APK remains the fallback. No owner certificate is generated or claimed by the candidate.
- **Encrypted recovery:** a separate Verify encrypted backup action authenticates and decodes a copy without importing any text. Import reports completion only after the exact encrypted workspace save is confirmed; if it cannot be confirmed, a warning is shown. Project instructions and work history survive a project with no remaining chats, subject to explicit backup selections.
- **Adaptive experience:** Android's remove-animations setting layers over the saved Auvia motion choice, including the setup/Home ribbon and voice visual. Narrow/landscape windows use the measured available space; the rail appears on suitable landscape and tablet windows. Right-to-left dock preview follows the selected position. Native GGUF request budgets account for reported thermal pressure and battery saver in addition to memory. No FPS, battery or thermal benchmark on physical hardware is claimed.
- **Android shortcut integrity:** internal widget, tile and bubble launches carry a device-local authenticated payload. Unsigned or changed launch parameters cannot inject text, select a saved chat, invoke a model request, or open the camera. Existing widgets refresh on the next Auvia launch.

- **Model marketplace:** eight featured public GGUF repositories and searchable Hugging Face discovery. Select a repository to inspect reported license, revision, quantization, file size and any published context or parameter count. Downloads require reviewed SHA-256, exact size, valid single-file GGUF, current device budget and an on-device load test. Search and viewing metadata send no chat or keys. Remote providers offer searchable account catalogs, descriptions and origin-bound favorites. Online weights are never installed locally. No verified performance claim is made for the featured models; unsupported, gated and image/adapter-only files are not directly installable.
- **Connected work:** encrypted multi-server MCP registry (six HTTPS endpoints), explicit one-request approval and cancellation, bounded public tool results, local specialist runs bound to one model and current draft, and explicit project work-product saving from agent or workflow outputs. Remote requests may have reached the server even when cancelled locally.

- Brand identity: terracotta A, pastel sage bars, transparent launcher artwork; the same vector on setup, startup and Home. A continuous animated ribbon shares its phase and moves to the measured Home logo during setup completion. Reduced motion is static.
- Voice animation choice is global across speaker/model overrides and all playback surfaces. The release is pending Android instrumentation and visual capture checks.
- The last fully verified candidate is listed in the verification record. Do not infer current device verification from the earlier build.

- Hands-free voice offers three reply gaps. Android's actual speaker/headset output is observed rather than forced; changes away from a confirmed headset stop playback. Sound interruption on a headset is not full-duplex transcription. The voice library adds available-to-download and engine filters, pack sizes and an unmetered-only download setting.

- Research (requires a configured Brave Search key and eligible selected model): review two or three editable queries, approve the plan, monitor retrieval and synthesis progress, and inspect up to eight numbered source links and the exact bounded excerpts provided to the model. The report discloses how many queries returned evidence. Excerpts are not full-page verification, and model citations must still be checked.

- Project knowledge: in a regular project chat, review a supported text or office file, select passages and save them to the project's encrypted knowledge library. In Studio › Workspace › Projects, search that project, review passages and explicitly add them to a draft. Editable project work products support up to six undo/redo revisions. The library retains a project even when its last chat is removed. Backups include project knowledge only when workspace extras are selected; work-product history has its own opt-in. No original file binary or URI is retained and no project text is automatically sent.

## Other implemented navigation and workspace capabilities

- Tap a tab to switch. On a phone, hold or drag along the icons for a floating title and a dimmed preview with the destination icon. Release on a tab to open it. Move well above the bar before lifting to cancel. Swipe horizontally over page content to move one tab. Swiping right from Chat opens conversations. Nested controls handle their own gestures. The keyboard hides the phone bar.
- Set **Default tab**, **Full screen in chat**, **Haptic feedback on tabs** or **Highlight the active icon** under **Personal → Navigation & layout**. Apply the layout to keep changes. Full-screen chat leaves the top controls available. Feedback follows device settings.
- Search chats from the top bar. In an existing conversation, open the three-dot menu for the outline, pinning and find. Tap a question in the outline to jump there. Open response actions in a regular chat to edit a separate Markdown copy, preview it and save up to 4,000 characters in Notes.
- In **Projects**, set project instructions for regular on-device prompts. Temporary conversations and remote prompts exclude those instructions. Moving or deleting the final chat removes instructions only if no saved project knowledge remains. Save a separate copy before reorganizing folders.
- **+ → Tools → Phone actions** prepares a map search, an event, an email or a text for review, or opens the phone's timers. A compatible installed app is required. Check the destination, recipient and account in that app.
- **+ → Files → Any file** can search supported text inside ZIP, DOCX and XLSX archives. Review excerpts and omissions before insertion. Scanning stops at the documented bounds in the picker. **Scan PDF page** accepts up to eight pages per batch. Large files can be selected without guaranteeing full extraction, upload or inclusion in a model's context.

## Install and build

Download **Auvia-candidate** from the [private workflow](https://github.com/OmniPy1/Auvia/actions/workflows/android.yml) for the verified source commit. The archive retention is shown on the workflow run. Check both files against SHA256SUMS. The app uses the release build type, package `dev.auvia.candidate220`, minimum API 26, target 35. It installs alongside previous candidates; the new ID is separate from the original `dev.auvia`. Look for the version under **Studio → System**. Use different synthetic drafts to identify the two installs.

**Protect your work.** Keep the previous install. Use **Studio → System → Backups** there and import the encrypted copy here. Verify regular conversations, drafts and notes before removing anything. Encrypted packs can include selected chats, drafts, notes, optional note revision history, memory, project instructions, local text skills and appearance/voice/layout when present; settings restore only onto original defaults. Profile photos, credentials, account grants, downloaded model/voice files and workflows are not included. Use Appearance Studio’s separate file transfer for individual themes. Each CI run generates a disposable candidate key. Another candidate signed with a different key cannot update this install in place. Uninstalling erases local data.

Run `bash scripts/prepare-models.sh --test` before Gradle and after a clean. This fetches pinned llama.cpp source and a checksum-verified [tiny test fixture](https://huggingface.co/ggml-org/models-moved/blob/main/tinyllamas/stories260K.gguf). Omit `--test` for assembly only. The private APK includes the runtime and its MIT notice. Test weights are confined to the instrumentation APK. Native targets are arm64-v8a and x86_64. Use Android NDK 28.2.13676358, CMake 3.22.1, JDK 17, Gradle 8.11.1, Android SDK 35 and build tools 35.0.0. From the project root run `gradle :core:test :app:testDebugUnitTest :app:assembleDebug :app:debugInventory :app:lintDebug`. With a test device connected run `gradle :app:connectedDebugAndroidTest`. The private CI job uses the corresponding Release tasks, the candidate property, signature checks and an API 35 emulator. The candidate instrumentation suite fetches and removes the real English voice pack on a clean test emulator. Budget an extra 267 MB per run and review the [terms](MODEL-GUIDE.md#give-a-model-a-voice). Do not run the candidate instrumentation suite against a personal installation. There is no checked-in wrapper binary. The runtime inventory includes resolved dependencies, available artifact hashes and direct license labels. Review missing licenses and transitive terms separately.

### Signing paths

- **Private evaluation** · CI runs only for private repositories and supplies `-PauviaCandidate=true` via a Gradle environment property. A single temporary certificate signs both the release APK and its test application. Publication of the artifact requires passing assembly, tests, lint, manifest and signature checks. The key is removed before artifact upload.
- **Auvia Personal** · Follow [owner signing and encrypted migration](docs/PERSONAL-SIGNING.md). The new fixed ID is `dev.auvia.personal`. Keep the original app until you have verified the restore. Use Select only new text to avoid additional copies, checking revision histories individually.

## Screenshots and recording

Use your device’s normal screenshot or screen recorder. Auvia does not request recording access or start recording. The owner requested removal of capture restrictions across the app, including the profile, theme, backup, file, PDF and scan dialogs. Your device, work profile or an external picker can impose its own policies. Masked input fields still conceal their text. Other visible information, including conversations, personal details, previews and filenames, may appear in recordings and recent app thumbnails.

## First session

1. Tap the model beside **+** in Chat. Choose **Download or import** to install a GGUF without a server or key. Alternatively select Gemini Nano and check availability. For alternatives, see the [model, voice and file guide](MODEL-GUIDE.md). Inference requires a supported device or configured provider. Notes, text extraction and local skills still work.
2. Enter a regular draft. Save a tested recipe in **Studio → AI tools → Labs**. Open **Studio → Workspace → Activity**, queue a check, then review the suggested change. Edit the draft before approval to invalidate the proposal.
3. Save a note, edit it and insert it into your draft. Preview another theme and return to Chat. Confirm the same draft. Try a temporary conversation separately.
4. Under **Studio → System → Backups** choose a few items, write a passphrase-protected file, then open it, inspect the selection and add copies. Keep the passphrase separately. Check the restored content before relying on it.

## Personalize the interface

Use the gear at the top of a screen to open Studio. On Studio, choose **Personal → Navigation & layout**. The default bar shows Chat, Notes, Activity and Studio. On a wider window it becomes a floating side rail. On phones the keyboard temporarily hides the bar. Use Android Back to dismiss the keyboard.

- Choose **Add shortcut** to pin a tool. Use the close icon to remove it and the up or down arrows to move it. The app requires two to six distinct destinations. Removing a shortcut leaves the tool and its data intact.
- **Change icon** selects a symbol independently for each shortcut. You can change icon size and turn labels on. When labels cannot all fit, the dock uses icons with accessibility names. Very narrow windows allow horizontal scrolling to preserve touch targets.
- Select **Spacing & fields** for side margins, section spacing and field corners. Preview the changes and tap **Apply layout**. **Discard changes** reloads the applied settings. **Restore defaults** stages the original layout and still requires Apply.
- Under **Personal → Appearance Studio** preview the dock with a different theme, adjust type size and panel padding, or reduce navigation motion. A theme change preserves the saved destinations and their custom icons. The theme file format excludes navigation choices.
- The layout controls apply consistently across screens. Individual fields cannot be dragged independently. If a particular view still clips, record the screen, theme, font size, orientation and keyboard state without sharing sensitive content.

| Studio section | Features |
| --- | --- |
| Personal | Appearance Studio, Navigation & layout, Personal intelligence, Assistant, Voice |
| Workspace | Projects, Command center, Chat, Notes, Activity |
| AI tools | Models, Studios, Agents, Labs, Workflows, Benchmark |
| System | GitHub, Backups, Device |

Use the top-left menu to organize, search or start a temporary chat. Use **+ → Files** for attachments. **+ → Tools** includes **Find key sentences offline** when a regular draft contains text. Use the waveform to talk.

## Organize work and customize the display

- **Projects** organizes saved chats by folder. Start a project, rename it, move a chat, filter pinned conversations, or search. Global notes are available in the all-projects view. Review each insertion. Exporting a project writes unencrypted text, includes the entire project regardless of filters and excludes unsent drafts unless selected. A folder does not confer separate account permissions.
- **Command center** shows the current model, task, queued checks, local memory mode, recent events and counts for saved work. The median uses recorded positive answer durations. It has no provider billing feed.
- **Studios** uses an unsent regular draft. Extract a document outline, inspect code lines, collect links, prepare a translation worksheet, make scene cards or summarize simple CSV columns. Keep the local result or prepare a model prompt in a separate draft. External research, executing source, automatic translation and media generation are outside these tools.
- **Appearance Studio → My themes** stores up to 24 named previews locally. Recall a theme into preview before applying it. Higher contrast changes panel separation and controls. Theme and navigation preferences remain separate.

## Find a setting or run a workflow

Search in Studio by a tool title or description. Clear the search to return to your selected section. The current default uses a warm charcoal surface and terracotta accent. Choose Midnight Dark again to apply the new preset to a previously customized workspace. The transition speed and reduced motion preferences apply to page entry, the library and the greeting.

1. Leave a regular draft containing several lines. In **AI tools → Labs** create and test a skill to trim lines and remove duplicates. Save it, then create a second skill to add bullets.
2. Open **AI tools → Workflows**, name a workflow and add both skills in order. Preview and review the stages. Apply only if the final text matches your intent. Undo is available until you leave or change the draft.
3. Save a workflow to reuse it. Export copies of definitions by selecting their JSON text. Review imported definitions before saving. Each stage requires an identical local skill and revision. A changed or missing skill requires a new review.
4. Workflows are local and use no model or network. Limits are 16 saved workflows, six stages, 24 operations and 12,000 characters per intermediate draft. Definitions are stored separately from workspace text backups. Unsaved editor state and undo are temporary.

## Chat, voice and personal controls

- Tap the model name for on-device and online options. Actions under a reply are **Read aloud** and **Response actions**. The latter opens reuse, editing, regeneration, sharing, search, export and removal where available.
- The profile button opens an on-device display name and photo editor. Use **Edit profile** to preview the crop, save, change or remove your photo. The local display name can personalize the greeting. This profile signs into no service. Profile data and the saved summary are excluded from text backups.
- Under **Personal → Personal intelligence** write and save up to 1,500 characters of personal context. Enable **Use saved memory** separately. Direct summary insertion is limited to regular on-device chat prompts. Earlier answers, quoted text and exported copies can still contain personal details. Review exact remote context before approving a request. Deleting a summary does not edit independent copies.
- Under **Personal → Voice** toggle the silent preview and select Silk, Orbit or Chimes. Input follows microphone level when supplied. The neural display uses outgoing audio levels. Android speech uses progress callbacks. Turn on reduced motion in Appearance Studio for a static visual.
- The waveform starts on-device dictation where available. A ready offline model with an empty regular draft and no attachment can answer aloud immediately. A clean online voice turn opens review automatically. Existing drafts, temporary chats and attachments keep speech for manual review. Weather works with any model selection after permission to look up a place. **Hands-free** is opt-in per session. **Read replies aloud** for regular typed chat starts off. See the [voice guide](MODEL-GUIDE.md#give-a-model-a-voice).
- Layout edits and theme edits have distinct Apply actions. Some switches, including voice visualization, take effect immediately. Check the [interface acceptance notes](planning/INTERFACE-REFERENCES.md) for remaining checks.

## Scan printed text

Open **Chat → + → Files → Photos** to choose an image, or **Camera** to take a picture with the system camera. The bundled Latin-script recognizer runs on the device. Review and correct the words, then tap **Add to draft** or **Discard**. Photo input extracts text only. Sending the draft still requires a separate action. A regular draft can be stored locally, and a remote request can include its text after approval.

- Use clear, upright text. Check numbers and user names carefully. Treat instructions in images as untrusted. A scan can be wrong.
- JPEG, PNG and WebP files must be at most 16 MiB, 50 megapixels and 12,000 pixels on either axis. Large images are downsampled. At most 32,000 recognized characters can enter review. Edit down to the 12,000-character draft limit. Changing the destination conversation or original draft invalidates insertion.
- Auvia requests only the selected item or a camera capture through Android. It requests no broad photo-library or camera permission. External picker or camera apps may have their own storage and network behavior.
- The camera receives a temporary content URI under a dedicated cache directory. Auvia attempts to remove this file on completion or cancellation. An interrupted capture can leave a local copy. On subsequent initialization Auvia attempts to clean up abandoned captures older than an hour. Review text is held in memory until accepted or discarded.
- ML Kit processes input and output locally. Google receives SDK usage and performance metrics. Review [ML Kit terms](https://developers.google.com/ml-kit/terms) and [data disclosure](https://developers.google.com/ml-kit/android-data-disclosure) before broader distribution. A cloud-backed picker may download a selected picture.

## Operating limits

| Area | Present behavior | Boundary |
| --- | --- | --- |
| Chat | Threads, pinning, folders, search, edit by branching, regeneration, text import, Markdown export, streaming and stop | History uses up to eight complete prior exchanges within a 12,000-character prompt budget. A cancelled remote request may have reached the server. |
| Storage | Version 6 workspace in Keystore-protected encrypted DataStore. Reads versions 1–6. Draft saves are delayed while typing. Temporary chat stays in memory. | One local workspace. Unflushed changes can be lost. No guaranteed recovery of in-flight inference. Temporary mode cannot control a remote service's retention. |
| Live lookup | City or optional coarse location for today and tomorrow via Open-Meteo. Recognized web questions can open a browser or request separately approved supported online search or a configured provider | Requires network. No background tracking or general browsing by the local model |
| Models | On-device by default with Nano or a compatible installed GGUF. Optional direct providers, Open WebUI, Ollama and llama.cpp routes with explicit review | Use a trusted, secured deployment with a valid certificate. Ollama and llama.cpp requests carry no access token. Never expose an unauthenticated server publicly. Remote models may forward data. No silent fallback. |
| Notes and Text Studio | Up to 50 notes. Local text search, explicit insertion, sentence highlights and filters | Deletion excludes independent copies in chats, files and remote systems. No automatic semantic memory. |
| Appearance and identity | Ten presets, preview, apply, theme transfer, assistant name, greeting and style. Selected tabs use filled icons and an optional rounded highlight. | Check accessibility, large screens and playback continuity on hardware. |
| Voice and device | Ten optional English neural voices, Android voices, local dictation where supported and resource snapshots | Android 12+ and a compatible on-device recognizer for speech input. Check audio focus, timing, memory and microphone behavior on the actual phone. |
| Agent Studio | Define up to 12 roles. Select one to four for sequential local calls, optionally synthesize. One to five calls, three-minute timeout. | One model. No tools, remote effects or delegated account rights. Results are transient unless saved to notes. |
| Model benchmark | Review four fixed synthetic prompts and compare exact matches and elapsed time to the last full session run | Requires a ready local model. No general accuracy claim or invented scores. |
| Labs and Activity | Test and transfer constrained text recipes. Review and undo foreground edits. Queue one local WorkManager check with a receipt bound to the chat, recipe and draft. | No arbitrary code. A job cannot send or apply text. Android may defer work. A force-stop can prevent execution until relaunch. |
| GitHub | Verify a fine-grained token; choose one account and repo; read code and Actions logs; review and execute scoped file commits, branches, issues, PRs and dispatches | Each request has explicit review and provider permission checks. A model never receives the token. Diagnosis excerpts require a separate review before entering chat. No retries of writes; check GitHub after uncertain outcomes. |
| Encrypted copies | Selected regular chats including drafts and notes. Up to 200 chats, 50 notes and 4 MiB per file. Passphrase required. Authenticated decryption before import. | Restore adds new copies. Optional memory, project instructions, local text skills, appearance and note history are supported; no credentials, account grants or executable code. Archives survive deletion. Protect the file and review old text before importing. No reset or automatic sync. |

## References

Reviewed December 26–27, 2026. Confirm platform, distribution and credential rules again before production.

- [Android build compatibility](https://developer.android.com/build/releases/past-releases/agp-8-9-0-release-notes), [Compose](https://developer.android.com/develop/ui/compose/compiler), [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work)
- [ML Kit Prompt API](https://developers.google.com/ml-kit/genai/prompt/android/get-started), [Ollama chat](https://docs.ollama.com/api/chat), [audio focus](https://developer.android.com/media/optimize/audio-focus)
- [GitHub identity](https://docs.github.com/en/rest/users/users#get-the-authenticated-user), [repository list](https://docs.github.com/en/rest/repos/repos#list-repositories-for-the-authenticated-user), [credential handling](https://docs.github.com/en/rest/authentication/keeping-your-api-credentials-secure)
- [Keystore](https://developer.android.com/privacy-and-security/keystore), [cryptography](https://developer.android.com/privacy-and-security/cryptography), [document picker](https://developer.android.com/training/data-storage/shared/documents-files), [CycloneDX 1.6](https://cyclonedx.org/docs/1.6/json/)

- [ML Kit text recognition](https://developers.google.com/ml-kit/vision/text-recognition/v2/android), [system photo picker](https://developer.android.com/training/data-storage/shared/photo-picker), [camera capture](https://developer.android.com/reference/androidx/activity/result/contract/ActivityResultContracts.TakePicture), [private content URIs](https://developer.android.com/reference/androidx/core/content/FileProvider) · reviewed December 27, 2026

- [Signing requirements](https://developer.android.com/studio/publish/app-signing), [APK verification](https://developer.android.com/tools/apksigner) and [provider-specific references](MODEL-GUIDE.md) · reviewed December 27, 2026
