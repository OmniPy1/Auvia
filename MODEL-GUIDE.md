# Models, voices and files · private candidate 0.7.0

Start at **Studio → AI tools → Models**. Use the name at the top of Chat to switch or reopen model settings. Auvia starts in on-device mode. Each remote send asks for review. Never enter a key in a message, a file for analysis, an issue or a screenshot.

## Choose a route

| Connection | Key for generation | Setup and cost | What you can send |
| --- | --- | --- | --- |
| Gemini Nano | None | Auvia checks Android support when opening Models. One tap requests the system download when offered. No hosted inference fee. | Text, including reviewed notes and file excerpts. Android decides availability. |
| OpenRouter | OpenRouter API key, even on free entries | Public catalog can be browsed without a key. A personal key enables account discovery and inference. Choose Free, Paid or All. | Text only through this adapter. Models appear under publisher IDs. A direct subscription with another company does not supply a key for this route. |
| Open WebUI | API key for your own server | Enter the trusted HTTPS origin and the session key. List server models. The server controls charges, permissions and onward requests. | Text and approved whole files using search over the server’s index. |
| Ollama | This adapter sends no key | Host a trusted server behind appropriate private network access with HTTPS and install models there. Hosting and forwarded models can cost money. | Streamed text from a compatible installed model. |
| llama.cpp | This adapter sends no key | Configure a compatible HTTPS server and model outside Auvia. No automatic installation. Access and fees depend on the operator. | Single-choice chat text with streamed completion events. |

The server fields take an HTTPS origin only, without a path, password or query. Keep private servers off the public internet. A server requiring an authentication method Auvia cannot supply will need another supported route. Connection failure never authorizes a fallback.

