# Appearance Studio

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Change appearance without disrupting work.

Offer charcoal, true black, accessible high contrast and custom palettes. Map role pairs, typography, density, shapes, icon style, wallpaper, translucency, motion, chat bubbles, code style and voice visualizer to versioned tokens. Preview in chat, dashboard and approval samples before apply. Provide saved presets, per-device override, optional synced account default, import, export, reset and undo. System accessibility overrides device choice, then account choice, then bundled defaults. Reject executable or remote theme resources and fix unsafe contrast with an explicit preview.

Apply a validated snapshot atomically at the existing theme root. Keep conversation repository, navigation stack, scroll anchor plus offset, selected model ID, voice session, playback position and task handles outside that root. Never key the activity or player by palette. Preserve state on a live switch. After process death restore safe references and ask before microphone restart.

## F57 · Appearance Studio and theme continuity

**APPROVED REQUIREMENT** · Preview, apply and undo themes while continuing a session.

**PROPOSED** · Phase 04

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | User owns preset documents. Renderer depends on token schema and independent state owners. |
| Permission and boundary | Allow only local validated resources. Accessibility wins conflicts. |
| Offline and failure handling | Edit offline. Roll back to last readable preset on failure. |
| Performance | Cache derived colors and avoid rebuilding media sessions. |
| Test and acceptance gate | Toggle ten times during playback, streaming and an active task. Compare all seven state dimensions above and count zero repeated operations. |
| RESEARCH REQUIRED | Which device-specific effects meet battery targets? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Design System](DESIGN-SYSTEM.md) · [Accessibility](ACCESSIBILITY.md)
