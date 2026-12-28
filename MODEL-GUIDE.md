# Models, voices and files · private candidate 0.9.0

Start at **Studio → AI tools → Models**. Use the model name beside the plus button in the composer to switch or reopen model settings. Auvia starts in on-device mode. Each remote send asks for review. Never enter a key in a message, a file for analysis, an issue or a screenshot.

## Start here for no-account chat

1. Tap the model beside **+** in Chat. Choose **Download or import**. The first screen has no form to fill out.
2. Choose **Regular** for everyday and coding options, or **Uncensored** for the two Dolphin entries. Start small if storage or RAM is tight. Tap **Download**, review the size, source and license, then **Download and use**. Keep the app open. Data charges may apply. The host and its delivery network see the file request and IP address. No conversation or API key is attached.
3. Already have weights? Choose **Import GGUF** and select a trusted single-file text model on the phone. A cloud-backed file picker can require internet. Auvia does not fetch an online catalog to read a local file. Imports have no independent publisher verification.
4. Auvia checks the GGUF header, computes SHA-256, compares catalog downloads to a pinned digest and runs a short prompt evaluation. After success choose **Chat offline**. Turn on airplane mode, ask a short question, then relaunch to verify the choice. Use the composer to switch among installed models. An unavailable model never triggers cloud inference.
5. Under Models use **Remove** to reclaim space. Original imports and conversations remain. Removing the selected model switches the choice to Gemini Nano, whose availability depends on Android.

### Download sources reviewed December 27, 2026

All six use Q4_K_M. Sizes are approximate decimal MB. Links point to the individual file and checksum. The runtime and app are separate from the model licenses. Check publisher terms for your intended use.

