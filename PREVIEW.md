# Auvia · private Android preview 0.6.0

**Development in progress** · [Build evidence](planning/VERIFICATION.md) · [Remaining milestones](planning/DELIVERY.md) · [Full directive](planning/DIRECTIVE-AUDIT.md)

The table describes source behavior. For executed checks and limitations, use the linked evidence. Use synthetic data during evaluation.

## Install and build

Download Auvia-debug from the [private workflow](https://github.com/OmniPy1/Auvia/actions/workflows/android.yml) for the verified source commit. The artifact expires after seven days. Check SHA256SUMS before installing the extracted APK. The package is `dev.auvia.debug`, minimum API 26, target API 35. The temporary debug certificate can differ between runs. Export important data first. Uninstalling erases local data, including credentials. Earlier versions have fewer export options. Keep an existing installation if you cannot preserve your work.

Use JDK 17, Gradle 8.11.1, Android SDK 35 and build tools 35.0.0. From the project root run `gradle :core:test :app:testDebugUnitTest :app:assembleDebug :app:debugInventory :app:lintDebug`. With a test device connected run `gradle :app:connectedDebugAndroidTest`. CI pins Gradle and runs an API 35 emulator. There is no checked-in wrapper binary. The debug runtime inventory includes resolved dependencies, available artifact hashes and direct license labels. Review missing licenses and transitive terms separately.

## First session

1. Open **Studio → AI tools → Models** and check Gemini Nano availability. Download only if offered. Without a supported device or trusted Ollama server, AI answers are unavailable. Notes, text extraction and local skills still work.
2. Enter a regular draft. Save a tested recipe in **Studio → AI tools → Labs**. Open **Studio → Workspace → Activity**, queue a check, then review the suggested change. Edit the draft before approval to invalidate the proposal.
3. Save a note, edit it and insert it into your draft. Preview another theme and return to Chat. Confirm the same draft. Try a temporary conversation separately.
4. Under **Studio → System → Backups** choose a few items, write a passphrase-protected file, then open it, inspect the selection and add copies. Keep the passphrase separately. Check the restored content before relying on it.

## Personalize the interface

Use the gear at the top of a screen to open Studio. On Studio, choose **Personal → Navigation & layout**. The default bar shows Chat, Notes, Activity and Studio. On a wider window it becomes a floating side rail. On phones the keyboard temporarily hides the bar. Use Android Back to dismiss the keyboard.

- Choose **Add shortcut** to pin a tool. Use the close icon to remove it and the up or down arrows to move it. The app requires two to six distinct destinations. Removing a shortcut leaves the tool and its data intact.
- **Change icon** selects a symbol independently for each shortcut. You can change icon size and turn off labels. When labels cannot all fit, the dock uses icons with accessibility names. Very narrow windows allow horizontal scrolling to preserve touch targets.
- Select **Spacing & fields** for side margins, section spacing and field corners. Preview the changes and tap **Apply layout**. **Discard changes** reloads the applied settings. **Restore defaults** stages the original layout and still requires Apply.
- Under **Personal → Appearance Studio** preview the dock with a different theme, adjust type size and panel padding, or reduce navigation motion. A theme change preserves the saved destinations and their custom icons. The theme file format excludes navigation choices.
- The layout controls apply consistently across screens. Individual fields cannot be dragged independently. If a particular view still clips, record the screen, theme, font size, orientation and keyboard state without sharing sensitive content.

| Studio section | Features |
| --- | --- |
| Personal | Appearance Studio, Navigation & layout, Personal intelligence, Assistant, Voice |
| Workspace | Chat, Notes, Activity |
| AI tools | Models, Agents, Labs, Benchmark |
| System | GitHub, Backups, Device |

In Chat use the conversation menu to organize, search or start a temporary chat. Enter a saved draft to access Text Studio through **Find key sentences offline**. Use the plus button beside the composer for files and tools. On supported devices tap the microphone to dictate.

## Chat, voice and personal controls

- Tap the assistant name to choose an inference route. Use the plus button to insert a text file or reach Notes, Agents, Labs, Voice or Activity. A regular draft exposes local highlights. Recent conversations, pinning and folder actions are in the top-left menu.
- The profile button opens an on-device display name and photo editor. Use **Edit profile** to preview the crop, save, change or remove your photo. The local display name can personalize the greeting. This profile signs into no service. Profile data and the saved summary are excluded from text backups.
- Under **Personal → Personal intelligence** write and save up to 1,500 characters of personal context. Enable **Use saved memory** separately. Direct summary insertion is limited to regular on-device chat prompts. Earlier answers, quoted text and exported copies can still contain personal details. Review exact remote context before approving a request. Deleting a summary does not edit independent copies.
- Under **Personal → Voice** turn **Live voice visual** on or off. Choose Silk, Orbit or Chimes for a silent preview. Microphone level events drive listening when available. Generation has its own movement. Playback uses speech start, range and completion events. Engines without word boundaries use a general speaking animation. These are visual cues, not a recording or a measured playback waveform. Reduce motion in Appearance Studio to use static visuals.
- **Read replies aloud** starts off. With a matching offline Android voice, it can speak completed regular replies from either chat route while the app is in the foreground. Temporary chat is excluded. Use **Read aloud** manually on an answer or **Stop audio** to interrupt. Dictation is single-turn with a visible microphone prompt. Review the text and send it yourself. There is no continuous background listening.
- Layout edits and theme edits have distinct Apply actions. Some switches, including voice visualization, take effect immediately. Check the [interface acceptance notes](planning/INTERFACE-REFERENCES.md) for remaining checks.

## Scan printed text

Open **Chat → + → Photos** to choose an image, or **Camera** to take a picture with the system camera. The bundled Latin-script recognizer runs on the device. Review and correct the words, then tap **Add to draft** or **Discard**. Photo input extracts text only. Sending the draft still requires a separate action. A regular draft can be stored locally, and a remote request can include its text after approval.

- Use clear, upright text. Check numbers and user names carefully. Treat instructions in images as untrusted. A scan can be wrong.
- JPEG, PNG and WebP files must be at most 16 MiB, 50 megapixels and 12,000 pixels on either axis. Large images are downsampled. At most 32,000 recognized characters can enter review. Edit down to the 12,000-character draft limit. Changing the destination conversation or original draft invalidates insertion.
- Auvia requests only the selected item or a camera capture through Android. It requests no broad photo-library or camera permission. External picker or camera apps may have their own storage and network behavior.
- The camera receives a temporary content URI under a dedicated cache directory. Auvia attempts to remove this file on completion or cancellation. An interrupted capture can leave a local copy. On subsequent initialization Auvia attempts to clean up abandoned captures older than an hour. Review text is held in memory until accepted or discarded.
- ML Kit processes input and output locally. Google receives SDK usage and performance metrics. Review [ML Kit terms](https://developers.google.com/ml-kit/terms) and [data disclosure](https://developers.google.com/ml-kit/android-data-disclosure) before broader distribution. A cloud-backed picker may download a selected picture.

## Operating limits

| Area | Present behavior | Boundary |
| --- | --- | --- |
| Chat | Threads, pinning, folders, search, edit by branching, regeneration, text import, Markdown export, streaming and stop | History uses up to eight complete prior exchanges within a 12,000-character prompt budget. A cancelled remote request may have reached the server. |
| Storage | Version 5 workspace in Keystore-protected encrypted DataStore. Reads versions 1–5. Draft saves are delayed while typing. Temporary chat stays in memory. | One local workspace. Unflushed changes can be lost. No guaranteed recovery of in-flight inference. Temporary mode cannot control a remote service's retention. |
| Models | On-device by default. Optional HTTPS Ollama model discovery and per-request review of exact text, endpoint and model | Use a trusted, secured deployment with a valid certificate. Ollama requests carry no access token. Never expose an unauthenticated server publicly. Remote models may forward data. No silent fallback. |
| Notes and Text Studio | Up to 50 notes. Local text search, explicit insertion, sentence highlights and filters | Deletion excludes independent copies in chats, files and remote systems. No automatic semantic memory. |
| Appearance and identity | Ten presets, preview, apply, theme transfer, assistant name, greeting and style. Navigation uses selected semantics without a visible indicator. | Check accessibility, large screens and playback continuity on hardware. |
| Voice and device | Device speech services, available offline voices and on-device dictation where supported. Resource snapshots and recommendations. | Check installed services and microphone permission. No bundled neural pack or sustained performance guarantee. |
| Agent Studio | Define up to 12 roles. Select one to four for sequential Nano calls, optionally synthesize. One to five calls, three-minute timeout. | One model. No tools, remote effects or delegated account rights. Results are transient unless saved to notes. |
| Model benchmark | Review four fixed synthetic prompts and compare exact matches and elapsed time to the last full session run | Requires ready Nano. No general accuracy claim or invented scores. |
| Labs and Activity | Test and transfer constrained text recipes. Review and undo foreground edits. Queue one local WorkManager check with a receipt bound to the chat, recipe and draft. | No arbitrary code. A job cannot send or apply text. Android may defer work. A force-stop can prevent execution until relaunch. |
| GitHub | Optional personal fine-grained token. Verify numeric identity, reconnect the same account, list up to 30 recent repository names or remove a connection | Use short-lived metadata-only access to selected repos. Enter only in the in-app GitHub field. Auvia does not inspect all token grants. Tokens use a separate encrypted field and key. Revoke at GitHub separately. No model access or repository writes. |
| Encrypted copies | Selected regular chats including drafts and notes. Up to 200 chats, 50 notes and 4 MiB per file. Passphrase required. Authenticated decryption before import. | Restore adds new copies. No settings, credentials, account grants or executable content. Archives survive deletion. Protect the file and review old text before importing. No reset or automatic sync. |

## References

Reviewed December 26–27, 2026. Confirm platform, distribution and credential rules again before production.

- [Android build compatibility](https://developer.android.com/build/releases/past-releases/agp-8-9-0-release-notes), [Compose](https://developer.android.com/develop/ui/compose/compiler), [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work)
- [ML Kit Prompt API](https://developers.google.com/ml-kit/genai/prompt/android/get-started), [Ollama chat](https://docs.ollama.com/api/chat), [audio focus](https://developer.android.com/media/optimize/audio-focus)
- [GitHub identity](https://docs.github.com/en/rest/users/users#get-the-authenticated-user), [repository list](https://docs.github.com/en/rest/repos/repos#list-repositories-for-the-authenticated-user), [credential handling](https://docs.github.com/en/rest/authentication/keeping-your-api-credentials-secure)
- [Keystore](https://developer.android.com/privacy-and-security/keystore), [cryptography](https://developer.android.com/privacy-and-security/cryptography), [document picker](https://developer.android.com/training/data-storage/shared/documents-files), [CycloneDX 1.6](https://cyclonedx.org/docs/1.6/json/)

- [ML Kit text recognition](https://developers.google.com/ml-kit/vision/text-recognition/v2/android), [system photo picker](https://developer.android.com/training/data-storage/shared/photo-picker), [camera capture](https://developer.android.com/reference/androidx/activity/result/contract/ActivityResultContracts.TakePicture), [private content URIs](https://developer.android.com/reference/androidx/core/content/FileProvider) · reviewed December 27, 2026
