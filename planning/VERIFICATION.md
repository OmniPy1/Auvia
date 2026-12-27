# Verification record · 2026-12-26

## Planning baseline

The [documentation commit](https://github.com/OmniPy1/Auvia/commit/1189d83f478b6c3fc5e3a26b155f6571c6d9d6ed) was verified on main before application work. Its Git tree matched local tree `1f95cd147c2e30d013a3a0dbc788f8fc335933f4`. The baseline contains 56 files, including 55 Markdown files. It includes the requested paths plus dedicated documents for studios and command centers and two issue templates.

| Check | Observation |
| --- | --- |
| Links and research | 388 relative links resolved. The research register matched 51 URLs reviewed through public technical sources. Future link availability is unknown. |
| Mermaid | Four flowcharts and one sequence diagram parsed with Mermaid. Visual rendering on all GitHub clients was not tested. |
| Scope | 72 unique feature entries, each with one acceptance gate, phase assignment and implementation checklist entry. All 30 named safeguards appear. No independent earlier Auvia specification was recovered for historical comparison. |
| Sequencing | All 14 phases reference earlier prerequisite phases only. Simulated agent effects precede live adapters. Hardware and release gates remain open. |
| Consistency review | Local-only behavior blocks remote fallback. Account switching does not transfer authority. A stopped phone cannot guarantee cloud cancellation. Recovery must honor deletions and revocations. Manual review is limited to the available baseline. |

## Private Android preview

[Source revision 2911be6](https://github.com/OmniPy1/Auvia/commit/2911be622210eb9afeba80cfea382a52a1973fb3) · [Successful run 2](https://github.com/OmniPy1/Auvia/actions/runs/52044593955) · [Build workflow](../.github/workflows/android.yml)

The source revision contains 78 tracked files. Subsequent evidence-only changes do not change the APK. The debug APK is 20,725,795 bytes. Its SHA-256 digest is `acf0abe620b20f324cc32a43eed94e53ac87d45dd348c7d826bf2ee8e94870d7`. GitHub verified the Android debug signature. The downloaded artifact matched the GitHub archive digest and the extracted APK matched the included checksum. Its ZIP integrity and required manifest, DEX and resources entries were checked.

**VERIFIED IMPLEMENTATION** applies narrowly to the tested paths below.

- Gradle ran both JVM test tasks successfully. The nine unit tests in source cover request binding, origin validation, local constraints, source-preserving highlights, response parsing and workspace serialization.
- The app assembled and passed Android lint. The [instrumented test](../app/src/androidTest/kotlin/dev/auvia/PreviewTest.kt) ran on an Android 15 x86_64 emulator. It entered a note, recreated the activity, observed the note and removed it. Recreation retains the ViewModel. This does not verify persistence across process death.
- CI emitted an action runtime deprecation warning. Review pinned action revisions before ongoing release use.

**RESEARCH REQUIRED** · Physical phone and tablet behavior, live Gemini Nano and Ollama inference, voice, encrypted persistence through restart, accessibility, performance, lifecycle and adverse-network testing need separate evidence. No model credentials or hosted accounts were provisioned. No release or full-system verification is implied. See [preview scope](../PREVIEW.md) and [open decisions](../docs/RISKS-AND-OPEN-DECISIONS.md).

## Private preview 0.3.0 · December 27, 2026

[Verified Android source](https://github.com/OmniPy1/Auvia/commit/0605e7183baf6cd1ce44b92fd79a15ea074681ae) · [Run 5](https://github.com/OmniPy1/Auvia/actions/runs/52089445139) · [Personal priorities](DELIVERY.md)

**VERIFIED IMPLEMENTATION** is limited to specific checks. Run 5 built the debug APK and completed Android lint and apksigner verification. Download verification matched the GitHub artifact digest, the internal checksum and ZIP integrity. Manifest, DEX and resources were present. The 21,520,099-byte APK has SHA-256 `d7bb0aebd9d3e15247b29142dd312a23665d47745f2eacbe567a907bcb98a364`. It was built from a 119-file source tree. Later documentation changes do not require a new APK.

| Run | Core JVM | App JVM | Android 15 emulator | Result |
| --- | ---: | ---: | ---: | --- |
| [3](https://github.com/OmniPy1/Auvia/actions/runs/52046518658) | 9 | 29 | 4 | Passed |
| [4](https://github.com/OmniPy1/Auvia/actions/runs/52088744340) | 14 | 34 | 4 | Passed |
| [5](https://github.com/OmniPy1/Auvia/actions/runs/52089445139) | 14 | 43 | 6 | Passed, zero skipped |

Run 5 exercised note recreation and removal, tab selection semantics, preview cancellation and theme application with an unsent temporary draft, encrypted regular draft storage and temporary isolation, a real WorkManager check including rejection of a stale draft, and independent encrypted fields with a text backup round trip. The debug runtime inventory reported 154 components and 117 artifact hashes. For 143 external modules the scan found no direct cached license name. This is incomplete metadata. No comprehensive vulnerability or licensing clearance is claimed.

**RESEARCH REQUIRED** · Real Gemini Nano generation and benchmark scores, Ollama, live GitHub tokens, microphone and voice service behavior, physical OnePlus and tablet coverage, cold starts, long-running tasks, accessibility, performance and in-place upgrades remain unverified. Automatic cloud orchestration, complete multi-provider authentication and universal execution remain outside this build. No public release or permanent signing change.