| Model | Suggested use | MB | Terms |
| --- | --- | --- | --- |
| [SmolLM2 360M](https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/blob/main/SmolLM2-360M-Instruct-Q4_K_M.gguf) | Smallest · short English drafts | 271 | Apache 2.0 |
| [Qwen2.5 0.5B](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/blob/main/qwen2.5-0.5b-instruct-q4_k_m.gguf) | Quick multilingual chat | 491 | Apache 2.0 |
| [Qwen2.5 1.5B](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/blob/main/qwen2.5-1.5b-instruct-q4_k_m.gguf) | Everyday writing and summaries | 1120 | Apache 2.0 |
| [Qwen2.5 Coder 1.5B](https://huggingface.co/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF/blob/main/qwen2.5-coder-1.5b-instruct-q4_k_m.gguf) | Code completion and explanations | 1120 | Apache 2.0 |
| [Dolphin 3.0 1B](https://huggingface.co/bartowski/Dolphin3.0-Llama3.2-1B-GGUF/blob/main/Dolphin3.0-Llama3.2-1B-Q4_K_M.gguf) | Steerable chat · smaller download | 808 | Llama 3.2 |
| [Dolphin 3.0 3B](https://huggingface.co/bartowski/Dolphin3.0-Llama3.2-3B-GGUF/blob/main/Dolphin3.0-Llama3.2-3B-Q4_K_M.gguf) | Steerable chat · more RAM needed | 2020 | Llama 3.2 |

See [SmolLM2](https://huggingface.co/HuggingFaceTB/SmolLM2-360M-Instruct) and the original Dolphin [1B](https://huggingface.co/dphn/Dolphin3.0-Llama3.2-1B) and [3B](https://huggingface.co/dphn/Dolphin3.0-Llama3.2-3B) cards. The Dolphin category reflects the publisher's stated approach to alignment. Behavior varies. These are curated suggestions. Other compatible models can be imported. A removed file, host restriction, changed digest or unsupported template will require a different file or updated catalog.

### Device limits

The isolated CPU service receives a read-only descriptor and a text prompt. It loads weights for each request. The runtime supports a subset of embedded chat templates. Files without a template receive the plain prompt. Up to 4,096 tokens including 512 generated tokens, limited further by the model context. Reaching the output limit adds a stop notice. Split files, encoder models and image or speech inference are outside this route. A successful probe cannot guarantee useful answers or sufficient memory during every turn. Size limits use the smallest of 8 GB, half physical RAM and available storage less a 300 MB reserve. RAM pressure and heating can still interrupt a run. Reopen the app and try a smaller file. Interrupted transfers do not resume. Only install weights from sources you trust.

## Choose a route

| Connection | Key for generation | Setup and cost | What you can send |
| --- | --- | --- | --- |
| Local GGUF | None | Import from storage or download once. No server, subscription or inference fee. | Text, including reviewed excerpts. Speech uses Android or the optional neural pack. |
| Gemini Nano | None | Tap Gemini Nano in the picker or Check availability in Models. One tap requests the system download when offered. No hosted inference fee. | Text, including reviewed notes and file excerpts. Android decides availability. |
| OpenRouter | OpenRouter API key, even on free entries | Public catalog can be browsed without a key. A personal key enables account discovery and inference. Choose Free, Paid or All. | Text only through this adapter. Models appear under publisher IDs. A direct subscription with another company does not supply a key for this route. |
| Open WebUI | API key for your own server | Enter the trusted HTTPS origin and the session key. List server models. The server controls charges, permissions and onward requests. | Text and approved whole files using search over the server’s index. |
| Ollama | This adapter sends no key | Host a trusted server behind appropriate private network access with HTTPS and install models there. Hosting and forwarded models can cost money. | Streamed text from a compatible installed model. |
| Remote llama.cpp | This adapter sends no key | Configure a compatible HTTPS server and model outside Auvia. No automatic installation. Access and fees depend on the operator. | Single-choice chat text with streamed completion events. |

The server fields take an HTTPS origin only, without a path, password or query. Keep private servers off the public internet. A server requiring an authentication method Auvia cannot supply will need another supported route. Connection failure never authorizes a fallback.

**OnePlus 15** · Google’s [device list](https://developers.google.com/ml-kit/genai) includes the OnePlus 15 under Gemini Nano 4 for direct access. Check Auvia’s actual status on the phone. RAM configuration, OS and AICore can affect availability. No device model is hard-coded.

## Find a model

1. For hosted models open **Models → Online**, select **OpenRouter**, then **Refresh catalog**. Choose a cost filter and search by model or publisher. Scroll through **Show more**. A listed model is a candidate. Auvia cannot know your available credits or capacity from the public list.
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

### Hear the neural voices

1. Open **Settings → Personal → Voice → Voices**. Choose **Get voices** for the English Supertonic 2 pack. Review [OpenRAIL-M and Attachment A](https://huggingface.co/Supertone/supertonic-2/blob/75e6727618a02f323c720cba9478152d4bc16ca4/LICENSE) before agreeing. Allow about 267 MB of data and at least 325 MB of free space. Keep the app open. This is a separate download from the chat model.
2. The first selection is F1 if preferences have not changed. Swipe through F1–F5 and M1–M5. Tap the centered card for a sample, then **Use voice**. To compare your own sentence choose **Custom sample**. Neural speed runs from 70% to 160%. Try the same name, date, question and two-sentence answer with each speaker. Pick by listening.
3. **Customize for this model** saves separate choices by local model digest, or by remote model ID, protocol and server. Dynamic aliases follow the alias. **Remove voice pack** deletes its files and returns affected choices to Android. Other Android choices stay intact. The Android option supports pitch, offline voices advertised by the installed engine and a refresh via **Find installed voices**.
4. Enable **Read replies aloud** in Conversation if typed prompts should also get speech for regular chat. Manual **Read aloud** is on each response. Nearby people may hear playback. The sample player needs no microphone permission.

The optional pack runs locally through ONNX Runtime. No Hugging Face login or API key is required for its public files. The download reveals a network address and model request to the host. Speech synthesis does not upload your text. Using an online chat model still sends the approved prompt to its provider. Auvia uses the pack’s speaker styles and makes no claim to reproduce proprietary assistant voices.

### Talk to Auvia

- With a ready offline model, an empty regular draft and no attachment, tap the waveform. Grant microphone permission. Speak, then pause or choose **Finish and ask**. The recognized text becomes a local prompt and Auvia attempts a spoken response. Use **Discard** before recognition finishes to cancel.
- For this session only, enable **Hands-free** while listening to reopen the microphone after each successful spoken answer. The microphone is off while Auvia generates and speaks. Use **Interrupt and talk** to cut in, or **End session** to stop. Neural playback also supports **Pause** and **Resume**. Audio focus loss, absent recognition, an error or leaving the foreground can end the loop. There is no background listening or simultaneous full-duplex speech.
- Other cases, including remote, temporary and non-empty drafts, insert text for review. A remote request still requires approval. When no local model is ready, select **Download or import** in Chat first.
- On-device dictation requires Android 12 or newer and a compatible recognizer and language pack. **Longer pauses** requests more silence before ending a turn. [Android recognizers](https://developer.android.com/reference/android/speech/RecognizerIntent#EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS) can ignore the hint. A keyboard remains available.
- A voice change is independent of the chat model. For unexpected silence check media volume, the output route, installed data, battery and app focus. If the pack fails, choose Android speech explicitly.

### Neural model sources reviewed December 27, 2026

[Publisher model card](https://huggingface.co/Supertone/supertonic-2) · [Pinned configuration](https://huggingface.co/Supertone/supertonic-2/blob/75e6727618a02f323c720cba9478152d4bc16ca4/onnx/tts.json) · [ONNX Runtime for Android](https://central.sonatype.com/artifact/com.microsoft.onnxruntime/onnxruntime-android/1.24.3)

Auvia fetches the pinned license, Unicode map, speaker styles and four graphs. The installer validates the data shapes and four graph digests before activating the staged directory in private storage. During inference it normalizes English text, splits by sentence and length, predicts durations and generates mono 44.1 kHz floating-point audio. The playback queue bounds lookahead. Native memory pressure, thermal behavior and perceived naturalness need checks with the chosen chat model on the actual phone.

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
