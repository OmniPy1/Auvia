# Auvia Android preview

This is an early internal test client. A source path is evidence of development only. Check the workflow for the exact revision before installing. No full feature gate is claimed closed.

## Build and install

Use JDK 17, Gradle 8.11.1 and Android SDK 35 with build tools 35.0.0. Run `gradle :core:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` from the repository root. The project uses a pinned Gradle installation in CI. No wrapper binary is checked in.

The [private build workflow](.github/workflows/android.yml) runs for source and build configuration changes on main or manual dispatch. Download the Auvia-debug artifact from its run, extract it, check the included SHA-256 digest and install only the debug APK you intend to test. Debug package `dev.auvia.debug` targets API 35 with a provisional floor of API 26. A different temporary signing key may require uninstalling an earlier preview, which erases local data. No release signing or store publication.

## What to exercise

| Area | Source behavior | Device or integration check outstanding |
| --- | --- | --- |
| Model routing | One prompt at a time. Local generation through ML Kit or HTTPS POST to an explicitly selected Ollama origin | Confirm device eligibility and compare an actual server result |
| Privacy | Local generation by default. Remote request preview binds text, model and destination. No redirects or automatic retries | Capture an authorized test trace and check failure after interruption |
| Workspace | Single local encrypted DataStore snapshot protected by Android Keystore. Latest 20 successful turns, 50 notes and 60 activity entries | Reopen after save, test loss of key, interruptions and storage pressure |
| Notes | Local text search and deliberate insertion into the draft | Deleting a note does not erase independent prompt copies or remote data |
| Text Studio | Offline lexical extraction with sentence positions and topic filtering | No generative model is needed. Assess relevance on representative documents |
| Appearance | Five accents and AMOLED switch with a persistent state owner | Test live switching and rotation on phone, tablet and foldable |
| Voice | Read a response preview through an installed voice reporting offline support | Verify the chosen speech engine, locale and interruption behavior |

For a remote test use an already secured network and a trusted HTTPS origin with a valid certificate, no path or embedded credentials and an installed model name. This preview does not send authorization headers. Never expose an unprotected model server publicly. Use synthetic data. If the device lacks a ready local model and no compatible remote server is configured, notes and appearance remain usable but AI answers are unavailable.

The client does not replay earlier messages as context. In-flight requests and drafts are not durable across process death. Stopping a request cannot cancel a completed remote effect. The device speech service receives selected text. The preview has no user account service, multi-account authentication, cloud broker, automatic memory, tool execution, marketplaces, full creative studios, background orchestration, backup or cross-device sync. No production security, accessibility or performance certification. The [roadmap](docs/IMPLEMENTATION-ROADMAP.md) remains open.

## Implementation references reviewed 2026-12-26

- [Android Gradle plugin 8.9 compatibility](https://developer.android.com/build/releases/past-releases/agp-8-9-0-release-notes)
- [Compose compiler configuration](https://developer.android.com/develop/ui/compose/compiler)
- [ML Kit on-device prompt API](https://developers.google.com/ml-kit/genai/prompt/android/get-started)
- [Ollama chat API](https://docs.ollama.com/api/chat)
