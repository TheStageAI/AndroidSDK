# tutor_read_aloud

The example behind the tutorial
[Listen mode for a news app](https://docs.thestage.ai/tutorials/source/on_device_read_aloud.html).
Listen mode for a news article (a short local story about a
lighthouse). The article becomes a spoken script: title and author, the
body, and the attached links named at the end (the caption, date and
read time are left out). Each sentence is then prepared for the ear in
two passes:

1. A small on-device LLM (LFM3-1.7B, thinking off, greedy) expands
   abbreviations ("Dr.", "Jan.", "Sat–Sun") and replaces web addresses
   with a short mention, leaving every number as written. A check falls
   back to the sentence as written when the answer is empty, chatty, far
   off in length, or has a number the sentence does not have.
2. Plain code (`android/.../Numbers.kt`, ICU's English spell-out
   rules) reads every number, year, date, time, price, percentage, unit
   and phone number the way a newsreader says it, so the same digits are
   always read the same way.

A neural voice (NeuTTS nano multilingual) reads the result one sentence
at a time, with the sentence highlighted in the article and what is
said shown below it. The next sentence is prepared and synthesized while
the current one plays, so there is no silence between sentences.
**Stop** stops at once.

`lib/article.dart` is the article and the spoken script (Step 2),
`lib/main.dart` the rest of the tutorial's steps; `MainActivity.kt`
gives the Flutter UI the number rules over a platform channel.

## Prerequisites

- A TheStage API token, as `TS_API_TOKEN` in `secrets.json`.
- A phone with Snapdragon 8 Gen 2, 8 Gen 3, 8 Elite or 8 Elite Gen 5,
  Android 9+ (minSdk 28).

Models (downloaded on the first **Listen**, then cached): NeuTTS nano
multilingual, LFM3-1.7B.

## Run

```bash
# from the repo root
./scripts/setup.sh    # one-time; creates examples/*/secrets.json
$EDITOR examples/tutor_read_aloud/secrets.json

cd examples/tutor_read_aloud
flutter pub get
flutter run --release --dart-define-from-file=secrets.json -d <DEVICE_ID>
```

`--dart-define=PREP=0` reads the text as written (no LLM, no number
rules), to hear the difference; `--dart-define=NUMBERS=0` uses the LLM
without the number rules. `--dart-define=VOICE=paul` picks another
voice.
