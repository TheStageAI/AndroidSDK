# tutor_language_tutor

The example behind the tutorial
[A daily speaking drill for a language app](https://docs.thestage.ai/tutorials/source/on_device_language_tutor.html).
A 5-minute daily speaking drill: today's scenario is ordering at a café
in Madrid, and the on-device tutor plays the waiter. It answers in one
or two simple sentences, corrects your most important mistake
("Decimos: «un café»") and asks a question to keep you talking. Each of
your turns is shown as "heard", which is the cheapest pronunciation
feedback there is. Pick the practice language at the top: the agent
restarts with recognition, voice and prompt in that language.

When the drill ends (after 5 minutes, or on **Done**) the app picks the
corrections out of the tutor's replies with a regular expression, saves
the day's result (`drills.json` in the app's files: date, scenario,
turns, corrections) and shows it. The next drill adds "Practice these
again: ..." with the last corrections to the tutor prompt.

`lib/main.dart` follows the tutorial's steps (comments `Step 1` ...
`Step 5`); `MainActivity.kt` asks for the microphone at launch. The
language model runs with thinking off and greedy decoding, and any
stray thinking text is never shown or parsed.

## Prerequisites

- A TheStage API token, as `TS_API_TOKEN` in `secrets.json`.
- A phone with Snapdragon 8 Gen 2, 8 Gen 3, 8 Elite or 8 Elite Gen 5,
  Android 9+ (minSdk 28).

Models (downloaded on the first **Start talking**, then cached): Silero
VAD, TheWhisper Large V3 Turbo, LFM3-1.7B, NeuTTS nano multilingual.

## Run

```bash
# from the repo root
./scripts/setup.sh    # one-time; creates examples/*/secrets.json
$EDITOR examples/tutor_language_tutor/secrets.json

cd examples/tutor_language_tutor
flutter pub get
flutter run --release --dart-define-from-file=secrets.json -d <DEVICE_ID>
```

Allow the microphone, tap **Start talking** and say "Quiero una café con
leche": the tutor corrects it to "un café" and asks a question. Tap
**Done** to see and save the result.

`--dart-define=VOICE=paul` picks another voice,
`--dart-define=LLM=TheStageAI/LFM2.5-1.2B` another model.
