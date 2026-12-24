# Parakeet-TDT (Speech-to-Text)

On-device speech recognition with Parakeet-TDT-0.6B-v3 in 25 European
languages, with measured word times. The encoder runs on the Hexagon
NPU through TheStage's own NPU runtime; the decoder runs on the CPU.

Usage (batch `infer`, live captions, word timestamps, configuration) is
on [asr.md](./asr.md). This page covers what is specific to the
Parakeet bundle.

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
    engines_path = "TheStageAI/parakeet-tdt-0.6b-v3"  // HF repo or local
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
  engines_path: 'TheStageAI/parakeet-tdt-0.6b-v3',
);

// audio_samples: Float32List, 16 kHz mono, samples in [-1.0, 1.0].
final result = await ASREngine(stt: 'stt').infer(
  audio_samples,
  config: const ASRGenerationConfig(language: 'auto'),
);
print(result.text);
```

## Languages

The model transcribes any of these languages without a hint.
`language` takes `auto` or one of these ISO codes; any other code fails
with `LANGUAGE_UNSUPPORTED`.

| Code | Language | Code | Language | Code | Language |
|---|---|---|---|---|---|
| `bg` | Bulgarian | `fi` | Finnish | `nl` | Dutch |
| `cs` | Czech | `fr` | French | `pl` | Polish |
| `da` | Danish | `hr` | Croatian | `pt` | Portuguese |
| `de` | German | `hu` | Hungarian | `ro` | Romanian |
| `el` | Greek | `it` | Italian | `ru` | Russian |
| `en` | English | `lt` | Lithuanian | `sk` | Slovak |
| `es` | Spanish | `lv` | Latvian | `sl` | Slovenian |
| `et` | Estonian | `mt` | Maltese | `sv` | Swedish |
|  |  |  |  | `uk` | Ukrainian |

- **`auto`** (the default of the JSON rows) and a code give the same
  transcript: the code does not steer the model.
- `result.language` is not set: the model does not report the language
  it heard.

## Word timestamps

`timestamps: WORD` (the default) returns every word with `t0` / `t1`
**measured** from the decoder: each word starts at the 80 ms frame on
which its first piece was emitted and ends one frame after its last.
`ASRCapabilities.measured_word_times` is `true` for this model.

Live captions use the `NAIVE` commit policy (see
[asr.md](./asr.md#configuration)): words commit once repeated decodes
agree on them.

## JSON rows

`TheStageAI.infer` / `TheStageFlutterSDK.infer` on a Parakeet model take
`audio` plus the `ASRGenerationConfig` keys (see
[asr.md](./asr.md#transcribe-audio)). A payload without `language` gets
`auto`. The single row carries the `ASRResult` keys of
[asr.md](./asr.md#result-object) plus `generated_tokens` and `metrics`.

`load_components` / `unload_components` with `parakeet-tdt` (or `all`)
load or free the encoder and the decoder together.

## Windows

- Long audio is cut into **15 s** windows (the bundle's
  `max_window_s`); the windows are glued on their word times.
- With a VAD (`ASREngine(stt, vad)`), window cuts move into confirmed
  silence and windows without speech are skipped.
- Mismatched-rate input is **not** resampled: convert to 16 kHz mono
  float first.

## Load Progress, Prefetch, Cleanup

The same as for every ASR model: `on_load_progress` on `start_model` /
`prefetch_model` ([whisper.md](./whisper.md#load-progress),
[README.md](./README.md#load-progress)), `TheStageAI.prefetch_model(
repo_id = "TheStageAI/parakeet-tdt-0.6b-v3")` to download ahead, and
`stop_model(model_name = "stt")` to free it.

## License

Parakeet-TDT-0.6B-v3 is NVIDIA's model, released under
[CC-BY-4.0](https://creativecommons.org/licenses/by/4.0/)
(`nvidia/parakeet-tdt-0.6b-v3`). An app that ships it credits NVIDIA
and names the license.
