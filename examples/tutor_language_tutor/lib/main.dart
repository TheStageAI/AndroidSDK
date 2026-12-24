import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:thestage_android_sdk/thestage_android_sdk.dart';

// ---------------------------------------------------------------------------
// Daily speaking drill: the example behind the tutorial "A daily speaking
// drill for a language app". 5 minutes with an on-device tutor who plays a
// waiter in Madrid, answers in simple sentences, corrects one mistake at a
// time and shows what it heard. At the end: today's corrections, saved for
// tomorrow's drill.
//
// Token: injected at build time via
//   flutter run --dart-define-from-file=secrets.json
// ---------------------------------------------------------------------------
const _api_token = String.fromEnvironment('TS_API_TOKEN');
const _llm = String.fromEnvironment(
  'LLM',
  defaultValue: 'TheStageAI/LFM3-1.7B',
);
const _voice = String.fromEnvironment('VOICE', defaultValue: 'dave');

// TTS language name -> ASR code
const languages = {
  'spanish': 'es',
  'french': 'fr',
  'german': 'de',
  'italian': 'it',
  'portuguese': 'pt',
};

const scenario = 'Ordering at a café in Madrid';

// Step 1: the tutor prompt. Tomorrow's drill adds the corrections of
// the last one (Step 5).
String tutor_prompt(String language, List<String> practice) {
  final name = language[0].toUpperCase() + language.substring(1);
  final again = practice.isEmpty
      ? ''
      : '\nPractice these again: ${practice.join(', ')}.';
  return 'You are a friendly $name tutor for a beginner (A2 level).\n'
      'Always answer in short, simple $name: one or two sentences.\n'
      'If the learner made a mistake (grammar, gender, verb tense), start '
      'with the whole corrected sentence in exactly this form: '
      '(Decimos: «...»)\n'
      'Example: learner "Ayer yo como pizza." → '
      '(Decimos: «Ayer comí pizza.») ¿Te gustó?\n'
      'Fix only the most important mistake. Then ask one simple question '
      'to keep talking.\n'
      'Never switch to English unless the learner asks.\n'
      "Today's scenario: ordering at a café in Madrid. You are the waiter."
      '$again';
}

// Step 5: the "Decimos «...»" phrases from the tutor's replies. The
// model does not always write them the same way, so take the quoted
// part when there is one, else the rest of the sentence.
final decimos = RegExp(r'Decimos\s*:?\s*(?:[«"“]([^»"”]+)[»"”]|([^.!?¿¡\n]+))');

List<String> corrections(List<String> replies) => [
  for (final reply in replies)
    for (final m in decimos.allMatches(reply))
      (m.group(1) ?? m.group(2)!).trim(),
];

// Thinking is off, but LFM3 can still write some (a stray </think> or
// an unclosed <think>): never show or parse it.
String strip_thinking(String s) {
  var t = s;
  final end = t.lastIndexOf('</think>');
  if (end >= 0) t = t.substring(end + '</think>'.length);
  final start = t.indexOf('<think>');
  if (start >= 0) t = t.substring(0, start);
  return t.trim();
}

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(
    MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'Daily drill',
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: Colors.teal),
        useMaterial3: true,
      ),
      home: const TutorScreen(),
    ),
  );
}

class Bubble {
  final bool heard;
  String text;
  Bubble(this.heard, this.text);
}

// chat.addHeard / chat.appendTutor / heardCount / tutorReplies of the
// tutorial
class Chat {
  final bubbles = <Bubble>[];

  void addHeard(String text) => bubbles.add(Bubble(true, text));

  void appendTutor(String delta) {
    if (bubbles.isEmpty || bubbles.last.heard) {
      bubbles.add(Bubble(false, delta));
    } else {
      bubbles.last.text += delta;
    }
  }

  int get heardCount => bubbles.where((b) => b.heard).length;

  List<String> get tutorReplies => [
    for (final b in bubbles)
      if (!b.heard) strip_thinking(b.text),
  ];
}

// progress.save of the tutorial: a JSON file per day in the app's
// files. In an app: local storage plus POST /v1/me/drills.
class Progress {
  // the app's files directory (its cache directory's sibling)
  Future<File> _file() async =>
      File('${Directory.systemTemp.parent.path}/files/drills.json')
        ..parent.createSync(recursive: true);

  Future<List<dynamic>> all() async {
    final f = await _file();
    if (!f.existsSync()) return [];
    return jsonDecode(f.readAsStringSync()) as List<dynamic>;
  }

  Future<void> save(Map<String, Object> result) async {
    final days = await all();
    days.add(result);
    (await _file()).writeAsStringSync(jsonEncode(days));
  }

  // the corrections of the last drill, for tomorrow's prompt
  Future<List<String>> last_corrections() async {
    final days = await all();
    if (days.isEmpty) return [];
    return (days.last['corrections'] as List).cast<String>();
  }
}

class TutorScreen extends StatefulWidget {
  const TutorScreen({super.key});

  @override
  State<TutorScreen> createState() => _TutorScreenState();
}

class _TutorScreenState extends State<TutorScreen> {
  final agent = TSVoiceAgent();
  final chat = Chat();
  final progress = Progress();
  final _scroll = ScrollController();
  String language = 'spanish';
  List<String> practice = [];
  bool _running = false;
  bool _starting = false;
  bool _initialized = false;
  String? _error;
  Timer? _drill_timer;
  Map<String, Object>? _result;
  // turn latency: the end of the learner's turn to the first sound
  DateTime? _heard_at;
  int? latency_ms;

