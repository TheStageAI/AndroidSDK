# Logging & Diagnostics

The SDK keeps a lightweight, consumer-safe diagnostics surface so a
host app can watch the SDK's lifecycle during development and pull a
support blob from a release build. Every surface below carries the
same invariant: **no user content is ever logged** — no prompts, no
transcripts, no captions, no tokens — and absolute filesystem paths
are sanitized down to their last two components before they leave the
SDK.

## What gets logged

Lifecycle events worth seeing in a shipped build: model load / unload,
HuggingFace download, cache hits, recovery, coarse timings, thermal
transitions, and recorded error causes. Fine-grained per-step traces
and micro-timings sit below the shipped floor (see
[Log levels](#log-levels)) and are compiled out of production builds.

## Kotlin surface (`TheStageAI`)

The singleton owns a bounded in-memory **log ring** (up to 128 recent
lines, oldest dropped) plus a per-session file sink. Three entry points:

```kotlin
import ai.thestage.qlip.TheStageAI

// 1) Snapshot the recent ring (e.g. to attach to a support ticket).
val lines: List<String> = TheStageAI.recent_logs()

// 2) Attach a live listener — every new line is forwarded here in
//    addition to the ring, the session file, and logcat. Pass null
//    to detach. Lines are already path-sanitized and user-content
//    free.
TheStageAI.set_log_listener { line ->
    // append to your own console / on-screen log
}

// 3) Push your own diagnostic line into the ring (path-sanitized).
TheStageAI.record_log("app: user tapped Generate")
```

Each ring entry is prefixed with a wall-clock `[HH:MM:SS.mmm]`
timestamp so it stays meaningful hours later in a pasted support chat.

### Recording error causes

On a non-debuggable (release) build there is no `adb logcat` to read,
so record the cause of a caught failure and surface it to support:

```kotlin
try {
    TheStageAI.infer(model_name = "llm", input_json = ...)
} catch (e: Throwable) {
    TheStageAI.record_error(e.message, code = TheStageAI.SDK_ERROR_LLM_GENERATE_FAILED)
}

// Later, from a diagnostics screen:
val cause = TheStageAI.last_error        // path-sanitized message, or null
val code  = TheStageAI.last_error_code   // symbolic category, or null
```

`record_error` pushes an `[error]` entry into the ring and stores the
most recent message + code. Branch your UI on the symbolic code rather
than parsing the message text, which may evolve across SDK versions.
Known codes: `SDK_ERROR_INPUT_TOO_LONG`, `SDK_ERROR_SENTENCE_TOO_LONG`,
`SDK_ERROR_LLM_GENERATE_FAILED`, `SDK_ERROR_LLM_LOAD_FAILED`,
`SDK_ERROR_MODEL_UNAVAILABLE`, `SDK_ERROR_INSUFFICIENT_STORAGE`,
`SDK_ERROR_NPU_SESSION_LOST`.

`INSUFFICIENT_STORAGE` is raised **before** any bytes are written, and
is worth handling distinctly: it is the one load failure the user can
actually fix, by freeing space. The message names what was required
and what was free.

To catch it: Kotlin `EngineArchiveError.InsufficientStorage`
(`ai.thestage.qlip.delivery`; carries `need_bytes` / `free_bytes`);
Flutter a `PlatformException` with code `'INSUFFICIENT_STORAGE'`.
Removing a model that holds its files throws
`ModelManagerError.ModelInUse` in Kotlin and `ModelInUseException`
(code `'MODEL_IN_USE'`) in Flutter; a start or download during a
removal throws `ModelManagerError.StorageBusy` /
`StorageBusyException` (code `'STORAGE_BUSY'`). Both Flutter types are
`PlatformException`s.
See [model_management.md](./model_management.md#handling-storage-and-in-use-errors).

### A lost NPU session

Every NPU model of an app runs on one NPU session, and the system can
end that session under it (an NPU restart, for example). The SDK
recovers by itself, in the same process: a call that was running is
retried once on a new session, and an LLM, VLM or TTS stream resumes
where it stopped, so the app usually sees only a slower call. Nothing
has to be stopped or restarted.

The app hears of a loss only when that retry fails too:

| Where | What |
|---|---|
| Kotlin call | `NpuSessionLostException` (`recoverable`, `generation`) |
| Flutter call | `NpuSessionLostException` (code `'NPU_SESSION_LOST'`) |
| Flutter stream | a `final` chunk with `error_code: 'NPU_SESSION_LOST'`, `recoverable` and `generation`; `NpuSessionLostException.from_chunk(chunk)` reads it |

`recoverable` true: the NPU models open again at their next call, so
the app may retry. False: losses keep coming (more than 3 a minute) or
the device has no NPU session left for the app; the NPU models work
again after the app restarts.

Each loss, and the new session after it, is also an event, for a
status line or your own logs: Kotlin
`TheStageAI.add_npu_session_listener { ev -> }` (`NpuSessionEvent`,
kinds `LOST` and `RECOVERED`), Flutter
`TheStageFlutterSDK.npu_session_events`. `TheStageAI.npu_session_state()`
(Flutter `TheStageFlutterSDK.npu_session_state()`) reports how many
sessions were lost so far.

To test your app's handling, call
`TheStageAI.end_npu_session_for_test(retry = false)` (Flutter
`TheStageFlutterSDK.debug_end_npu_session(retry: false)`, debuggable
builds only) while a call runs: the call then fails with
`NpuSessionLostException`, and the next call works again.

## Session log file

The ring is also mirrored to a plaintext file so a session's lifecycle
trail survives after the app is closed and can be pulled for support:

```
<app filesDir>/thestage_logs/session-<yyyyMMdd-HHmmss>.log
```

The SDK keeps only the **5 most recent** session files (older ones are
pruned on the next session). The file holds exactly the same
path-sanitized, user-content-free lines the ring holds.

## Flutter surface

The plugin exposes the SDK's diagnostics ring on a `logs`
EventChannel (`thestage_android_sdk/logs`). On subscribe it replays the
current ring so a late subscriber still sees the session's history, then
streams new lines live.

`TheStageFlutterSDK.initialize` wires this up automatically via
`ensureDeveloperLogs()`, which `debugPrint`s each line so SDK lifecycle
shows up in the `flutter run` console (otherwise it lives only in
`adb logcat`). It is a **no-op in release builds** and idempotent:

```dart
import 'package:thestage_android_sdk/thestage_android_sdk.dart';

// Called for you by initialize(); call it earlier if you want the
// pre-initialize lines too.
TheStageFlutterSDK.ensureDeveloperLogs();

await TheStageFlutterSDK.initialize(api_token: 'your-api-token');
```

To render the stream in your own UI (rather than the debug console),
listen to the channel directly:

```dart
import 'package:flutter/services.dart';

const _logs = EventChannel('thestage_android_sdk/logs');

_logs.receiveBroadcastStream().listen((line) {
  // append `line as String` to an on-screen log view
});
```

## Log levels

Internal logcat output is gated behind a compile-time floor
(`VERBOSE < DEBUG < INFO < WARN`). Production AARs ship at **INFO**:
lifecycle events are visible in `adb logcat`, while dev probes and
per-step traces are stripped from the bytecode entirely — a shipped
build has nothing for a consumer to reflectively re-enable. Real errors
are always emitted. The diagnostics ring / session file / `logs`
channel described above are populated **regardless of the logcat floor**,
so support dumps stay useful even on a quiet release build.

## Agent checklist

- Use `recent_logs()` / the session file / `record_error` for support;
  never ask a user for their API token.
- Every logged line is path-sanitized and free of user content — do not
  route prompts, transcripts, or captions into these sinks from app code.
- Flutter: rely on `ensureDeveloperLogs()` in debug; subscribe to the
  `thestage_android_sdk/logs` channel to render logs in your own UI.
- The `logs` stream and session file are diagnostics only.
