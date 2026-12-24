# tutor_voice_assistant

The example behind the tutorial
[Hands-free cooking mode for a recipe app](https://docs.thestage.ai/tutorials/source/on_device_voice_assistant.html).
Cooking mode for a recipe (lemon butter spaghetti, serves 4). Tap
**Start** and talk with busy hands: "next step", "set a timer for 8
minutes", "how much butter for 6?". The agent answers out loud, and you
can talk over it to interrupt. The screen shows the current step (with
Back / Next), the timer, the tool calls, your words, the reply as it is
written and the agent's state, and marks a reply that was cut.

Everything runs on the phone: voice activity detection, speech
recognition, the language model and the voice.

## Two ways to run the same agent

The agent gets three functions of the app as tools: `go_to_step`,
`set_timer` and `ingredient_amount`. The app's own state sits behind
them (the step, the timer, the amounts), and every tool answers with a
short JSON the model reads. The same agent and tools, written twice:

- **Default: Kotlin** (the Kotlin tab of the tutorial).
  `android/.../CookingAgent.kt` builds the voice agent and its tools,
  `Cooking.kt` is the app's state, and `MainActivity.kt` connects the
  agent to the Flutter UI over a platform channel.
- **`--dart-define=AGENT=dart`: Dart** (the Flutter tab). The tools are
  `TSAgentTool`s in `lib/recipe.dart`, passed to
  `TSVoiceAgent.start(tools: ...)`; their handlers run in Dart.

`lib/main.dart` follows the tutorial's steps (comments `Step 1` ...
`Step 5`). The language model runs with thinking off, greedy and with
plain decoding (`speculative_decoding: false`), and any stray thinking
text is never shown or spoken.

## Prerequisites

- A TheStage API token, as `TS_API_TOKEN` in `secrets.json`.
- A phone with Snapdragon 8 Gen 2, 8 Gen 3, 8 Elite or 8 Elite Gen 5,
  Android 9+ (minSdk 28).

Models (downloaded on the first **Start**, then cached): Silero VAD,
TheWhisper Large V3 Turbo, LFM3-1.7B, NeuTTS nano multilingual.

## Run

```bash
# from the repo root
./scripts/setup.sh    # one-time; creates examples/*/secrets.json
$EDITOR examples/tutor_voice_assistant/secrets.json

cd examples/tutor_voice_assistant
flutter pub get
flutter run --release --dart-define-from-file=secrets.json -d <DEVICE_ID>
```

Allow the microphone, tap **Start**, and try "What is the next step?",
"Set a timer for 8 minutes", "How much butter for 6?" (90 g, computed by
the app), then "Tell me the history of pasta" and talk over it.
Headphones keep the agent from hearing itself in a loud kitchen.

`--dart-define=LLM=TheStageAI/LFM2.5-1.2B` uses another model,
`--dart-define=VOICE=paul` another voice.
