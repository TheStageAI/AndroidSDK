# Qwen3-TTS (Text-to-Speech)

On-device text-to-speech with Qwen3-TTS 12 Hz 0.6B: a language model
writes 16 audio codes every 80 ms and a streaming codec turns them
into 24 kHz audio. Both run on the NPU. Voices are precomputed voice
packs; the SDK does not make voices from audio.

## Model

| HF repo | `model_type` |
|---|---|
| `TheStageAI/Qwen3-TTS-12Hz-0.6B-Base` | `qwen3-tts` |

The bundle carries 14 voices, a female and a male one for each of
English, French, German, Italian, Portuguese, Russian and Spanish:

| Language | Voices |
|---|---|
| English | `english_female` (default), `english_male` |
| French | `french_female`, `french_male` |
| German | `german_female`, `german_male` |
| Italian | `italian_female`, `italian_male` |
| Portuguese | `portuguese_female`, `portuguese_male` |
| Russian | `russian_female`, `russian_male` |
| Spanish | `spanish_female`, `spanish_male` |

They are the voices of the iOS SDK's Qwen3-TTS bundle, under the
same ids. The SDK resolves `model_type` from the repo id, so pass it
only for a local bundle. The model runs on Snapdragon 8 Gen 2,
8 Gen 3, 8 Elite and 8 Elite Gen 5; on a Galaxy S25 (Snapdragon 8
Elite) it speaks more than twice as fast as real time.

Qwen3-TTS is a TTS model of the same API as NeuTTS and Phonon: there
is no separate pipeline class. Start it under a model name and call
`infer` / `infer_stream` on that name.

## Basic Usage

**Kotlin**

```kotlin
import ai.thestage.qlip.TheStageAI

// Inside a coroutine (initialize / start_model / infer are suspend).
TheStageAI.registerContext(context)
TheStageAI.initialize(api_token = "your-api-token")

TheStageAI.start_model(
    model_name = "tts",
    engines_path = "TheStageAI/Qwen3-TTS-12Hz-0.6B-Base",
    config = mapOf("voice_id" to "english_female"),
)

val out = TheStageAI.infer(
    model_name = "tts",
    input_json = mapOf("text" to "Hello, world!"),
)
val audio = (out[0]["audio"] as List<Double>)
    .map { it.toFloat() }.toFloatArray()     // 24 kHz mono
```

**Flutter**

```dart
await TheStageFlutterSDK.start_model(
  model_name: 'tts',
  engines_path: 'TheStageAI/Qwen3-TTS-12Hz-0.6B-Base',
  config: {'voice_id': 'english_female'},
);
final out = await TheStageFlutterSDK.infer(
  model_name: 'tts',
  input_json: {'text': 'Hello, world!'},
);
```

## Start Config

| Key | Meaning |
|---|---|
| `voice_id` | A voice of the bundle; empty or absent is the default voice |
| `voice_dir` | A [voice folder](#voices) outside the bundle; wins over `voice_id` |
| `language` | The language to speak (ISO 639-1 code or name); default is the voice's |

`ModelStatus.voices` lists the bundle's voices.

## Inputs / Outputs

`infer` and `infer_stream` take:

| Key | Type | Meaning |
|---|---|---|
| `text` | `String` | Text to synthesize (required) |
| `seed` | `Int` | Sampling seed; same seed and text give the same audio |
| `temperature` | `Double` | Sampling temperature, `0`–`2`; default is the bundle's (0.9); `0` is greedy |
| `voice_id` | `String` | Switches to this bundle voice before the call |
| `language` | `String` | Switches the language before the call |
| `output_sample_rate` | `Int` | Resample to this rate; default is the model's 24000 |

`language` takes `en`, `de`, `es`, `fr`, `pt`, `it`, `ru`, `zh`,
`ja`, `ko` (or the language's English name); another value is not
rejected, and the call then names no language to the model. The bundled voices
cover English, French, German, Italian, Portuguese, Russian and
Spanish; for these languages numbers, decimals, percentages, clock
times, money amounts, dates and ordinals in the text are read as
words (Russian does not cover dates or ordinals).

`infer_stream` also takes `frames_per_chunk` (1–64, default 4: audio
per chunk in 80 ms frames), `first_frames_per_chunk` (default 1),
`realtime_gate` (default `true`: generation stays about
`realtime_lead_ms`, default 2000, ahead of playback) and
`realtime_lead_ms`.

`infer` returns one map: `audio` (`List<Double>`), `sample_rate`,
`duration` (seconds), `frames`, `stop_reason` (`eos` when the model
ended the speech), `rtf` (audio seconds per wall second) and stage
timings. `infer_stream` emits `kind = "audio"` chunks with `audio`
(`FloatArray`) and `sample_rate`; the last one is `is_final` and
carries `stop_reason`.

Text is split into sentences; each sentence is one utterance of the
model, and the audio of all of them is returned in order.

## Streaming

For text that arrives in pieces (an LLM's reply, say), open a push
streamer: it synthesizes each sentence as soon as it is complete.

```kotlin
val streamer = TheStageAI.open_tts_streamer(model_name = "tts")
scope.launch {
    streamer.output.collect { chunk ->
        chunk.audio?.let { player.write(it) }   // FloatArray, 24 kHz
    }
}
streamer.send("The first sentence arrives. ")
streamer.send("Then a second one")
streamer.finish()
```

In Flutter, push mode is the `tts_stream` channel's `stream_mode:
"push"` ([streaming.md](./streaming.md)).

## Voices

A voice is a folder holding `voice.json`: the speaker's reference
transcript (`ref_text`), the reference audio's codec frames
(`ref_codes`, 16 codes per frame), the speaker embedding
(`spk_embedding`, 1024 floats), `name` and `language`. It is the iOS
SDK's voice-pack format, so one voice folder serves both platforms;
the bundled voices are such folders. The voice id of a folder is its
name.

Pass a folder outside the bundle as `voice_dir` in the start config.
Through the singleton, pass `voice_id` / `language` with a call to
switch voice or language without restarting the model.

Voice sources: ten voices are synthetic references designed with
Qwen3-TTS VoiceDesign (Apache-2.0), with no real speaker;
`french_male`, `portuguese_female` and `portuguese_male` are
LibriVox recordings in the public domain; `english_male` is cloned
from LibriTTS-R speaker 6930 (Koizumi et al., 2023,
https://www.openslr.org/141/), licensed CC BY 4.0. An app that ships
`english_male` must credit LibriTTS-R.

## Cleanup

```kotlin
TheStageAI.stop_model("tts")
```
