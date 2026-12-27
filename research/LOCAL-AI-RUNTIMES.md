# Local inference candidates

**RESEARCH REQUIRED · Evidence snapshot 2026-12-26**

| Documented candidate | Compatibility question | Proposed experiment |
| --- | --- | --- |
| LiteRT-LM includes Android (L1) | Which model conversions and accelerators are compatible? | Compare CPU and available delegates on the same approved model |
| llama.cpp provides local inference with GGUF (L2) | Native ABI, packaging, quantization and memory costs | Load bounded fixtures, test cancellation and reject malformed assets |
| Gemini Nano via AICore and supported APIs (L3) | Device, operation, language and model availability | Probe per operation with missing service and missing assets |

**PROPOSED.** Compare cold load, time to first token, sustained tokens per second, peak memory, energy, quality loss and network silence. Record tokenizer, context and exact build. No winner selected. Verify each runtime, model, tokenizer and acceleration library license separately before distribution.


## Primary sources reviewed 2026-12-26

- [L1 · LiteRT-LM](https://ai.google.dev/edge/litert-lm/overview)
- [L2 · llama.cpp](https://github.com/ggml-org/llama.cpp)
- [L3 · Gemini Nano](https://developer.android.com/ai/gemini-nano)
- [C3 · Model cards](https://huggingface.co/docs/hub/model-cards)
- [C4 · Play device and network abuse](https://support.google.com/googleplay/android-developer/answer/9888379?hl=en)

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Research References](../docs/RESEARCH-REFERENCES.md)
