# tutor_support_assistant

The example behind the tutorial
[Build a support assistant for a delivery app](https://docs.thestage.ai/tutorials/source/on_device_support_assistant.html).
LFM3-1.7B runs on the phone and answers a customer of a food delivery
app from their own orders, read through a small backend gateway, and
from help articles searched on the phone with EmbeddingGemma 2. When an
item was missing, it drafts a refund request; nothing is sent until the
user taps **Request refund**.

- `lib/assistant.dart`: the tutorial's steps in Dart (`Step 1` ... `Step 6`)
- `android/app/src/main/kotlin/.../SupportAssistant.kt`: the same steps
  in Kotlin, with the tools run by the SDK; `Attestation.kt`: Play
  Integrity (Step 2)
- `lib/help.dart`: the help articles; `lib/main.dart`: the chat screen
- `server/gateway.py`: the reference gateway (Step 7)

## Prerequisites

- A TheStage API token, as `TS_API_TOKEN` in `secrets.json`.
- A phone with Snapdragon 8 Gen 2, 8 Gen 3, 8 Elite or 8 Elite Gen 5,
  Android 9+ (minSdk 28), connected with `adb`.
- Python 3.10+ on your computer for the gateway (standard library only).

Models (downloaded on the first launch, about 1.5 GB): LFM3-1.7B,
EmbeddingGemma 2.

## Run

```bash
# 1. the gateway on your computer (dev mode: fake attestation and sign-in)
python3 examples/tutor_support_assistant/server/gateway.py

# 2. let the phone reach it as 127.0.0.1:8787
adb reverse tcp:8787 tcp:8787

# 3. the app
./scripts/setup.sh    # one-time; creates examples/*/secrets.json
$EDITOR examples/tutor_support_assistant/secrets.json
cd examples/tutor_support_assistant
flutter pub get
flutter run --release --dart-define-from-file=secrets.json -d <DEVICE_ID>
```

Try "where is my pizza?", "the lemonade from yesterday was missing",
"how long do refunds take?" and "show me order B-2001" (another user's
order: the gateway returns 404).

Add `"USER_SESSION": "dev-ben"` to `secrets.json` to sign in as the
other user, or `"GATEWAY_URL"` for another gateway.

The Kotlin version of the steps runs when you start the installed app
with an extra; `autorun` asks the tutorial's test questions and prints
the conversation to `adb logcat`:

```bash
adb shell am start -n com.example.tutor_support_assistant/ai.thestage.qlip.tutor_support_assistant.MainActivity \
    --ez kotlin true --ez autorun true
```

The manifest allows plain `http` (`usesCleartextTraffic`) only because
the dev gateway has no TLS. Remove it, set your Cloud project number in
`Attestation.kt`, and replace the gateway's `verify_attestation` and
`verify_sign_in` with Play Integrity and your own sign-in, before real
use (tutorial Step 7).
