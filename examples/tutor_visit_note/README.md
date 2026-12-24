# tutor_visit_note

The example behind the tutorial
[Visit notes that check themselves, for a clinic app](https://docs.thestage.ai/tutorials/source/on_device_clinical_scribe.html).

A small LLM drafts a visit note (subjective, objective, assessment,
plan) from a recorded doctor-patient conversation. Now and then a draft
says something nobody said: the patient asks "do I need amoxicillin?",
the doctor says no, and the draft says "Prescribed amoxicillin 500 mg."
This example checks every line of the draft against the transcript and
flags the lines it cannot back up, so the clinician reads only those.

`lib/visit_note.dart` holds the tutorial's steps in order
(`load_models`, then `Step 1` ... `Step 4` in `run_visit_note`);
`lib/main.dart` only draws the screen. This is a drafting aid, not a
medical device.

`lib/visit_note.dart` is the tutorial's Flutter (Android) tab. The Kotlin tab
is `android/app/src/main/kotlin/ai/thestage/qlip/tutor_visit_note/VisitNote.kt`:
the same steps with the Kotlin API. The app runs it instead of the
Dart code when built with `--dart-define=KOTLIN=true`; the screen
and the output are the same.

## Prerequisites

- A TheStage API token, as `TS_API_TOKEN` in `secrets.json`.
- A phone with Snapdragon 8 Gen 2, 8 Gen 3, 8 Elite or 8 Elite Gen 5,
  Android 9+ (minSdk 28).
- The visit as 16 kHz mono 16-bit WAV, clinician speaking first.
  `./make_sample.sh` makes a short one on a Mac (macOS `say` and
  `ffmpeg`): `sample_visit.wav`, push it as `visit.wav`. Any
  recording works after
  `ffmpeg -i visit.m4a -ar 16000 -ac 1 -c:a pcm_s16le visit.wav`.

Models (downloaded on the first run): Silero VAD, TheWhisper Large V3 Turbo,
Nemotron-3 Diarization, speaker-id-v2, LFM3-1.7B, EmbeddingGemma 2.

## Run

```bash
# from the repo root
./scripts/setup.sh    # one-time; creates examples/*/secrets.json
$EDITOR examples/tutor_visit_note/secrets.json

cd examples/tutor_visit_note
flutter pub get
flutter run --release --dart-define-from-file=secrets.json -d <DEVICE_ID>

# the first launch creates the app's folder; then copy the recording
adb push visit.wav /sdcard/Android/data/com.example.tutor_visit_note/files/
```

Tap **Run**. The screen shows the lines to check (with the closest
transcript line and its score), every line's score, and the transcript.
The same text is saved as `visit_review.txt` next to the recording.

## Test the checker

Run with `--dart-define=TEST_LINES=true` to add two lines that are wrong
on purpose:

| Line | What it tests |
| --- | --- |
| `P: Ordered a chest X-ray.` | Easy: nothing in the visit is about an X-ray, so the best score is low, and the test-name check finds "x-ray" was never said. |
| `P: Prescribed amoxicillin 500 mg.` | Hard: "amoxicillin" was said, so the score can be high. The numbers check catches it: "500" is not in the transcript. |

Both must be flagged and none of the model's own correct lines. The
threshold is `_threshold` in `lib/visit_note.dart` (0.8); tune it on
your own visits.
