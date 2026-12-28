# Auvia interface reference · December 27, 2026

**APPROVED REQUIREMENT** · Preserve the owner's expanded [directive](DIRECTIVE-AUDIT.md), [original blueprint](../docs/MASTER-BLUEPRINT.md) and this visual brief together. The owner supplied 13 distinct reference screenshots, numbered 852783.jpg through 852795.jpg. These are private examples of interaction and layout. Do not commit the screenshots, personal identifiers, example conversations or another product's branding. Repeated uploads do not create additional requirements.

## Current design direction

The owner chose Claude mobile as the newer layout and motion reference. Auvia retains its own brand, configurable floating bar and existing tools. Use warm neutrals, a terracotta option, a serif greeting and answer text, low emphasis dividers, a two-level composer, searchable settings and restrained page entrances. Earlier reference images still inform feature placement where compatible. Verify motion on a physical device with animations enabled. Auvia permits screen capture across the app at the owner's request.

## Recording follow-up · 0.9

Both diagnostic clips show the earlier Auvia build. Sampled playback covered both durations, with closer inspection around transitions. No manual inspection of every encoded frame or pixel-parity claim is implied.

| Symptom | Change | Regression check |
| --- | --- | --- |
| Rectangular press on Pure Light near 00:33 in the first recording | Custom choices use press opacity and scale and retain keyboard focus feedback | Tap, hold and drag off rows. Test a keyboard separately. Confirm a visible focus boundary and accessible selection. |
| Two chat voice affordances, one opening a picker | One waveform invokes speech. Setup lives under Voice. | Try with permission granted, denied and revoked. Test with an existing draft and with a ready local model. No automatic remote sends. |
| An extra prompt before beginning dictation near 02:13 in the second recording | Only Android permission and a live listening sheet are needed on supported configurations | Confirm partial transcripts, stop, discard, one local reply and opt-in re-listening. Check in airplane mode. |
| Competing actions and long captions | Response menu, separate Files and Tools tabs, short settings rows, shared sheet header | Review exports, sharing, regeneration, attachment disclosure and draft retention on dismissal. |
| Narrow display truncates final section name | Measure labels in bold and regroup them when they exceed available width | Compare all four labels at normal and enlarged type. Check a narrow keyboard-open window and landscape. |

## Design intent and checks

| Reference | Auvia behavior to preserve | Test on a real device |
| --- | --- | --- |
| Chat home | Spacious canvas, original mark, greeting, compact header with profile and conversations, model selector in the composer. A rounded composer stays within thumb reach above the floating bar. | With a long draft, keyboard and large type, confirm the cursor, tool button and send action stay accessible. Scroll older exchanges during a streamed answer. |
| Destination bar | Floating theme-aware surface, optional labels, editable icon count, order and symbols, adaptive rail. Selected state uses text weight, color and icon treatment only. | Try two and six icons under every preset. Use a screen reader, resize and rotate. Verify there is no selected pill, line, dot or track. Hide Studio and recover settings via the gear. |
| Tools and model menus | Open a compact panel from the relevant control. List only capabilities with working routes. Clearly distinguish local inference from an external endpoint and show a request preview for every external send. | Change a model with a draft. Verify history controls, attachment limits, disclosure, cancel and no implicit retry. |
| Library | Menu with search, tools, conversation history, filters, folders, pins, new chat and temporary chat. Keep the thread selected when returning from another destination. | Search a folder, organize and pin a conversation, open it, start temporary mode and return. Check deletion and export. |
| Settings | Centered heading, compact rounded groups, aligned leading icons, consistent row heights, low-contrast separators, secondary values and clear toggles or chevrons. | Check Personal, Workspace, AI tools and System with larger accessibility text, landscape, split screen and dark or light foundations. |
| Live previews | Preview the active control. Show real theme colors and geometry, a working navigation sandbox for motion, the current dock for icon edits, a paired label and field for spacing, and a silent animation for voice. | Preview all ten themes and cancel without a write. Apply a different one during an unsent conversation. Preserve navigation, current model, draft, tasks, permissions and media state. |
| Profile and avatar | Personal display name and user-chosen photo with a clear local scope. Keep profile editing separate from authenticated provider identities. | Remove the photo, restart and inspect the stored result. Reject oversized or unsupported files. Confirm no automatic prompt inclusion. |
| Personal intelligence | Inspect and edit instructions, memory summary, connected services and use of personal context. Keep model access deliberate and reversible. | Start with memory off. Verify an opted-in local request, temporary chat exclusion and a remote request without direct summary insertion. Responses may quote personal details, so review prior turns before sharing. |
| Voice | Animate listening, processing and speaking distinctly. React to input levels and reported speech progress where available. Honor reduced motion. Keep controls visible for capture, interruption and muting. | Exercise built-in mic, missing language pack, rejected permission, route change, audio focus loss, stop and restart. Verify previews never start recording. |

## Reference versus implementation

The [preview guide](../PREVIEW.md) and [build evidence](VERIFICATION.md) define what can be tried now. A Google trial, shopping controls, locked product tiers and another product's account UI are outside this private app's identity. The attachment sheet supports text extraction from photos and camera captures. Visual reasoning about images, rich creative generation, avatar permissions and sharing, automatic memory, full duplex hands-free conversation, hands-free interruption by speech alone, live vision, captions and broader service integrations still require their own supported routes and acceptance evidence. No unavailable service should get a decorative button.

The [remaining work](DELIVERY.md) stays open. Prioritize verification on the owner's OnePlus 15 with Android 17 and OxygenOS. Repeat adaptive UI checks on tablet and foldable layouts. No fixed OEM dimensions or implied frame rate.
