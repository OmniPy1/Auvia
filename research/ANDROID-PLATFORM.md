# Android platform evidence

**RESEARCH REQUIRED · Evidence snapshot 2026-12-26**

**Confirmed facts.** Android recommends UI and data layers, observable state and repositories (A1). WorkManager schedules persistent work subject to constraints (A2). Android 16 introduced a quota concern for long-running workers even with foreground services (A5). Background foreground-service starts face restrictions including while-in-use permissions (A3, A14). Android 15 cancels pending intents in the stopped state (A4). Android 17 changes keyboard visibility restoration on rotation (A13).

**PROPOSED.** Use typed settings and explicit database migrations (A15–A16). Exclude credentials and sensitive stores from platform backup and device transfer rules (A12). Validate declarations, privacy disclosures and actual behavior for every variant. General autonomous UI control through AccessibilityService conflicts with Play restrictions (A10). Use supported APIs or interactive handoff. Review runtime downloads against C4.

**RESEARCH REQUIRED.** Select min, compile and target SDKs against release policy and dependency compatibility. Verify window transitions, screen reader semantics, OEM job delays, compiled profiles and keystore capabilities on real devices. Platform documentation does not establish OxygenOS behavior.


## Primary sources reviewed 2026-12-26

- [A1 · Android architecture recommendations](https://developer.android.com/topic/architecture/recommendations)
- [A2 · WorkManager scheduling](https://developer.android.com/develop/background-work/background-tasks/persistent)
- [A3 · Foreground launch limits](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)
- [A4 · Android 15 stopped state](https://developer.android.com/about/versions/15/behavior-changes-all)
- [A5 · Long-running workers and quotas](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running)
- [A6 · Android Keystore](https://developer.android.com/privacy-and-security/keystore)
- [A7 · Baseline Profiles](https://developer.android.com/topic/performance/baselineprofiles/overview)
- [A8 · Macrobenchmark](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview)
- [A9 · Adaptive window classes](https://developer.android.com/develop/ui/compose/layouts/adaptive/use-window-size-classes)
- [A10 · Play accessibility policy](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en)
- [A11 · Compose accessibility tests](https://developer.android.com/develop/ui/compose/accessibility/testing)
- [A12 · Auto Backup](https://developer.android.com/identity/data/autobackup)
- [A13 · Android 17 behavior](https://developer.android.com/about/versions/17/behavior-changes-all)
- [A14 · Foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types)
- [A15 · Room migrations](https://developer.android.com/training/data-storage/room/migrating-db-versions)
- [A16 · DataStore](https://developer.android.com/topic/libraries/architecture/datastore)
- [A17 · Material 3](https://developer.android.com/develop/ui/compose/designsystems/material3)
- [C4 · Play device and network abuse](https://support.google.com/googleplay/android-developer/answer/9888379?hl=en)
- [C5 · Play user data](https://support.google.com/googleplay/android-developer/answer/10144311?hl=en)

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Research References](../docs/RESEARCH-REFERENCES.md)
