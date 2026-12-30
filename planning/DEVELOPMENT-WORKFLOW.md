# Two-stage Android workflow

The fast path is for routine changes on `dev/**` branches. It checks the pinned engine, JVM tests, debug lint, and debug APK assembly, audits minimum test counts and the debug signing/package identity, then uploads a clearly labeled **Auvia-development-not-release** artifact. It does not run instrumentation or visual checks. Its debug package `dev.auvia.debug` is not the personal or candidate install; debug signers can change between runs. Do not use personal data in it or treat it as a durable upgrade.

For a release, create or update the versioned draft branch included in `.github/workflows/android.yml`. That independent, full workflow still requires release JVM tests, lint, release assembly, package/signature checks, actual installed Android tests, visual checks, exact test counts and unsigned personal handoff. Promote only its exact verified source commit. A fast build certificate or successful run is never release approval. Owner signing and physical-device acceptance remain separate.

The development workflow only runs against `dev/**` refs on the private repository. It cancels obsolete routine runs for the same branch; full release candidates are not cancelled or bypassed. This reduces repeated emulator waits while maintaining the release gates that caught prior layout and shortcut failures.
