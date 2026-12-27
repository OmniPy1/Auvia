# Adaptive device intelligence

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Scale work to measured headroom instead of a handset allowlist.

Probe current window, folding posture, refresh modes, memory class and pressure, battery saver, thermal status, storage, network cost and runtime acceleration support. Treat unknown signals conservatively. Estimate model peak as weights plus context cache, runtime buffers and UI reserve. Verify with measured peaks. Offer Auto, Saver, Balanced and Quality with safety overrides. Reduce parallelism, blur and preview resolution before pausing generation. Require sustained recovery to avoid oscillation. Never increase spend or switch to cloud because a phone runs hot.

## F58 · Device adaptation

**APPROVED REQUIREMENT** · See why an effect or model is limited and choose a lower load.

**PROPOSED** · Phase 05

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Device controller owns transient metrics and depends on platform probes. |
| Permission and boundary | No persistent fingerprint or telemetry upload by default. |
| Offline and failure handling | Probe locally and choose conservative defaults on unsupported APIs. |
| Performance | Use event callbacks and hysteresis. Avoid per-frame polling. |
| Test and acceptance gate | Inject a thermal spike and recovery. Reduce work without losing state or alternating tiers repeatedly. |
| RESEARCH REQUIRED | Which thresholds survive sustained OnePlus 15 and tablet runs? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Compatibility Matrix](COMPATIBILITY-MATRIX.md) · [Android Architecture](ANDROID-ARCHITECTURE.md)