  @override
  void initState() {
    super.initState();
    // Step 2: show what the tutor heard. Subscribe before start().
    agent.transcripts.listen((text) {
      _heard_at = DateTime.now();
      setState(() => chat.addHeard(text));
      _to_bottom();
    });
    agent.llm_deltas.listen((d) {
      setState(() => chat.appendTutor(d));
      _to_bottom();
    });
    agent.events.listen((e) {
      if (e['kind'] == 'playback_started' && _heard_at != null) {
        final ms = DateTime.now().difference(_heard_at!).inMilliseconds;
        _heard_at = null;
        debugPrint('turn_latency_ms=$ms');
        setState(() => latency_ms = ms);
      }
    });
    progress.last_corrections().then((c) => setState(() => practice = c));
  }

  void _to_bottom() => WidgetsBinding.instance.addPostFrameCallback((_) {
    if (_scroll.hasClients) _scroll.jumpTo(_scroll.position.maxScrollExtent);
  });

  // Step 1: a tutor that answers and corrects
  Map<String, dynamic> config() => {
    'vad': 'TheStageAI/silero-vad',
    'stt': 'TheStageAI/thewhisper-large-v3-turbo',
    'stt_language': languages[language],
    'tts': 'TheStageAI/neutts-nano-multilingual',
    'tts_voice': _voice,
    'tts_language': language,
    'llm_provider': 'local',
    // the agent loads the model from this id
    'llm': _llm,
    'llm_tools': 'none',
    'system_prompt': tutor_prompt(language, practice),
    // greedy, plain decoding (no drafter), and any stray thinking
    // stays out of the voice
    'temperature': 0,
    'speculative_decoding': false,
    'unspoken_tags': ['think'],
    // Step 3: let learners pause to think
    'silence_timeout_ms': 1500,
  };

  Future<void> _start() async {
    setState(() {
      _starting = true;
      _error = null;
    });
    try {
      if (!_initialized) {
        // Setup: once per app launch
        await TheStageFlutterSDK.initialize(api_token: _api_token);
        _initialized = true;
      }
      await agent.start(config: config());
      setState(() {
        _running = true;
        _result = null;
      });
      _drill_timer = Timer(const Duration(minutes: 5), _stop);
    } catch (e) {
      setState(() => _error = '$e');
    } finally {
      setState(() => _starting = false);
    }
  }

  // Step 5: end the drill after 5 minutes (or on Done) and save it
  Future<void> _stop() async {
    _drill_timer?.cancel();
    await agent.stop();
    final result = <String, Object>{
      'date': DateTime.now().toIso8601String().substring(0, 10),
      'scenario': scenario,
      'minutes': 5,
      'turns': chat.heardCount,
      'corrections': corrections(chat.tutorReplies),
    };
    await progress.save(result);
    debugPrint('drill_result=${jsonEncode(result)}');
    setState(() {
      _running = false;
      _result = result;
    });
  }

  // Step 4: switch the practice language. Voice and prompt could change
  // on the running agent (set_voice, set_system_prompt), but recognition
  // is part of the start config: restart the agent in the new language.
  Future<void> _switch(String to) async {
    setState(() => language = to);
    if (!_running) return;
    _drill_timer?.cancel();
    await agent.stop();
    setState(() => _running = false);
    await _start();
  }

  @override
  Widget build(BuildContext context) {
    final r = _result;
    return Scaffold(
      appBar: AppBar(
        title: const Text('Daily drill · Café in Madrid'),
        actions: [
          DropdownButton<String>(
            value: language,
            onChanged: _starting ? null : (v) => _switch(v!),
            items: [
              for (final l in languages.keys)
                DropdownMenuItem(value: l, child: Text(l)),
            ],
          ),
          const SizedBox(width: 12),
        ],
      ),
      body: SafeArea(
        child: Column(
          children: [
            if (practice.isNotEmpty)
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 8, 16, 0),
                child: Text(
                  'Practice again: ${practice.join(', ')}',
                  style: const TextStyle(color: Colors.teal),
                ),
              ),
            if (latency_ms != null)
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 8, 16, 0),
                child: Text(
                  'reply after ${(latency_ms! / 1000).toStringAsFixed(1)} s',
                  style: const TextStyle(color: Colors.grey),
                ),
              ),
            Expanded(
              child: ListView(
                controller: _scroll,
                padding: const EdgeInsets.all(16),
                children: [
                  for (final b in chat.bubbles)
                    Padding(
                      padding: const EdgeInsets.symmetric(vertical: 4),
                      child: Text.rich(
                        TextSpan(
                          children: [
                            TextSpan(
                              text: b.heard ? 'heard: ' : 'tutor: ',
                              style: const TextStyle(color: Colors.grey),
                            ),
                            TextSpan(
                              text: b.heard ? b.text : strip_thinking(b.text),
                            ),
                          ],
                        ),
                      ),
                    ),
                ],
              ),
            ),
            if (r != null)
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 16),
                child: Text(
                  'Drill saved: ${r['turns']} turns, corrections: '
                  '${(r['corrections'] as List).join(', ')}',
                ),
              ),
            if (_error != null)
              Text(_error!, style: const TextStyle(color: Colors.red)),
            Padding(
              padding: const EdgeInsets.all(16),
              child: FilledButton.icon(
                onPressed: _starting ? null : (_running ? _stop : _start),
                icon: Icon(_running ? Icons.check : Icons.mic),
                label: Text(
                  _starting
                      ? 'Loading models...'
                      : _running
                      ? 'Done'
                      : 'Start talking',
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
