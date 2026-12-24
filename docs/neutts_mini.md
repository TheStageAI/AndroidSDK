# NeuTTS Mini 1 (Text-to-Speech)

On-device text-to-speech with Neuphonic's NeuTTS Mini 1: eight
languages, six bundled voices, voices cloned on the phone from a few
seconds of recorded speech, and voice files made with Neuphonic's
tools. Output is 24 kHz mono.

## Model

| HF repo | `model_type` |
|---|---|
| `TheStageAI/neutts-mini-1` | `neutts` |

The repository carries two bundles: one for the NPU and one for the
CPU. On Snapdragon 8 Gen 2, 8 Gen 3, 8 Elite and 8 Elite Gen 5 the
SDK downloads the NPU bundle; on other phones, and when the NPU
bundle cannot open, it uses the CPU bundle. Both speak the same way.
On a Galaxy S25 (Snapdragon 8 Elite) it speaks more than 20 times as
fast as real time on the NPU, and about 10 times on the CPU.

NeuTTS Mini 1 has no separate pipeline class: start it under a model
name and call `infer` / `infer_stream` on that name, as with the
other TTS models. The SDK resolves `model_type` from the repo id, so
pass it only for a local bundle.

## Basic Usage

**Kotlin**

```kotlin
import ai.thestage.qlip.TheStageAI

// Inside a coroutine (initialize / start_model / infer are suspend).
TheStageAI.registerContext(context)
TheStageAI.initialize(api_token = "your-api-token")

TheStageAI.start_model(
    model_name = "tts",
    engines_path = "TheStageAI/neutts-mini-1",
)

val out = TheStageAI.infer(
    model_name = "tts",
    input_json = mapOf("text" to "Ha 21 cani.", "language" to "it"),
)
val audio = (out[0]["audio"] as List<Double>)
    .map { it.toFloat() }.toFloatArray()     // 24 kHz mono
```

**Flutter**

```dart
await TheStageFlutterSDK.start_model(
  model_name: 'tts',
  engines_path: 'TheStageAI/neutts-mini-1',
);
final out = await TheStageFlutterSDK.infer(
  model_name: 'tts',
  input_json: {'text': 'Ha 21 cani.', 'language': 'it'},
);
```

## Languages

| Language | Code |
|---|---|
| English (US) | `en` |
| English (UK) | `en-gb` |
| French | `fr` |
| German | `de` |
| Spanish | `es` |
| Portuguese | `pt` |
| Italian | `it` |
| Korean | `ko` |
| Chinese | `zh` |

`language` takes the code or the language's English name
(`"Italian"`); British English is chosen by its code only. Any other
value is an error. Numbers, dates, units, initials and punctuation in
the text are read as a speaker of that language would read them; pass
the text as written.

## Voices

The bundle has six voices. Every voice speaks every language.

| Voice | Its own language | Default voice of |
|---|---|---|
| `en_1` | English | `en`, `en-gb`, `pt`, `it`, `ko` |
| `en_2` | English | |
| `de_1` | German | `de` |
| `es_1` | Spanish | `es` |
| `fr_1` | French | `fr` |
| `zh_1` | Chinese | `zh` |

- A `language` without a `voice_id` speaks in that language's default
  voice. Once the app names a voice, the voice stays when the
  language changes.
- A request's `language` is for that request only. A request without
  one speaks the `language` of the start config, else the voice's own.
- A request's `voice_id` stays for the requests after it.
- `ModelStatus.voices` lists the bundle's voices.

