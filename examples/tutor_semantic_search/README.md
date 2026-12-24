# tutor_semantic_search

The example behind the tutorial
[Search by meaning in a notes app](https://docs.thestage.ai/tutorials/source/on_device_semantic_search.html).
Thirteen sample notes are embedded once with EmbeddingGemma 2 and
stored in SQLite, each vector next to its note. A query finds the
closest notes even when no word matches: "wifi password for the cabin"
finds "Lake house: Router key is on the fridge, network BlueFern". Exact
words, such as the invoice number INV-2291, are found by SQLite's
full-text search (FTS5) and listed first.

- `lib/search.dart`: the tutorial's steps in Dart (`Step 1` ... `Step 4`)
- `android/app/src/main/kotlin/.../SemanticSearch.kt`: the same steps
  in Kotlin
- `lib/db.dart`: the notes database (vectors as BLOBs, FTS5);
  `lib/notes.dart`: the sample notes; `lib/main.dart`: the screen

## Prerequisites

- A TheStage API token, as `TS_API_TOKEN` in `secrets.json`.
- A phone with Snapdragon 8 Gen 2, 8 Gen 3, 8 Elite or 8 Elite Gen 5,
  Android 9+ (minSdk 28).

Model (downloaded on the first launch, about 300 MB): EmbeddingGemma 2.

## Run

```bash
# from the repo root
./scripts/setup.sh    # one-time; creates examples/*/secrets.json
$EDITOR examples/tutor_semantic_search/secrets.json

cd examples/tutor_semantic_search
flutter pub get
flutter run --release --dart-define-from-file=secrets.json -d <DEVICE_ID>
```

Tap a suggested query or type your own. On later launches only new or
changed notes are embedded (Step 4); the refresh button re-indexes all.

The Kotlin version of the steps runs when you start the installed app
with an extra; `autorun` runs the suggested queries and prints the
results to `adb logcat`:

```bash
adb shell am start -n com.example.tutor_semantic_search/ai.thestage.qlip.tutor_semantic_search.MainActivity \
    --ez kotlin true --ez autorun true
```
