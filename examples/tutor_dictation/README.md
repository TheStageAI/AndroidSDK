# tutor_dictation

The example behind the tutorial
[Voice input for a field inspection report](https://docs.thestage.ai/tutorials/source/on_device_dictation.html).
A building inspector's report screen: tap **Dictate**, say
*"Water stain on the north wall of unit 4B, about 30 cm wide."*, and
the words appear in the **Findings** field while you speak: settled words in black, the words still being decided in grey.
After a pause they turn black. Tap **Stop**: the last words are kept and
the microphone is released.

`lib/main.dart` is the tutorial's Flutter (Android) tab. The Kotlin tab
is `android/app/src/main/kotlin/ai/thestage/qlip/tutor_dictation/Dictation.kt`:
the same steps with the Kotlin API. The app runs it instead of the
Dart code when built with `--dart-define=KOTLIN=true`; the screen
and the output are the same.

## Prerequisites

- A TheStage API token, as `TS_API_TOKEN` in `secrets.json`.
- A phone with Snapdragon 8 Gen 2, 8 Gen 3, 8 Elite or 8 Elite Gen 5,
  Android 9+ (minSdk 28).

Models (downloaded on the first **Dictate**, about 600 MB): Silero VAD,
TheWhisper Large V3 Turbo.

## Run

```bash
# from the repo root
./scripts/setup.sh    # one-time; creates examples/*/secrets.json
$EDITOR examples/tutor_dictation/secrets.json

cd examples/tutor_dictation
flutter pub get
flutter run --release --dart-define-from-file=secrets.json -d <DEVICE_ID>
```

Allow the microphone when asked. `--dart-define=LANGUAGE=de` dictates
another language (`auto` detects it).