**Credit.** `de_1`, `es_1`, `fr_1` and `zh_1` come from
[FLEURS](https://huggingface.co/datasets/google/fleurs) (Conneau et
al., 2022), released by Google under
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), cut to a
few words and encoded by Neuphonic. `en_1` and `en_2` come from
[Mozilla Common Voice](https://commonvoice.mozilla.org) (CC0 1.0),
encoded by Neuphonic. The model is under the NeuTTS Open License
v1.1, shipped as `NEUTTS_LICENSE.txt`; an app that ships the FLEURS
voices must credit FLEURS.

## Start Config

| Key | Meaning |
|---|---|
| `voice_id` | A bundled or [cloned](#voice-cloning) voice; empty or absent is the language's default voice |
| `voice_dir` | A voice folder outside the bundle; wins over `voice_id` |
| `language` | The default language (code or name); absent is the voice's own |

## Inputs / Outputs

`infer` and `infer_stream` take:

| Key | Type | Meaning |
|---|---|---|
| `text` | `String` | Text to synthesize (required) |
| `voice_id` | `String` | Switches to this voice; it stays for later requests |
| `language` | `String` | The language of this request only |
| `seed` | `Int` | Sampling seed; same seed and text give the same audio |
| `output_sample_rate` | `Int` | Resample to this rate; default is the model's 24000 |

`infer_stream` also takes `realtime_gate` (generation stays about
`realtime_lead_ms` ahead of playback) and `realtime_lead_ms`.

`infer` returns one map: `audio` (`List<Double>`), `sample_rate`,
`duration` (seconds), `frames`, `stop_reason`, `rtf` (audio seconds
per wall second) and timings. `infer_stream` emits `kind = "audio"`
chunks with `audio` (`FloatArray`) and `sample_rate`; the last one is
`is_final`.

## Streaming

For text that arrives in pieces (an LLM's reply, say), open a push
streamer: it speaks each sentence as soon as it is complete. The
Voice Agent uses NeuTTS Mini 1 the same way.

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

## Voice Cloning

NeuTTS Mini 1 can speak in a voice made on the phone from a short
recording of one speaker. The recording, the transcript and the voice
never leave the device.

**The recording.** Mono PCM at 8 to 192 kHz, holding 1 to 15 s of
speech (5 to 8 s is best) and no more than a minute in all, with its
transcript: the words spoken, in the language spoken. One clear
speaker, little background noise.

**Kotlin**

```kotlin
TheStageAI.start_model(
    model_name = "tts",
    engines_path = "TheStageAI/neutts-mini-1",
)

val voice = TheStageAI.clone_voice(
    model_name = "tts",
    audio = recording,              // FloatArray, mono
    sample_rate = 48_000,
    transcript = "Thanks for calling, I'll get back to you tomorrow.",
    language = "en",
    name = "Anna",
)

TheStageAI.infer(
    model_name = "tts",
    input_json = mapOf("text" to "Hello again!", "voice_id" to voice.id),
)

// List, rename and delete. Needs registerContext.
val all = TheStageAI.cloned_voices.all          // sorted by name
TheStageAI.cloned_voices.rename(voice.id, "Anna (work)")
TheStageAI.cloned_voices.remove(voice.id)       // false: no such voice
```

`ClonedVoice` carries `id`, `name`, `language`, `transcript`,
`seconds` (the speech used) and `created_ms`. A rename keeps the id.

**Flutter**

```dart
final voice = await TheStageFlutterSDK.clone_voice(
  model_name: 'tts',
  audio: recording,                 // Float32List, mono
  sample_rate: 48000,
  transcript: "Thanks for calling, I'll get back to you tomorrow.",
  language: 'en',
  name: 'Anna',
);

await TheStageFlutterSDK.infer(
  model_name: 'tts',
  input_json: {'text': 'Hello again!', 'voice_id': voice.voice_id},
);

final all = await TheStageFlutterSDK.cloned_voices();
await TheStageFlutterSDK.rename_cloned_voice(voice.voice_id, 'Anna (work)');
await TheStageFlutterSDK.delete_cloned_voice(voice.voice_id);
```

The Dart `ClonedVoice` carries `voice_id`, `name`, `language`,
`transcript`, `seconds` and `created`.

**The voice encoder.** Cloning runs a second, small model,
`TheStageAI/neutts-mini-1-voice-encoder`. The first `clone_voice`
call downloads and starts it under the name
`neutts-mini-voice-encoder`, and it stays loaded for the next clones.
Stop it when the app is done cloning:

```kotlin
TheStageAI.stop_model("neutts-mini-voice-encoder")
```

Pass `encoder_path` to `clone_voice` to use a local encoder bundle.

**Where voices live.** Cloned voices are kept in the app's own
storage, so they last until the app deletes them or is uninstalled.
Name one as `voice_id`, in a request or in the start config, like a
bundled voice; its own language is the one it was cloned in.

**After an update.** A cloned voice fits the model weights it was
made for. A new revision of the same weights, or a new SDK version,
keeps it working. A model with other weights refuses it: a start or
a request with that voice fails with an error that says so, rather
than speaking in a wrong voice, and the app clones it again from its
recording. Keep the recording and transcript if your users should not
have to record again.

**Importing a voice file.** `import_voice` adds a voice made outside
the app: a Neuphonic voice file (`.mtv`) made for NeuTTS Mini 1, such
as one written by Neuphonic's tools. The file holds no transcript, so
pass every word of the recording it was made from, in its language.
The file is checked before anything is stored, and the voice joins
the cloned ones: name it as `voice_id`, list, rename and delete it the
same way.

```kotlin
val imported = TheStageAI.import_voice(
    model_name = "tts",
    data = File(path).readBytes(),  // a .mtv file
    transcript = "Thanks for calling, I'll get back to you tomorrow.",
    language = "en",
    name = "Anna",
)
```

```dart
final imported = await TheStageFlutterSDK.import_voice(
  model_name: 'tts',
  data: bytes,                      // Uint8List, a .mtv file
  transcript: "Thanks for calling, I'll get back to you tomorrow.",
  language: 'en',
  name: 'Anna',
);
```

`import_voice` throws `ModelAPIError` for a file that is not such a
voice, a transcript whose words do not match it, or a model that takes
no imported voices.

**Errors.** `clone_voice` throws `ModelAPIError` when the model
under `model_name` does not clone voices, the transcript has no
words, the recording is silent, its speech is shorter than 1 s or
longer than 15 s, the recording is over a minute, or the sample rate
is out of range.

## Cleanup

```kotlin
TheStageAI.stop_model("tts")
TheStageAI.stop_model("neutts-mini-voice-encoder")   // if you cloned
```
