# tutor_meeting_notes

The example behind the tutorial
[Sales call recap for a CRM app](https://docs.thestage.ai/tutorials/source/on_device_meeting_notes.html).
A recording of a customer meeting goes in; a recap comes out that a
sales rep saves on the deal: a summary (problem, numbers, budget,
timeline), next steps with owners, and the transcript with who said
what.

`lib/notes.dart` holds the tutorial's steps in order (`load_models`,
then `Step 1` ... `Step 5` in `run_meeting_notes`); `lib/main.dart` only
draws the screen.

`lib/notes.dart` is the tutorial's Flutter (Android) tab. The Kotlin tab
is `android/app/src/main/kotlin/ai/thestage/qlip/tutor_meeting_notes/MeetingNotes.kt`:
the same steps with the Kotlin API. The app runs it instead of the
Dart code when built with `--dart-define=KOTLIN=true`; the screen
and the output are the same.

## Prerequisites

- A TheStage API token, as `TS_API_TOKEN` in `secrets.json`.
- A phone with Snapdragon 8 Gen 2, 8 Gen 3, 8 Elite or 8 Elite Gen 5,
  Android 9+ (minSdk 28).
- A meeting recording as 16 kHz mono 16-bit WAV. `./make_sample.sh`
  makes a short one on a Mac (macOS `say` and `ffmpeg`):
  `sample_meeting.wav`, push it as `meeting.wav`. Or convert your own:

  ```bash
  ffmpeg -i bluefern-intro.m4a -ar 16000 -ac 1 -c:a pcm_s16le meeting.wav
  ```

Models (downloaded on the first run): Silero VAD, TheWhisper Large V3 Turbo,
Nemotron-3 Diarization, speaker-id-v2, Gemma 4 E2B.

## Run

```bash
# from the repo root
./scripts/setup.sh    # one-time; creates examples/*/secrets.json
$EDITOR examples/tutor_meeting_notes/secrets.json

cd examples/tutor_meeting_notes
flutter pub get
flutter run --release --dart-define-from-file=secrets.json -d <DEVICE_ID>

# the first launch creates the app's folder; then copy the recording
adb push meeting.wav /sdcard/Android/data/com.example.tutor_meeting_notes/files/
```

Tap **Run**. The first run loads the models (progress on screen), then
prints the audio length, turns and timings and shows the notes. They are
also saved next to the recording as `meeting_notes.md`:

```bash
adb pull /sdcard/Android/data/com.example.tutor_meeting_notes/files/meeting_notes.md
```

`--dart-define=AUDIO=/path/on/phone.wav` reads another file.
