# Voice technology evidence

**RESEARCH REQUIRED · Evidence snapshot 2026-12-26**

**Confirmed facts.** Android SpeechRecognizer requires microphone permission and may transmit audio off device. It is unsuitable for assumed continuous offline recognition (V1). A synthesis voice can report network requirements (V2). OpenAI’s speech guide requires an AI voice disclosure (V3).

**PROPOSED.** Probe on-device recognition and installed voices separately. Test network-disabled recognition and playback for every locale. Compare endpointing errors, word error rate, first audio, cancellation latency, focus loss and battery against a consented cloud session. Never equate an offline preference with proof of locality.

**RESEARCH REQUIRED.** Check regional availability, voice licensing, speaker permissions, custom voice eligibility, audio retention and stream cancellation before exposing a route.


## Primary sources reviewed 2026-12-26

- [V1 · Android SpeechRecognizer](https://developer.android.com/reference/android/speech/SpeechRecognizer)
- [V2 · Android Voice](https://developer.android.com/reference/android/speech/tts/Voice)
- [V3 · OpenAI speech and disclosure](https://platform.openai.com/docs/guides/text-to-speech)
- [V4 · Android synthesis API](https://developer.android.com/reference/android/speech/tts/TextToSpeech)
- [A14 · Foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types)

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Research References](../docs/RESEARCH-REFERENCES.md)
