import 'dart:typed_data';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:thestage_android_sdk/thestage_android_sdk.dart';

import 'article.dart';

// ---------------------------------------------------------------------------
// Listen mode: the example behind the tutorial "Listen mode for a news
// app". The article becomes a spoken script (title and author, the body,
// the links named at the end). Each sentence is prepared for the ear in
// two passes: a small on-device LLM expands abbreviations and replaces
// web addresses with a short mention (Step 3), then plain code reads every
// number, date, time, price, unit and phone number (Step 4, Numbers.kt).
// A neural voice reads it one sentence at a time with the sentence
// highlighted; the next sentence is made while this one plays, and Stop
// stops at once.
//
// Token: injected at build time via
//   flutter run --dart-define-from-file=secrets.json
//   --dart-define=PREP=0      read the text as written (no LLM, no rules)
//   --dart-define=NUMBERS=0   the LLM without the number rules
// ---------------------------------------------------------------------------
const _api_token = String.fromEnvironment('TS_API_TOKEN');
const _voice = String.fromEnvironment('VOICE', defaultValue: 'dave');
const _language = String.fromEnvironment('LANGUAGE', defaultValue: 'english');
const _llm = String.fromEnvironment(
  'LLM',
  defaultValue: 'TheStageAI/LFM3-1.7B',
);
const _prep = String.fromEnvironment('PREP') != '0';
const _numbers = _prep && String.fromEnvironment('NUMBERS') != '0';

// The number rules, in Kotlin (MainActivity.kt + Numbers.kt)
const _rules = MethodChannel('tutor_read_aloud/numbers');

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(
    MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'Listen mode',
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: Colors.indigo),
        useMaterial3: true,
      ),
      home: const ReadAloudScreen(),
    ),
  );
}

// ---------------------------------------------------------------------------
// Step 3: expand abbreviations and name links with a small LLM
// ---------------------------------------------------------------------------

const for_speech =
    'You prepare news text to be read aloud by a text-to-speech voice.\n'
    "Rewrite the user's sentence so that it sounds natural when spoken by "
    'a newsreader:\n'
    '- Expand abbreviations and short forms of words: titles, months, days '
    'of the week, and words such as "approx." or "incl.".\n'
    '- Replace web addresses, email addresses and long reference codes '
    "with a short mention of what they are, for example \"on the city's "
    'website".\n'
    '- Replace symbols that are not part of a number with words, for '
    'example "&" with "and".\n'
    '- Leave every digit, number, date, time, price, percentage, unit and '
    'phone number exactly as written. A later step reads them.\n'
    'Keep every fact, name and the meaning. Do not add, summarize, explain '
    'or answer anything. Reply with the rewritten sentence only.';

// Thinking is off, but LFM3 can still write some (a stray </think> or
// an unclosed <think>): never read it.
String strip_thinking(String s) {
  var t = s;
  final end = t.lastIndexOf('</think>');
  if (end >= 0) t = t.substring(end + '</think>'.length);
  final start = t.indexOf('<think>');
  if (start >= 0) t = t.substring(0, start);
  return t.trim();
}

// "cost €1,284,500, about 18%" -> ["1,284,500", "18"]
List<String> numbers_in(String text) => [
      for (final m in RegExp(r'\d(?:[\d,.]*\d)?').allMatches(text)) m.group(0)!,
    ];

// Never read something the article does not say: an empty or chatty
// answer, one far off in length, or one with a number that is not in the
// sentence (the LLM was told to leave numbers as written) falls back to
// the sentence as written.
String checked(String shown, String out) {
  final r = out.length / (shown.isEmpty ? 1 : shown.length);
  final lower = out.toLowerCase();
  final chatty = lower.startsWith('here') || lower.startsWith('sure');
  final known = numbers_in(shown).toSet();
  final new_number = numbers_in(out).any((n) => !known.contains(n));
  final bad = out.isEmpty || chatty || r > 3.0 || r < 0.4 || new_number;
  return bad ? shown : out;
}

Future<String> spoken(Piece piece) async {
  if (!piece.prepare || !_prep) return piece.shown;
  final rows = await TheStageFlutterSDK.infer(
    model_name: 'llm',
    input_json: {
      'prompt': piece.shown,
      'system_prompt': for_speech,
      'max_new_tokens': 160,
      // greedy, no reasoning
      'temperature': 0,
      'enable_thinking': false,
    },
  );
  final out = strip_thinking(
    (rows[0]['final_text'] ?? rows[0]['text'] ?? '') as String,
  );
  final kept = checked(piece.shown, out);
  // Step 4: numbers, read by plain code
  if (!_numbers) return kept;
  return (await _rules.invokeMethod<String>('say', {'text': kept}))!;
}

class ReadAloudScreen extends StatefulWidget {
  const ReadAloudScreen({super.key});

  @override
  State<ReadAloudScreen> createState() => _ReadAloudScreenState();
}

