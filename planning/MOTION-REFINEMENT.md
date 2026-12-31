# Auvia 0.26 motion development — release gate

Owner feedback: too much bouncing, repeated animation patterns, and insufficient purposeful motion during navigation and scrolling. Auvia's own motion design must remain cohesive, not an imitation of another app.

## Implemented (development verification passed; numbered candidate pending)
- Ten bounded transition profiles: directional tabs, drawer, settings, library, studio, voice, conversation, activity, tools, and sections. Page movement uses translation and opacity without page scaling or spring overshoot.
- Gesture return settles once, press feedback changes opacity instead of shrinking the control, chip selection changes fill, composer resize eases and add icon rotates.
- Remove repeated entrance animations from lazy settings and activity/notes rows, leaving native scroll/gesture behavior intact.
- Voice gallery uses smaller focus emphasis and bounded timing, without replacing the selected waveform or brand art.
- Appearance motion preview exercises each profile and respects speed/reduced motion. Native sheet and platform controls retain their gesture ownership.

## Must be verified before release
- Fast checks (JVM, lint, debug build) followed by full numbered 0.26 candidate verification after 0.25.
- OnePlus 15 and Galaxy Tab S7: normal and reduced motion; rapid repeated selection; drag cancellation; navigate forward/back, scroll multi-screen settings and chat; drawer, attachments and sheets; voice gallery and global listening/generating/speaking waveform; setup-to-home brand transition; rotation, large fonts and high refresh rates. Check visual smoothness, dropped frames and resource use rather than assuming a device refresh rate.
- No list replay as rows re-enter the viewport, no overshoot or clipping, no duplicated screen or logo, no reset of voice selection, no stale gesture ownership.
- Any remaining platform/feature animation inconsistency must be corrected before 1.0.0; this numbered candidate is not proof of a complete release.
