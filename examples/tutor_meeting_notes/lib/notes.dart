import 'dart:io';
import 'package:thestage_android_sdk/thestage_android_sdk.dart';

import 'wav.dart';

// The tutorial "Sales call recap for a CRM app", step by step.
// main.dart only draws the screen and calls run_meeting_notes.

class Turn {
  final String speaker;
  final double start;
  final double end;
  final String text;
  const Turn(this.speaker, this.start, this.end, this.text);
}

// Both prompts end with one generic line for the next-steps format.
const map_prompt = '''
You write the recap of a sales call. From this part of a transcript, write:
- 3 to 6 short bullet points: the customer's problem, numbers, budget, timeline and decisions
- next steps as "- [ ] Owner: task, deadline", only for things a speaker said "I'll" do; the owner is that speaker
Say what was decided and any numbers that were agreed. Keep numbers, amounts and dates exactly as said. Use only what the transcript says. No introduction.

Write every next step on its own line in exactly this form: "- [ ] " (dash, space, empty checkbox, space), then the owner's name, a colon, and the task. Example line:
- [ ] Dana: send the revised quote by Friday
Never put the owner inside the brackets. Add a deadline only if one was said.''';

const reduce_prompt = '''
Merge these partial recaps into one recap with exactly two sections:
## Summary
(at most 6 bullet points; say what was decided and any numbers that were agreed)
## Next steps
(one "- [ ] Owner: task" per line, no duplicates)
Keep every number and date and every owner as the recaps give them. Use only what the recaps say.

Write every next step on its own line in exactly this form: "- [ ] " (dash, space, empty checkbox, space), then the owner's name, a colon, and the task. Example line:
- [ ] Dana: send the revised quote by Friday
Never put the owner inside the brackets. Add a deadline only if one was said.''';

/// Setup: load every model the steps use. Call once.
Future<void> load_models({String llm = 'TheStageAI/gemma-4-E2B-it'}) async {
  // Step 2 models: diarizer, speaker embedder, VAD, ASR...
  await TheStageFlutterSDK.start_model(
    model_name: 'diar',
    engines_path: 'TheStageAI/Nemotron-3-Diarization',
  );
  await TheStageFlutterSDK.start_model(
    model_name: 'embed',
    engines_path: 'TheStageAI/speaker-id-v2',
  );
  await TheStageFlutterSDK.start_model(
    model_name: 'vad',
    engines_path: 'TheStageAI/silero-vad',
  );
  await TheStageFlutterSDK.start_model(
    model_name: 'asr',
    engines_path: 'TheStageAI/thewhisper-large-v3-turbo',
  );
  // ...wired into one "who said what" model
  await TheStageFlutterSDK.start_nemotron_multispeaker(
    model_name: 'meeting',
    diarization_model: 'diar',
    embedding_model: 'embed',
    vad_model: 'vad',
    asr_model: 'asr',
  );
  // Step 4 model: Gemma 4 E2B writes the summary (text only, no image)
  await TheStageFlutterSDK.start_model(
    model_name: 'llm',
    engines_path: llm,
    model_type: 'gemma4-vl',
  );
}

/// Steps 1 to 5. Returns the text of notes.md.
Future<String> run_meeting_notes(
  String audio_path,
  String out_path,
  void Function(String) log,
) async {
  // Step 1: audio the models accept
  final samples = read_wav_16k_mono(await File(audio_path).readAsBytes());
  log('audio: ${(samples.length / 16000).toStringAsFixed(1)} s');

  // Step 2: who said what
  final t_asr = DateTime.now();
  final rows = await TheStageFlutterSDK.infer(
    model_name: 'meeting',
    input_json: {'audio': samples},
  );
  // one row per turn ({'turn': {...}}), then the speakers and a profile
  final turns = [
    for (final t in rows.map((r) => r['turn']).whereType<Map>())
      Turn(
        '${t['identity'] ?? t['speaker']}',
        (t['start'] as num).toDouble(),
        (t['end'] as num).toDouble(),
        '${t['text'] ?? ''}'.trim(),
      ),
  ].where((t) => t.text.isNotEmpty).toList();
  log('turns: ${turns.length}, asr: ${_since(t_asr)} s');

  // Step 3: a transcript people can read
  final merged = <Turn>[];
  for (final t in turns) {
    final last = merged.isEmpty ? null : merged.last;
    if (last != null && last.speaker == t.speaker && t.start - last.end < 2.0) {
      merged.removeLast();
      merged.add(
        Turn(last.speaker, last.start, t.end, '${last.text} ${t.text}'),
      );
    } else {
      merged.add(t);
    }
  }
  final lines = [
    for (final t in merged)
      '[${clock(t.start)}] ${display(t.speaker)}: ${t.text}',
  ];

  // Step 4: summary and action items (map, then reduce)
  final t_llm = DateTime.now();
  final chunks = chunk_lines(lines, 6000);
  final partials = <String>[];
  for (final c in chunks) {
    partials.add(await llm(c, map_prompt));
  }
  final summary = await llm(partials.join('\n\n'), reduce_prompt);
  log('llm: ${_since(t_llm)} s, ${chunks.length} chunk(s)');
  final minutes = samples.length / 16000 / 60;
  final total = DateTime.now().difference(t_asr).inMilliseconds / 1000;
  log(
    'total: ${total.toStringAsFixed(1)} s, '
    '${(total / minutes).toStringAsFixed(1)} s per audio minute',
  );

  // Step 5: write notes.md
  final title = audio_path.split('/').last.replaceAll('.wav', '');
  final notes = '# $title\n\n${summary.trim()}\n\n'
      '## Transcript\n\n${lines.join('\n\n')}\n';
  await File(out_path).writeAsString(notes);
  log('wrote $out_path');
  return notes;
}

/// One model call, thinking off. Gemma 4 decodes greedily on Android,
/// so the same meeting gives the same notes.
Future<String> llm(String prompt, String system) async {
  final rows = await TheStageFlutterSDK.infer(
    model_name: 'llm',
    input_json: {
      'prompt': prompt,
      'system_prompt': system,
      'max_new_tokens': 400,
      'enable_thinking': false,
    },
  );
  return '${rows[0]['text']}'.trim();
}

/// SPEAKER_00 / speaker-0 -> "Speaker 1"; saved names stay as they are.
String display(String id) {
  final m = RegExp(r'^speaker[-_]?(\d+)$', caseSensitive: false).firstMatch(id);
  return m == null ? id : 'Speaker ${int.parse(m.group(1)!) + 1}';
}

/// 75.3 -> "01:15"
String clock(double s) {
  final m = s ~/ 60;
  final r = s.toInt() % 60;
  return '${m.toString().padLeft(2, '0')}:${r.toString().padLeft(2, '0')}';
}

/// Lines grouped into chunks of at most max_chars characters.
List<String> chunk_lines(List<String> lines, int max_chars) {
  final out = <String>[];
  var current = StringBuffer();
  for (final line in lines) {
    if (current.isNotEmpty && current.length + line.length + 1 > max_chars) {
      out.add(current.toString());
      current = StringBuffer();
    }
    if (current.isNotEmpty) current.write('\n');
    current.write(line);
  }
  if (current.isNotEmpty) out.add(current.toString());
  return out;
}

String _since(DateTime t) =>
    (DateTime.now().difference(t).inMilliseconds / 1000).toStringAsFixed(1);
