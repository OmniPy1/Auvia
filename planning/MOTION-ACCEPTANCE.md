# Auvia motion follow-up: keyboard and tab gestures

## Owner recordings
* Auvia (858063): around 6 s, opening the IME expands the field. Around 8–10 s, the IME is gone but the field is still stacked.
* Reference (858062): around 3.7 s the editor expands; around 7.4 s and 14.8 s it returns to a compact row when the IME is gone.
* Screen recordings can demonstrate layout regressions, not reliably measure device frame deadlines. No measured physical-device frame rate is inferred from them.

## Implementation
* Compose's IME visibility, not stale input focus or draft length, controls the default stacked text editor. The explicit expanded editor remains available; an IME dismissal ends the current edit session. Nonempty drafts, attachments, consent details, and model/voice actions stay available. Narrow windows and large fonts may still require stacked controls for accessibility.
* The dock and composer share the IME visibility signal. Real window insets continue to handle keyboard movement. Normal easing and the Android reduced-motion choice remain supported.
* Horizontal gestures use a fixed hit-test coordinate system and draw-layer translation instead of sending live drag samples through a composition animation target. A canceled gesture settles once from the current position; a new drag cancels pending settlement. The existing single destination owner and directional entrance are preserved.
* The capture workflow now asserts empty and nonempty composer expansion/collapse and draft retention. Instrumentation checks the compact request disclosure and page gesture navigation/cancel behavior.

## Physical device acceptance before stable 1.0
Run `bash scripts/measure-motion.sh APPLICATION_ID` on the actual OnePlus and Galaxy Tab with a test installation and non-sensitive sample draft. Android/Compose frame callbacks are display-synchronized; the real refresh rate depends on display mode, OS policy, battery/thermal limits and hardware. Do not force a fixed refresh rate or claim the emulator demonstrates 165 Hz.
Record active display mode and frame timing/deadline misses. Exercise repeated keyboard open/close; draft with line breaks; all tabs in both directions; canceled/rapid swipes; settings, long-chat scrolling, voice and backdrop motion, with normal/reduced motion. Confirm no visual stuck state, lost text, obvious skips or repeated deadline misses. If there are repeated misses, profile the affected interaction and fix before stable acceptance. At 60/120/165 Hz nominal budgets are 16.67/8.33/6.06 ms respectively, but actual deadline data should match the device's rate. No absolute zero-jank promise or physical-device pass is authorized without evidence.
