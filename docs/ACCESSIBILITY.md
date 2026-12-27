# Accessibility and localization

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Make every core journey possible without relying on sight, speech, color or precise gestures.

Use semantic headings, ordered focus, stable descriptions and action labels. Return focus after sheets close. Announce completion once instead of every streamed token. Provide text equivalents for audio, captions, keyboard and switch paths, reduced motion and noncolor warnings. Target at least 4.5 to 1 normal text contrast and 3 to 1 for large text and essential controls. Support 200% text without losing approval details. Externalize strings with plurals and locale-aware date, cost, numbering and time zone. Isolate bidirectional account identifiers, preserve code direction and show ambiguous dates explicitly.

## F59 · Accessible interaction

**APPROVED REQUIREMENT** · Navigate, approve and stop using TalkBack, keyboard or Switch Access.

**PROPOSED** · Phase 04

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Component owners maintain semantics and depend on reusable controls. |
| Permission and boundary | Assistive use requires no automation privilege. |
| Offline and failure handling | Ship local labels. Provide text after speech failure. |
| Performance | Throttle live announcements. |
| Test and acceptance gate | Complete connect, cancel and stop without touch at large type with no focus trap. |
| RESEARCH REQUIRED | Which assistive device combinations enter the release matrix? |

## F60 · Localization

**APPROVED REQUIREMENT** · Change language independently from model and speech locale.

**PROPOSED** · Phase 04

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Resource catalog owns translations and depends on formatting and fallback rules. |
| Permission and boundary | Do not send personal strings to translation vendors implicitly. |
| Offline and failure handling | Use bundled defaults with visible fallback. |
| Performance | Cache formatters by locale. |
| Test and acceptance gate | Test pseudo-locales, RTL, long currency and daylight-saving changes. Recipient, amount and schedule remain unambiguous. |
| RESEARCH REQUIRED | Which languages receive native review first? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Design System](DESIGN-SYSTEM.md) · [Compatibility Matrix](COMPATIBILITY-MATRIX.md)