class _ReadAloudScreenState extends State<ReadAloudScreen> {
  final article = sample;
  final player = TSAudioPlayer(sampleRate: 24000);
  late final pieces = script(article);
  bool _loaded = false;
  bool _loading = false;
  var reading = false;
  String? _error;
  String? current;
  String? saying;
  double? first_audio_s;

  // Setup + Step 1: load a voice (and the LLM of Step 3), once
  Future<void> _load() async {
    await TheStageFlutterSDK.initialize(api_token: _api_token);
    await TheStageFlutterSDK.start_model(
      model_name: 'tts',
      engines_path: 'TheStageAI/neutts-nano-multilingual',
      config: {'voice_id': _voice, 'language': _language},
    );
    if (_prep) {
      await TheStageFlutterSDK.start_model(
        model_name: 'llm',
        engines_path: _llm,
        // plain greedy decoding: the same speech for the same sentence
        config: {'use_mtp': false},
      );
    }
    await player.start();
    _loaded = true;
  }

  // Step 4: speak and highlight, without gaps
  Future<void> read() async {
    reading = true;
    final start = DateTime.now();
    for (final piece in pieces) {
      if (!reading) return;
      // prepared and made while the previous piece is still playing
      final say = await spoken(piece);
      final rows = await TheStageFlutterSDK.infer(
        model_name: 'tts',
        input_json: {'text': say},
      );
      final clip = Float32List.fromList(
        (rows[0]['audio'] as List).cast<double>(),
      );
      // wait for the previous piece to finish, then highlight this one
      // as its audio starts
      await player.drain();
      if (!reading) return;
      if (piece == pieces.first) {
        final s = DateTime.now().difference(start).inMilliseconds / 1000;
        debugPrint('first_audio_s=$s');
        setState(() => first_audio_s = s);
      }
      debugPrint('says: $say');
      setState(() {
        current = piece.shown;
        saying = say;
      });
      player.enqueue(clip);
    }
    await player.drain();
    if (!reading) return;
    setState(() {
      current = null;
      saying = null;
      reading = false;
    });
  }

  // Step 5: stop now, not at the end of the sentence
  Future<void> stop() async {
    reading = false;
    await player.stop();
    await player.start();
    setState(() {
      current = null;
      saying = null;
    });
  }

  Future<void> _listen() async {
    if (reading) return stop();
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      if (!_loaded) await _load();
    } catch (e) {
      setState(() => _error = '$e');
      return;
    } finally {
      setState(() => _loading = false);
    }
    read();
  }

  @override
  Widget build(BuildContext context) {
    final style = Theme.of(context).textTheme.titleMedium!;
    final mark = TextStyle(backgroundColor: Colors.yellow.shade200);
    // the article as on screen; the piece being read is highlighted
    Widget text(String t, TextStyle s) {
      final c = current;
      final at = c == null ? -1 : t.indexOf(c);
      if (at < 0) return Text(t, style: s);
      return Text.rich(
        TextSpan(
          style: s,
          children: [
            TextSpan(text: t.substring(0, at)),
            TextSpan(text: c, style: mark),
            TextSpan(text: t.substring(at + c!.length)),
          ],
        ),
      );
    }

    return Scaffold(
      appBar: AppBar(title: const Text('Local')),
      body: SafeArea(
        child: Column(
          children: [
            Expanded(
              child: ListView(
                padding: const EdgeInsets.all(16),
                children: [
                  text(
                    '${article.title}.',
                    Theme.of(context).textTheme.headlineSmall!,
                  ),
                  const SizedBox(height: 4),
                  text(article.byline, const TextStyle(color: Colors.grey)),
                  const SizedBox(height: 4),
                  Text(
                    article.caption,
                    style: const TextStyle(
                      color: Colors.grey,
                      fontStyle: FontStyle.italic,
                    ),
                  ),
                  for (final p in article.paragraphs) ...[
                    const SizedBox(height: 12),
                    text(p, style),
                  ],
                  const SizedBox(height: 12),
                  for (final l in article.links)
                    Text(
                      l.title,
                      style: TextStyle(color: Colors.indigo.shade700),
                    ),
                  if (current != null && current!.startsWith('This article'))
                    text(current!, style),
                ],
              ),
            ),
            if (saying != null && saying != current)
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 16),
                child: Text(
                  'says: $saying',
                  style: const TextStyle(color: Colors.grey),
                ),
              ),
            if (first_audio_s != null)
              Text(
                'first audio after ${first_audio_s!.toStringAsFixed(2)} s',
                style: const TextStyle(color: Colors.grey),
              ),
            if (_error != null)
              Text(_error!, style: const TextStyle(color: Colors.red)),
            Padding(
              padding: const EdgeInsets.all(16),
              child: FilledButton.icon(
                onPressed: _loading ? null : _listen,
                icon: Icon(reading ? Icons.stop : Icons.volume_up),
                label: Text(
                  _loading
                      ? 'Loading the voice...'
                      : reading
                          ? 'Stop'
                          : 'Listen',
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