**OnePlus 15** · Google’s [device list](https://developers.google.com/ml-kit/genai) includes the OnePlus 15 under Gemini Nano 4 for direct access. Check Auvia’s actual status on the phone. RAM configuration, OS and AICore can affect availability. No device model is hard-coded.

## Find a model

1. For hosted models turn off **On-device generation only**, select **OpenRouter**, then **Refresh catalog**. Choose a cost filter and search by model or publisher. Scroll through **Show more**. A listed model is a candidate. Auvia cannot know your available credits or capacity from the public list.
2. To check account eligibility, create a narrowly limited inference key in [OpenRouter](https://openrouter.ai/settings/keys). Save it inside Models, then use **Check my account’s models** to fetch the list filtered by provider preferences, privacy settings and guardrails. This sends the key only to OpenRouter. Recheck after account changes. Key removal on the phone and revocation at the provider are separate.
3. Tap a row for the description, context capacity and provider parameters when published. **Apply instructions** saves a model-specific style locally. The style is included in future requests to that model, even in temporary chats. Review it before sending. Removing the text clears it. Only settings with actual controls are adjustable. The model’s advertised context can exceed Auvia’s current text limit of 12,000 characters.
4. A row with zero listed input, output and request charges appears in Free. Other known rates appear in Paid. Remote approval shows rates, the destination and the exact prompt. OpenRouter requests include the displayed prompt and completion rate limits, a request-price ceiling, no provider fallback and up to 2,048 output tokens. These controls do not establish an account spending cap. Set a cap on the provider key. Quotas, other services, data costs and changes to availability can still apply.
5. **Let OpenRouter choose a free model** is offered only when its free router appears with zero rates. Selection may vary between calls. For consistent behavior choose a particular model instead. Recheck the listing after restarting the app before sending.
6. **Uncensored matches** searches listing language and names such as Dolphin Llama 3 and Dolphin Mistral. **Regular / unknown** includes unmarked entries. These labels describe metadata. No behavior, anonymity, licensing permission or lack of host moderation is guaranteed. Check the model card and operator rules.

### Public listing check · December 27, 2026

The [public catalog](https://openrouter.ai/api/v1/models) returned 496 distinct IDs including aliases. Its 94 batch-only listings lacked a chat endpoint, and nine other entries had dynamic pricing. The remaining 393 text chat candidates included 15 with zero listed text and request rates and 378 with paid rates. Counts can change. This was an independent check of the public listing, with no private keys, model execution or user-account access. The app fetches current metadata instead of packaging this snapshot.

| Example at review | What to try | Access |
| --- | --- | --- |
| `google/gemma-4-31b-it:free` | General text instructions and explanations | OpenRouter key · free listing |
| `liquid/lfm-3-1.7b:free` | Structured text or short extraction tasks | OpenRouter key · free listing |
| `openrouter/free` | Automatically choose among available free providers and models | OpenRouter key · variable selection |
| `thedrummer/cydonia-24b-v4.1` | Creative writing, described as uncensored | OpenRouter key · paid listing |
| `cognitivecomputations/dolphin-mistral-24b-venice-edition` | Instruction following, described as uncensored | OpenRouter key · paid listing |
| `dolphin-llama3` and `dolphin-mistral` | Alternative self-hosted model families | Ollama server with installed weights · no key sent by this adapter |

## Give a model a voice

Select a model and use **Voice and playback for this model**, or **Studio → Personal → Voice**. Choose **Find installed voices**. Auto gives priority to the device language and region, then the quality and latency ratings supplied by the speech engine. Compare the same sentence across speakers with **Preview voice**. Try punctuation, numbers and names. Use **Install voice data in Android** if offered by the default engine.

Enable **Customize for this model** to give this model its own speaker, speed and pitch. Other models inherit the shared voice. The selection follows the model ID, protocol and server. For a dynamic alias it follows the alias. Automatic reading, visualization and dictation settings stay global. Enable **Read replies aloud** only if nearby people may hear the conversation. A missing voice requires re-selection. No microphone is needed to play a sample.

Android supplies the installed offline voices. Naturalness varies. Auvia does not claim a bespoke neural voice for each language model, or two-way continuous listening. The local voice test still needs a listening comparison on the intended phone.

## Choose what leaves the phone

| Chat → + | Local preparation | Sent only after approval on a remote route |
| --- | --- | --- |
| Any file | The Android document picker accepts all types. Read 2 KiB pages, jump, select a passage or inspect binary bytes as hex. Large non-seekable sources may take longer. | Only the excerpt placed in the draft and other reviewed prompt text. A hex page does not decode video, an image or an arbitrary proprietary format. |
| Any file → Browse ZIP | Choose one member and page through it. No extraction to disk. Scan bounds are 128 entries, 32 MiB packed and 24 MiB expanded. Encrypted, damaged, nested or oversized archives may need to be split or unpacked first. | Only reviewed draft text. Never attach a private repository without checking for keys and personal files. |
| Scan PDF page | Open a trusted seekable PDF and recognize one page at a time using bundled Latin OCR. Review recognition errors. | Only the text you insert. |
| Photos, Camera or Text file | Use OCR or a small UTF-8 text import. | Only the reviewed prompt. |
| Upload whole file | Configure Open WebUI, use a regular chat, select the original document, enter a question and inspect the filename, size if supplied, host and prompt. Detach to cancel. | **Upload and send once** sends all file bytes to that server. The model can receive retrieved passages. Auvia cannot establish that the model saw every byte. |

Whole-file transfers stream from the document provider with a bounded buffer and no fixed Auvia file-size ceiling. The app checks returned indexing status before submitting the question and limits the indexing response to 4 MiB. Server policies, data limits, format support, timeouts, permissions and the Android process still constrain the transfer. The server may reject ZIPs. Prefer selecting a member locally. Keep the app open. No background resume or automatic retry is promised. A stop or failure can leave a stored copy. Inspect and delete it in Open WebUI, including after cancellation. Cloud-backed document providers may download files during reads.

## Technical references

Reviewed December 27, 2026. Test each actual account and installed version before relying on it.

- [Gemini Nano](https://developers.google.com/ml-kit/genai/prompt/android/get-started), [Android voice quality and latency](https://developer.android.com/reference/android/speech/tts/Voice), [speech data installation](https://developer.android.com/reference/android/speech/tts/TextToSpeech.Engine)
- [OpenRouter catalog and filters](https://openrouter.ai/docs/api/api-reference/models/get-models), [authentication](https://openrouter.ai/docs/api/reference/authentication), [free routing](https://openrouter.ai/docs/guides/routing/routers/free-models-router), [price limits](https://openrouter.ai/docs/guides/routing/provider-selection), [streaming](https://openrouter.ai/docs/api/reference/streaming)
- [Open WebUI file indexing](https://docs.openwebui.com/reference/api/files-and-knowledge/), [chat and retrieval](https://docs.openwebui.com/reference/api/completions/)
- [Ollama model metadata](https://docs.ollama.com/api/tags), [Dolphin Llama 3](https://ollama.com/library/dolphin-llama3), [Dolphin Mistral](https://ollama.com/library/dolphin-mistral), [llama.cpp server](https://github.com/ggml-org/llama.cpp/blob/master/tools/server/README.md)
