# Voice ecosystem and Assistant Identity Studio

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Enable spoken interaction with explicit listening, processing and playback state.

Use a single session owner across navigation and theme changes. Push to talk enters requesting permission, listening, transcribing, review, generating, speaking and idle. Show which stages use the network separately. Barge-in cancels synthesis, drains buffered audio and advances a turn generation so late frames cannot play. On focus loss, headset disconnect or lock, pause sensitive playback and end capture by default. Offer editable text and captions at each stage.

A voice profile holds locale, pronunciation, speed, pitch where supported, output route and a licensed voice reference. An assistant identity holds name, style, role, memory scope and voice link. Neither is proof of identity. Display synthetic speech disclosure and require documented speaker consent, rights and revocation support before any custom voice enrollment. Disable unsupported enrollment. Never use a spoken command alone to confirm a high-impact action.

## F26 · Local and cloud speech recognition

**APPROVED REQUIREMENT** · Select input language, see a microphone indicator and edit the transcript.

**PROPOSED** · Phase 07

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Voice session owns a bounded audio buffer and depends on engine discovery. |
| Permission and boundary | Request RECORD_AUDIO in context. Require a separate grant before cloud audio. |
| Offline and failure handling | Use verified installed recognition or text. End capture on denial or interruption. |
| Performance | Measure time to partial transcript and discard audio after processing by default. |
| Test and acceptance gate | Block networking and revoke microphone access mid-turn. No additional capture or remote fallback occurs. |
| RESEARCH REQUIRED | Which languages work offline on each engine? |

## F27 · Voice playback and identity

**APPROVED REQUIREMENT** · Preview voices and interrupt local or cloud speech.

**PROPOSED** · Phase 07

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Audio owner tracks utterance ID and depends on engine availability and audio focus. |
| Permission and boundary | No microphone for playback. Confirm text egress and enforce speaker rights. |
| Offline and failure handling | Use approved installed voices. A missing voice requires an explicit alternative. |
| Performance | Prefetch one bounded segment and discard stale audio frames. |
| Test and acceptance gate | Interrupt, rotate and change theme during speech. No double playback or unsolicited microphone restart. |
| RESEARCH REQUIRED | Which voice licenses allow export or customization? |

## F28 · Assistant Identity Studio

**APPROVED REQUIREMENT** · Create and compare personas with explicit voice and memory choices.

**PROPOSED** · Phase 07

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Account owns versioned persona presets and depends on voice and memory registries. |
| Permission and boundary | Style cannot override policy. Strip personal identifiers from exported presets. |
| Offline and failure handling | Edit locally. Missing dependencies appear disabled. |
| Performance | Load previews on demand and cache only nonprivate assets. |
| Test and acceptance gate | Import a preset requesting extra access. No privilege or remembered fact transfers. |
| RESEARCH REQUIRED | What preset fields can be safely shared across devices? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Appearance Studio](APPEARANCE-STUDIO.md) · [Background Autonomy](BACKGROUND-AUTONOMY.md) · [Voice Technologies](../research/VOICE-TECHNOLOGIES.md)
