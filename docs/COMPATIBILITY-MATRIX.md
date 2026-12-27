# Android Compatibility Lab

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Define evidence needed before claiming support.

All rows are untested targets. Record build fingerprint privately, API level, app revision, runtime, battery settings, locale and observed results.

| Target | Required scenarios | Evidence |
| --- | --- | --- |
| OnePlus 15, Android 17, OxygenOS as supplied by owner | Normal and restricted battery, force-stop, varying refresh and sustained voice | Physical traces and job timeline |
| Minimum supported API and low-memory phones | Permission denial, memory reclaim and offline startup | Emulator plus physical memory measurements |
| Galaxy Tab S7 and other expanded windows | Split screen, keyboard, rotation and two-pane navigation | Screens and stable selection |
| Foldable and resizable emulator | Hinge, posture, multi-window and font scaling | No obscured approval or lost draft |
| Current stable and future preview | Behavior changes, migrations and platform restrictions | Versioned compatibility report |
| No Google services or accelerator | Missing identity, voice or inference provider | Honest capability fallback |

Profile startup, scrolling, theme switches, token streaming and voice latency with release-like Macrobenchmark runs. Compare Baseline Profiles enabled and disabled. Record cold and warm distributions, p50/p95, frame overruns against actual refresh deadlines, peak memory, sustained heat and energy. Establish budgets from representative runs before enforcement. No fixed FPS guarantee.

## F69 · Android Compatibility Lab

**APPROVED REQUIREMENT** · See support and limitations per device and feature.

**PROPOSED** · Phase 13

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | QA owns device evidence and depends on reproducible fixtures and profiling tools. |
| Permission and boundary | Use test accounts and scrub device identifiers. |
| Offline and failure handling | Run airplane-mode fixtures and preserve failed traces. |
| Performance | Compare runs at matched temperature and power. |
| Test and acceptance gate | Reproduce a restricted job and a live theme switch on each supported tier. No hidden loss or duplicate job. |
| RESEARCH REQUIRED | What SDK floor and physical fleet can be maintained? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Android Architecture](ANDROID-ARCHITECTURE.md) · [Device Intelligence](DEVICE-INTELLIGENCE.md)
