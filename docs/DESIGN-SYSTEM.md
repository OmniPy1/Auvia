# Design system

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Build a quiet, recognizable interface with clear hierarchy and predictable behavior.

## Proposed visual tokens

| Role | Value | Usage |
| --- | --- | --- |
| Canvas | #151519 or AMOLED #000000 | App background |
| Graphite | #24242C | Raised panels |
| Warm cream | #F5EFE4 | Primary text |
| Dusty lavender | #C2B3DC | Main action with dark ink |
| Mauve | #D4A8BA | Review and attention |
| Powder blue | #A8C8E1 | Selection and links |
| Sage | #B1C8B1 | Verified outcomes |
| Teal | #8FCAC0 | Voice and active sessions |

Use Material 3 Expressive as a foundation. Favor an offset rounded frame around a small voice waveform as an original identity motif. Avoid neon. Use 4 dp increments, 16 dp compact gutters, 24 dp expanded gutters, 16 dp cards and 28 dp sheets. Body 16 sp, label 14 sp and title 24 sp scale with user settings. Keep actionable targets at least 48 dp. Prefer 180–280 ms eased transitions, interruptible springs for selection and immediate reduced-motion feedback. Limit Liquid Glass to low-cost translucent chrome with opaque contrast-safe fallbacks. Never blur critical text, consent or stop controls.

Compact navigation groups Home, Chat, Studios and Missions with an account entry. Expanded layouts add a rail, list and detail pane. Preserve selection at hinges, keyboard transitions and font changes. Use explicit loading, empty, offline, denied, error and recovery surfaces. Approvals always name account, recipient, effect and cost.

## F56 · Design tokens and adaptive navigation

**APPROVED REQUIREMENT** · Use consistent readable components on phones, tablets and foldables.

**PROPOSED** · Phase 04

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Theme host owns semantic tokens and depends on window metrics. |
| Permission and boundary | Do not let themes hide disclosure or emergency controls. |
| Offline and failure handling | Bundle safe defaults. Revert invalid tokens. |
| Performance | Avoid live blur during scrolling and measure dropped frames. |
| Test and acceptance gate | Resize during an approval at large text. All actions remain legible and reachable. |
| RESEARCH REQUIRED | Which expressive components are stable in the chosen BOM? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Appearance Studio](APPEARANCE-STUDIO.md) · [Accessibility](ACCESSIBILITY.md)
