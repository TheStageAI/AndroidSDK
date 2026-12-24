import 'dart:io';

import 'package:thestage_android_sdk/thestage_android_sdk.dart';

import 'wav.dart';

// The tutorial "Visit notes that check themselves, for a clinic app",
// step by step.
// main.dart only draws the screen and calls run_visit_note.

/// TEST_LINES=1 adds two lines that are wrong on purpose (Step 3 test).
const _test_lines = bool.fromEnvironment('TEST_LINES');
// EmbeddingGemma 2 scores every line of a short visit high: on the sample
// visit the note's correct lines score 0.87 to 0.89 and the X-ray line
// 0.74. Start at 0.8 and tune it on your own visits.
const _threshold = 0.8;

const note_prompt = '''
Write a clinical visit note from the transcript.
Use exactly four sections, each line starting with its letter:
S: what the patient reports. O: what was measured or observed.
A: the clinician's assessment. P: the plan the clinician stated.
One short fact per line. Use only what is said in the transcript.
If a section has nothing, write "S: not discussed".
Write the note once, with all four sections S, O, A and P, each at
least one line.''';

/// Setup: load every model the steps use. Call once.
Future<void> load_models({String llm = 'TheStageAI/LFM3-1.7B'}) async {
  // Step 1 models: who said what (diarizer + speaker embedder + VAD + ASR)
  await TheStageFlutterSDK.start_model(
    model_name: 'diar',
    engines_path: 'TheStageAI/Nemotron-3-Diarization',
  );
  await TheStageFlutterSDK.start_model(
    model_name: 'voice',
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
  await TheStageFlutterSDK.start_nemotron_multispeaker(
    model_name: 'visit',
    diarization_model: 'diar',
    embedding_model: 'voice',
    vad_model: 'vad',
    asr_model: 'asr',
  );
  // Step 2 model: the LLM that drafts the note
  // use_mtp: false loads LFM3 without its speculative drafter
  await TheStageFlutterSDK.start_model(
    model_name: 'llm',
    engines_path: llm,
    config: {'use_mtp': false},
  );
  // Step 3 model: the text embedder that checks the draft
  await TheStageFlutterSDK.start_model(
    model_name: 'embed',
    model_type: 'embedding-gemma',
    engines_path: 'TheStageAI/embeddinggemma-2',
  );
}

/// Steps 1 to 4. Returns the review text (also written to out_path).
Future<String> run_visit_note(
  String audio_path,
  String out_path,
  void Function(String) log,
) async {
  // Step 1: a transcript with who said what
  final samples = read_wav_16k_mono(await File(audio_path).readAsBytes());
  final t_asr = DateTime.now();
  final rows = await TheStageFlutterSDK.infer(
    model_name: 'visit',
    input_json: {'audio': samples},
  );
  // one row per turn ({'turn': {...}}), then the speakers and a profile
  final turns = [
    for (final t in rows.map((r) => r['turn']).whereType<Map>())
      if ('${t['text'] ?? ''}'.trim().isNotEmpty) t,
  ];
  // The clinician speaks first, so the first speaker is the clinician
  final first = turns.isEmpty ? null : '${turns.first['speaker']}';
  final lines = [
    for (final t in turns)
      '[${clock((t['start'] as num).toDouble())}] '
          '${'${t['speaker']}' == first ? 'Clinician' : 'Patient'}: '
          '${'${t['text']}'.trim()}',
  ];
  log('transcript: ${lines.length} lines, asr ${_since(t_asr)} s');

  // Step 2: draft the note
  final t_llm = DateTime.now();
  final draft_rows = await TheStageFlutterSDK.infer(
    model_name: 'llm',
    input_json: {
      // The instructions go in the user turn, before the transcript: with
      // them as the system prompt LFM3 relabels the transcript lines
      // with S/O/A/P instead of writing a note.
      'prompt': '$note_prompt\n\nTranscript:\n${lines.join('\n')}',
      'max_new_tokens': 400,
      // greedy: the same visit gives the same note
      'temperature': 0,
      'enable_thinking': false,
    },
  );
  final draft = strip_thinking('${draft_rows[0]['text']}');
  log(
    'draft: ${_since(t_llm)} s for '
    '${(samples.length / 16000).toStringAsFixed(0)} s of visit',
  );
  final note = [
    ...note_lines(draft),
    if (_test_lines) ...[
      // Wrong on purpose: an easy case and a hard case (see the tutorial)
      'P: Ordered a chest X-ray.',
      'P: Prescribed amoxicillin 500 mg.',
    ],
  ];

  // Step 3: flag lines the conversation doesn't support
  final said = [for (final l in lines) await vec(l, 'document')];
  final checks = <Check>[];
  for (final line in note) {
    final q = await vec(line, 'query');
    var best = -1.0;
    var source = '';
    for (var i = 0; i < said.length; i++) {
      final s = dot(q, said[i]);
      if (s > best) {
        best = s;
        source = lines[i];
      }
    }
    final numbers_ok = numbers_appear(line, lines);
    final missing = terms_missing(line, lines);
    checks.add(
      Check(
        line,
        best,
        source,
        numbers_ok,
        missing,
        best < _threshold || !numbers_ok || missing.isNotEmpty,
      ),
    );
  }

  // Step 4: review, flagged lines first
  final flagged = checks.where((c) => c.flagged).toList();
  final out = StringBuffer()
    ..writeln('${flagged.length} line(s) to check:')
    ..writeln();
  for (final c in flagged) {
    final why = !c.numbers_ok
        ? 'a number nobody said'
        : c.missing.isNotEmpty
            ? 'never said: ${c.missing.join(', ')}'
            : 'no close line';
    out
      ..writeln('! ${c.line}')
      ..writeln('    $why; best ${c.best.toStringAsFixed(2)}: ${c.source}');
  }
  out
    ..writeln()
    ..writeln('All lines (best score):');
  for (final c in checks) {
    out.writeln(
      '${c.flagged ? '!' : ' '} ${c.best.toStringAsFixed(2)}  ${c.line}',
    );
  }
  out
    ..writeln()
    ..writeln('Transcript:')
    ..writeln(lines.join('\n'));
  await File(out_path).writeAsString(out.toString());
  log('wrote $out_path');
  return out.toString();
}

/// One line per fact, and one note: a small model sometimes starts the
/// note over (an "S:" line after the "P:" lines). Keep the first copy.
List<String> note_lines(String draft) {
  const order = 'SOAP';
  final out = <String>[];
  var last = -1;
  for (final raw in draft.split('\n')) {
    final l = raw.trim();
    if (l.isEmpty) continue;
    final i = l.length > 1 && l[1] == ':' ? order.indexOf(l[0]) : -1;
    if (i >= 0 && i < last) break;
    if (i >= 0) last = i;
    if (!out.contains(l)) out.add(l);
  }
  return out;
}

class Check {
  final String line;
  final double best;
  final String source;
  final bool numbers_ok;
  final List<String> missing;
  final bool flagged;
  const Check(
    this.line,
    this.best,
    this.source,
    this.numbers_ok,
    this.missing,
    this.flagged,
  );
}

Future<List<double>> vec(String text, String task) async {
  final rows = await TheStageFlutterSDK.infer(
    model_name: 'embed',
    input_json: {'text': text, 'task': task},
  );
  return (rows[0]['embedding'] as List).cast<double>();
}

/// Vectors are unit length: the dot product is the cosine similarity.
double dot(List<double> a, List<double> b) {
  var s = 0.0;
  for (var i = 0; i < a.length; i++) {
    s += a[i] * b[i];
  }
  return s;
}

/// Every number in the line must appear in the transcript: embeddings
/// see "250 mg" and "500 mg" as close.
bool numbers_appear(String line, List<String> transcript) {
  final all = transcript.join(' ');
  for (final m in RegExp(r'\d+([.,]\d+)?').allMatches(line)) {
    if (!all.contains(m.group(0)!)) return false;
  }
  return true;
}

/// Every drug or test the line names must appear in the transcript.
/// Generic lists (drug-name endings and common tests), not tuned to any
/// visit: embeddings see "amoxicillin" and "azithromycin" as close.
List<String> terms_missing(String line, List<String> transcript) {
  const endings = [
    'pril', 'olol', 'sartan', 'statin', 'mab', 'cillin', 'mycin', //
    'oxacin', 'azole', 'prazole', 'tidine', 'dipine', 'formin', 'gliptin',
    'lukast', 'terol', 'sone', 'olone', 'cycline', 'vir', 'parin', 'xaban',
    'semide', 'thiazide', 'zepam', 'zolam', 'oxetine', 'profen', 'fenac',
    'coxib', 'caine', 'setron',
  ];
  const tests = [
    'a1c', 'ekg', 'ecg', 'echocardiogram', 'mri', 'ct scan', 'x-ray', //
    'ultrasound', 'biopsy', 'cbc', 'lipid panel', 'colonoscopy',
    'mammogram', 'urinalysis', 'stress test', 'tsh', 'psa', 'troponin',
    'blood work',
  ];
  final drug = RegExp(
    '\\b[a-z]{3,}(${endings.join('|')})\\b',
    caseSensitive: false,
  );
  final all = transcript.join(' ').toLowerCase();
  final low = line.toLowerCase();
  final named = {
    for (final m in drug.allMatches(line)) m.group(0)!.toLowerCase(),
    for (final t in tests)
      if (low.contains(t)) t,
  };
  // "x-ray" said as "xray" or "x ray" still counts
  final squashed = all.replaceAll('-', '').replaceAll(' ', '');
  bool said(String t) =>
      all.contains(t) || squashed.contains(t.replaceAll('-', ''));
  return named.where((t) => !said(t)).toList()..sort();
}

String clock(double s) {
  final m = s ~/ 60;
  final r = s.toInt() % 60;
  return '${m.toString().padLeft(2, '0')}:${r.toString().padLeft(2, '0')}';
}

String _since(DateTime t) =>
    (DateTime.now().difference(t).inMilliseconds / 1000).toStringAsFixed(1);

/// LFM3 can write a stray `</think>` or an unclosed `<think>` even with
/// thinking off: keep the text after the last `</think>`, and drop an
/// unclosed `<think>` to the end.
String strip_thinking(String text) {
  var t = text;
  final close = t.lastIndexOf('</think>');
  if (close >= 0) t = t.substring(close + '</think>'.length);
  final open = t.indexOf('<think>');
  if (open >= 0) t = t.substring(0, open);
  return t.trim();
}
