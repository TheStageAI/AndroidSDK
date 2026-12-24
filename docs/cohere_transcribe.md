# Cohere Transcribe (Speech-to-Text)

On-device speech recognition with Cohere Transcribe 2.0 Nano in 14
languages, with measured word times and two transcript styles. The
encoder and the decoder run on the Hexagon NPU through TheStage's own
NPU runtime; the word times are computed on the CPU.

Usage (batch `infer`, live captions, word timestamps, transcript mode,
configuration) is on [asr.md](./asr.md). This page covers what is
specific to the Cohere Transcribe bundle.

## Basic Usage

**Kotlin**

```kotlin
import ai.thestage.qlip.TheStageAI
import ai.thestage.qlip.models.asr.ASRGenerationConfig

// Inside a coroutine (initialize / start_model / infer are suspend).
TheStageAI.registerContext(context)
TheStageAI.initialize(api_token = "your-api-token")

TheStageAI.start_model(
    model_name = "stt",
    engines_path = "TheStageAI/cohere-transcribe-2.0-nano"  // HF repo or local
)

// 16 kHz mono FloatArray, see the audio contract on asr.md.
val result = TheStageAI.asr_engine(stt = "stt")
    .infer(audio_samples, ASRGenerationConfig(language = "auto"))
println(result.text)
```

**Flutter**

```dart
import 'package:thestage_android_sdk/thestage_android_sdk.dart';

await TheStageFlutterSDK.initialize(api_token: 'your-api-token');

await TheStageFlutterSDK.start_model(
  model_name: 'stt',
  engines_path: 'TheStageAI/cohere-transcribe-2.0-nano',
);

// audio_samples: Float32List, 16 kHz mono, samples in [-1.0, 1.0].
final result = await ASREngine(stt: 'stt').infer(
  audio_samples,
  config: const ASRGenerationConfig(language: 'auto'),
);
print(result.text);
```

## Languages

`language` takes `auto` or one of these ISO codes; any other code fails
with `LANGUAGE_UNSUPPORTED`.

| Code | Language | Code | Language | Code | Language |
|---|---|---|---|---|---|
| `ar` | Arabic | `es` | Spanish | `nl` | Dutch |
| `de` | German | `fr` | French | `pl` | Polish |
| `el` | Greek | `it` | Italian | `pt` | Portuguese |
| `en` | English | `ja` | Japanese | `vi` | Vietnamese |
|  |  | `ko` | Korean | `zh` | Chinese |

- **`auto`** (the default of the JSON rows): the model follows the
  language it hears. It does not report that language:
  `result.language` is not set. `language_detection: true` decodes
  the same way.
- **A code**: the code goes into the model's prompt and steers the
  decode toward that language; `result.language` is that code. The
  code is not checked against the audio, so pass one only when you
  know the language.

## Transcript mode

The model writes the same speech in two styles, and
`transcript_mode` picks one (see
[asr.md](./asr.md#transcript-mode)):

- `VERBATIM` (the default when unset): fillers, repetitions and
  false starts kept.
- `CLEAN`: the same speech without them.

`capabilities.transcript_modes` lists both for this model.

## Word timestamps

`timestamps: WORD` (the default) returns every word with `t0` / `t1`
**measured** from the model's own alignment heads: the transcript is
aligned to the audio's 80 ms encoder frames, then each word's start
and end move to the 10 ms frame where the model scores a word
boundary. `ASRCapabilities.measured_word_times` is `true` for this
model.

- Chinese and Japanese, written without spaces, are timed piece by
  piece as the model wrote them.
- A word of punctuation only takes the time where the word before it
  ends.
- When a window's transcript cannot be aligned to its audio, that
  window's words are spread evenly over it instead.
- `timestamps: SEGMENT` is not supported and fails with
  `TIMESTAMPS_UNSUPPORTED`.

Live captions default to the `THESTAGE_V5` commit policy (see
[asr.md](./asr.md#configuration)), which uses the measured times to
commit a sentence at a time.

## Text context

The model takes no previous text and no keyword list:
`text_context: SUBMITTED` fails with `TEXT_CONTEXT_UNSUPPORTED`, and a
non-empty `keywords` list with `KEYWORDS_UNSUPPORTED`.

## JSON rows

`TheStageAI.infer` / `TheStageFlutterSDK.infer` on a Cohere Transcribe
model take `audio` plus the `ASRGenerationConfig` keys (see
[asr.md](./asr.md#transcribe-audio)), `transcript_mode` included. A
payload without `language` gets `auto`. The single row carries the
`ASRResult` keys of [asr.md](./asr.md#result-object) plus
`generated_tokens` and `metrics`.

`load_components` / `unload_components` with `cohere-transcribe`
(or `model`, or `all`) load or free the model; the encoder and the
decoder are one unit.

## Windows

- Audio up to 10 s runs in a **10 s** window, audio up to 30 s in a
  **30 s** window.
- Longer audio is cut into **30 s** windows (the bundle's
  `max_window_s`), with `overlap` (default `0.2`) reused by the next
  window; the windows are glued on their word times.
- Each window decodes at most 12 tokens per second of audio plus 4
  (at least 32), and never more than 442 tokens. `max_new_tokens`
  replaces the per-second budget, within the same 442.
- With a VAD (`ASREngine(stt, vad)`), window cuts move into confirmed
  silence and windows without speech are skipped.
- Mismatched-rate input is **not** resampled: convert to 16 kHz mono
  float first.

## Speed and accuracy

On a Galaxy S25 (Snapdragon 8 Elite) it transcribes more than 30 times
as fast as real time.

On 557 FLEURS test clips (40 per language, 14 languages), the word
error rate on the phone averages 5.4% over the languages, about
the same as the original model on those clips.

## Load Progress, Prefetch, Cleanup

The same as for every ASR model: `on_load_progress` on `start_model` /
`prefetch_model` ([whisper.md](./whisper.md#load-progress),
[README.md](./README.md#load-progress)), `TheStageAI.prefetch_model(
repo_id = "TheStageAI/cohere-transcribe-2.0-nano")` to download ahead,
and `stop_model(model_name = "stt")` to free it.

## License

Cohere Transcribe 2.0 Nano is Cohere Labs' model, released under
[Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0)
(`CohereLabs/cohere-transcribe-2.0-nano`). An app that ships it keeps
the license notice.
