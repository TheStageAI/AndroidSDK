# TheStage Android SDK 1.3.0

Pin this tag; the examples and the Flutter dependency use
`ref: v1.3.0`.

This release adds NeuTTS Mini 1, with voices cloned on the phone
from a short recording, NeuTTS-2E, which speaks in seven emotions,
and three more speech models. It keeps long chats going, and embeds
and speaks long texts whole. Some results change: read
[Behaviour changes](#behaviour-changes) before you upgrade.

## What your app gains

### New models

- **NeuTTS Mini 1** (`TheStageAI/neutts-mini-1`), Neuphonic's
  text-to-speech model: English (US and UK), French, German,
  Spanish, Portuguese, Italian, Korean and Chinese, with six voices,
  each of which speaks every language. It runs on the NPU of
  Snapdragon 8 Gen 2, 8 Gen 3, 8 Elite and 8 Elite Gen 5, and on the
  CPU of other phones. On a Galaxy S25 (Snapdragon 8 Elite) it speaks
  more than 20 times as fast as real time. See
  [docs/neutts_mini.md](./docs/neutts_mini.md).
- **Voice cloning on the device.** `TheStageAI.clone_voice` makes a
  NeuTTS Mini 1 voice from 1 to 15 s of one speaker's recorded speech
  and its transcript; requests then name it as `voice_id`.
  `TheStageAI.cloned_voices` lists, renames and deletes the voices;
  Flutter has `clone_voice`, `cloned_voices`, `rename_cloned_voice`
  and `delete_cloned_voice`. The recording and the voice stay on the
  phone. The first clone downloads and starts a small voice encoder
  model. `import_voice` adds a Neuphonic voice file (`.mtv`) the
  same way. A voice fits the model weights it was made for: a new
  revision of the same weights keeps it, and a model with other
  weights refuses it with an error. See
  [docs/neutts_mini.md](./docs/neutts_mini.md#voice-cloning).
- **NeuTTS-2E** (`TheStageAI/NeuTTS-2E`), Neuphonic's English
  text-to-speech model with emotions: `neutral`, `angry`,
  `disgusted`, `fearful`, `happy`, `sad` and `surprised`, in four
  voices. Set a default emotion at `start_model`, one per request
  (`emotion` in `input_json`), or one per push streamer
  (`open_tts_streamer(emotion = ...)`); the start result lists them in
  `emotions`. It runs on the NPU of Snapdragon 8 Gen 2, 8 Gen 3,
  8 Elite and 8 Elite Gen 5. On a Galaxy S25 (Snapdragon 8 Elite) it
  speaks more than five times as fast as real time. See
  [docs/tts.md](./docs/tts.md#emotions-neutts-2e).
- **Parakeet-TDT 0.6B v3** (`TheStageAI/parakeet-tdt-0.6b-v3`):
  speech-to-text in 25 European languages with measured word
  times, through the ASR API (`ASREngine`). The encoder runs on the
  NPU, the decoder on the CPU. See [docs/parakeet.md](./docs/parakeet.md).
- **Cohere Transcribe 2.0 Nano** (`TheStageAI/cohere-transcribe-2.0-nano`):
  speech-to-text in 14 languages, including Arabic, Chinese,
  Japanese, Korean and Vietnamese, with measured word times, through
  the ASR API (`ASREngine`). The encoder and the decoder run on the
  NPU. On a Galaxy S25 (Snapdragon 8 Elite) it transcribes more than
  30 times as fast as real time. See
  [docs/cohere_transcribe.md](./docs/cohere_transcribe.md).
- **Qwen3-TTS 12 Hz 0.6B** (`TheStageAI/Qwen3-TTS-12Hz-0.6B-Base`,
  model type `qwen3-tts`): text-to-speech with 14 bundled voices, a
  female and a male one for each of English, French, German,
  Italian, Portuguese, Russian and Spanish; batch, streaming and
  push streaming through the same calls as the other TTS models.
  On a Galaxy S25 (Snapdragon 8 Elite) it speaks more than twice as
  fast as real time. See [docs/qwen3_tts.md](./docs/qwen3_tts.md).

### TheWhisper

- **TheWhisper v3.** `TheStageAI/thewhisper-large-v3-turbo` now pins
  a new build: faster on the NPU (measured on Snapdragon 8 Elite and
  8 Gen 3) and slightly more accurate on English test sets.
- **Keywords**: `ASRGenerationConfig.keywords` gives TheWhisper the
  names and terms your users say, for every window of a file and
  every pass of a live session. Order is priority: entries past the
  model's 64 keyword tokens are dropped from the end.
  `capabilities.keywords`, `keyword_token_limit` and `keyword_fit`
  tell what the loaded model reads; a model that reads no list
  throws `KEYWORDS_UNSUPPORTED`. See
  [docs/asr.md](./docs/asr.md#keywords).
- Transcriptions start sooner: on a OnePlus 12 (Snapdragon 8 Gen 3)
  a short clip returns about 0.1 s earlier.
- `text_context: SUBMITTED` needs a TheWhisper build that supports
  it, such as the one this release pins; other ASR models and earlier
  TheWhisper builds throw `TEXT_CONTEXT_UNSUPPORTED`.

### ASR API

- **Transcript mode.** `transcript_mode` (Kotlin and Flutter
  `ASRGenerationConfig`) picks between `VERBATIM`, which keeps
  fillers, repetitions and false starts, and `CLEAN`, which drops
  them, on a model that offers both; Cohere Transcribe does.
  `capabilities.transcript_modes` lists the styles a model offers;
  any other model throws `TRANSCRIPT_MODE_UNSUPPORTED` when the
  field is set. See [docs/asr.md](./docs/asr.md#transcript-mode).

### Chats and embeddings

- **Long chats keep going.** When a conversation outgrows the
  model's context, the SDK leaves out the oldest turns and answers
  from the rest; `dropped_messages` says how many went. The system
  prompt and the last user message always stay. See
  [docs/llm.md](./docs/llm.md#conversations-over-the-context).
- **Long texts are embedded whole.** EmbeddingGemma splits a text
  over 2048 tokens at sentence ends and averages the pieces. The
  result also carries each piece with its own vector (`chunks`), to
  index long documents; `chunk_size` and `chunk_overlap` set the
  split. See
  [docs/embedding_gemma.md](./docs/embedding_gemma.md#long-text).

### App setup and builds

- **NPU models load with the default native-library packaging.** An
  app no longer needs `jniLibs.useLegacyPackaging = true`: when the
  libraries stay inside the APK, the SDK copies its NPU modules once
  into app-private storage on the first NPU load.
- **Release builds with R8 need no rules of your own**: the AAR
  carries its consumer rules.
- A Kotlin app that calls `registerContext` and `initialize` opens
  NPU models with no further setup.
- The Flutter plugin builds on Android Gradle Plugin 8 and on 9
  (with or without its built-in Kotlin), with no setting in the app.

### Text-to-speech

- **Speech text is read as written.** Amounts, dates, units, phone
  numbers and names are spoken in full: "12,50 €" with its currency,
  "Erdoğan" with its "g", and Italian reads dates, units and degrees.
- NeuTTS streams start sooner.
- NeuTTS takes a language as an ISO code (`de`) or a name
  (`german`).
- Pocket TTS keeps the punctuation and hyphens the model reads:
  Chinese full-width marks, hyphens inside Portuguese words, and the
  French space before `?` and `!`.
- **Text is read more naturally in eight languages.** Korean reads
  brackets and colons as pauses, a single capital letter in Hangul,
  and "10:30에" as a time. French and Italian spell out initials
  ("OPA", "KNP"). German and Portuguese keep hyphenated words whole
  ("guarda-chuva"). English, German, Portuguese and Spanish pause at
  quoted words. Italian text without a final mark is read as a
  finished sentence. Chinese reads 长 in "长达" and "长约" as cháng.
- **Phonon, Pocket TTS and Qwen3-TTS are faster on Snapdragon
  8 Gen 3.** On a OnePlus 12, their audio stages on the NPU take 9% to
  39% less time.

### Voice agent

- The Flutter voice agent takes `speculative_decoding`,
  `unspoken_tags`, app tools (`TSAgentTool`), and a WAV file as audio
  source or sink, as the Kotlin agent does.
- From Kotlin, `llm_thinking` lets the agent's model reason before it
  answers (the reasoning is not spoken), and `Tool.with_lead_in()`
  has the agent say a short line while a slow tool runs.

### Downloads

- **Downloads can be cancelled and resume.** From Kotlin,
  `TheStageAI.cancel_download(repo_id)`, or cancelling the coroutine
  that called `prefetch_model`, stops the transfer at once. The next
  download continues from what is already on disk, also after a
  dropped connection.

### Examples

- Nine new example apps, each the Android side of a docs tutorial:
  `tutor_semantic_search`, `tutor_support_assistant`,
  `tutor_voice_assistant`, `tutor_language_tutor`,
  `tutor_read_aloud`, `tutor_dictation`, `tutor_smart_dictation`,
  `tutor_meeting_notes` and `tutor_visit_note`.

## Behaviour changes

Check these if your app relies on the old result.

- **Embeddings: vectors of texts over 2048 tokens change.**
  EmbeddingGemma 2 used to drop the rest of the text, and
  EmbeddingGemma-300m split it at fixed token counts. Index such
  texts again. Vectors of texts that fit are the same.
- **LLM: an over-long conversation drops its oldest turns** instead
  of failing with `InputTooLongException`. The call still fails when
  the last message alone does not fit, and for a conversation with
  images. If your app trims or summarizes on that exception, check
  `dropped_messages` instead.
- **NeuTTS and Whisper: inference with an unloaded component is an
  error** that names the component. Before, it returned empty audio
  or an empty transcript. Call `load_components` first.
- **NeuTTS: a load fails when the audio codec cannot open**, instead
  of returning empty audio later.
- **Multilingual NeuTTS: a `language` in a request is for that request
  only.** Before, it stayed for the next requests. A request without
  one now speaks the language set at load or with `set_voice`, else
  the voice's own. If your app sent the language once and relied on
  it staying, send it with each request or set it at load.
- **NeuTTS: batch `infer` returns all of a long text**, so its audio
  can be much longer than 20 s.
- **TTS: numbers, dates, units, names, initials, hyphenated words and
  quotes can sound different** in most languages. If your app rewrites such text to
  work around a misreading, check whether it still needs to.
- **VLM: photos are turned upright by their EXIF tag**, so answers
  about portrait photos change. An app that rotates the pixels itself
  must also reset the tag.
- **Multi-speaker transcription: `auto` follows the spoken language.**
  Before, it decoded every turn as English. Pass the language code if
  you know it, above all for very short turns.
- **`stop_model` during a load cancels it.** It returns `stopped` and
  the waiting `start_model` fails as cancelled. Before, it threw
  `UnknownModel` and the model loaded anyway.
- **`AudioStreamPlayer.drain()` leaves the player running**, so audio
  enqueued after it plays; before, that audio was dropped. Call
  `stop()` when you are done with the player.
- **ASR streaming with `THESTAGE_V5_5`: a turn ends on silence** and
  needs no turn-detector model. The voice agent still uses the turn
  detector with it.
- **Voice agent: a reply that is entirely inside `unspoken_tags` is
  spoken**, not silent.

## Upgrading from 1.2.x

- Change the dependency ref to `v1.3.0`, and go through
  [Behaviour changes](#behaviour-changes).
- TheWhisper downloads its new build once, on the first load after
  the upgrade. Every other model 1.2.0 pins keeps its revision and
  is not downloaded again. NeuTTS Mini 1 and its voice encoder
  download only when the app starts the model or clones its first
  voice.
- An app that pins an earlier TheWhisper revision and sets
  `text_context: SUBMITTED` now gets `TEXT_CONTEXT_UNSUPPORTED`:
  drop the revision override to use the pinned build.
- `jniLibs.useLegacyPackaging = true` is now optional; keep it to
  extract the libraries on install and skip the one-time copy.

## Binary

| file | sha256 |
|---|---|
| `TheStageCore.aar` | `abbbdfd9ab27feb39c096d883a236d8b181c75bd5e1d6c5959f3f51b4933c00f` |

## Models

Each model is pinned to the revision tested with this release, and
the SDK resolves it automatically: a request with an empty
`revision` downloads exactly that commit.

## Verify

```bash
shasum -a 256 TheStageCore.aar
```
