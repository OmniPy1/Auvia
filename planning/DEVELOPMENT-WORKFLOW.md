# Two-stage Android workflow

The fast path is for routine changes on `dev/**` branches. It checks the pinned engine, JVM tests, debug lint, and debug APK assembly, audits minimum test counts and the debug signing/package identity, then uploads a clearly labeled **Auvia-development-not-release** artifact. It does not run instrumentation or visual checks. Its debug package `dev.auvia.debug` is not the personal or candidate install; debug signers can change between runs. Do not use personal data in it or treat it as a durable upgrade.

For a release, create or update the versioned draft branch included in `.github/workflows/android.yml`. That independent, full workflow still requires release JVM tests, lint, release assembly, package/signature checks, actual installed Android tests, visual checks, exact test counts and unsigned personal handoff. Promote only its exact verified source commit. A fast build certificate or successful run is never release approval. Owner signing and physical-device acceptance remain separate.

The development workflow only runs against `dev/**` refs on the private repository. It cancels obsolete routine runs for the same branch; full release candidates are not cancelled or bypassed. This reduces repeated emulator waits while maintaining the release gates that caught prior layout and shortcut failures.

## Verified fast path

[Run 52865502304](https://github.com/OmniPy1/Auvia/actions/runs/52865502304) passed for exact source `d6722842232fe3c27f250c38548ea08b9779f016`: 15 core + 319 app JVM tests, zero failures/skips, debug lint, debug assembly, debug signature and package checks. Gradle completed in 14m 1s. The [development-only archive](https://github.com/OmniPy1/Auvia/actions/runs/52865502304/artifacts/18289621982) has SHA-256 `0079519275039b74df54a350efb456e6eea2932ffc50e00fed31151014b8ce2a`. This is separate from the full 0.22 release run and does not supersede it. The subsequent documentation-only commit changes no APK source or mandatory release workflow.

## Avoid repeated full builds on promotion

The full Android workflow automatically recognizes `draft/auvia-*` release branches. Each draft still runs every release gate. For a push to a promotion branch, the workflow may reuse only a successful, completed full draft run for the exact same commit and repository, with all mandatory candidate steps passed and a nonexpired candidate archive with a SHA-256 digest. The promotion job records the original run link. Unknown, missing, expired, skipped, or failed evidence triggers a full build. Manual signing and publication always require fresh full verification. Eight unit tests verify the decision rules. The workflow change itself requires a fresh full build; previously queued runs retain their original workflow.
