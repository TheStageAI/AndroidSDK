# tutor_smart_dictation

The example behind the tutorial
[Voice replies in a team chat app](https://docs.thestage.ai/tutorials/source/on_device_smart_dictation.html).
A voice reply in a team chat channel. You talk; each finished sentence is rewritten by a small on-device LLM:
fillers removed, spoken corrections applied ("two, no wait, three"
becomes "3"), numbers as digits. Under each sentence the app shows what
was said and how long the rewrite took. A rewrite that looks wrong is
dropped and the raw words are kept.

`lib/main.dart` is the tutorial's Flutter (Android) tab. The Kotlin tab
is `android/app/src/main/kotlin/ai/thestage/qlip/tutor_smart_dictation/SmartDictation.kt`:
the same steps with the Kotlin API. The app runs it instead of the
Dart code when built with `--dart-define=KOTLIN=true`; the screen
and the output are the same.

## Prerequisites

- A TheStage API token, as `TS_API_TOKEN` in `secrets.json`.
- A phone with Snapdragon 8 Gen 2, 8 Gen 3, 8 Elite or 8 Elite Gen 5,
  Android 9+ (minSdk 28).

Models (downloaded on the first **Dictate**): Silero VAD, TheWhisper Large V3 Turbo,
LFM3-1.7B.

## Run

```bash
# from the repo root
./scripts/setup.sh    # one-time; creates examples/*/secrets.json
$EDITOR examples/tutor_smart_dictation/secrets.json

cd examples/tutor_smart_dictation
flutter pub get
flutter run --release --dart-define-from-file=secrets.json -d <DEVICE_ID>
```

Try "um so Priya the uh Atlas release moves to Tuesday at two, no
wait, three" (expect `Priya, the Atlas release moves to Tuesday at
3.`) and "can someone review my pull request" (expect the question,
not an answer). The prompt spells the channel's names (Priya Nair,
Tomasz Wolny, Atlas) as written; in an app, build that line from the
channel.

`--dart-define=LLM=TheStageAI/LFM2.5-1.2B` uses another model;
`--dart-define=LANGUAGE=de` dictates another language.
