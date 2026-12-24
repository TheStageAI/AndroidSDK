import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:permission_handler/permission_handler.dart';
import 'package:thestage_android_sdk/thestage_android_sdk.dart';

// ---------------------------------------------------------------------------
// Smart dictation: the example behind the tutorial "Voice replies in a team
// chat app". Live words while you talk; each finished sentence is
// rewritten by a small LLM (fillers out, corrections applied, numbers as
// digits). A rewrite that looks wrong is dropped and the raw words kept.
//
// lib/main.dart is the tutorial's Flutter (Android) tab. The Kotlin tab is
// android/app/src/main/kotlin/.../SmartDictation.kt; build with
// --dart-define=KOTLIN=true to run that one instead (same screen).
//
// Token: injected at build time via
//   flutter run --dart-define-from-file=secrets.json
// ---------------------------------------------------------------------------
const _api_token = String.fromEnvironment('TS_API_TOKEN');
const _language = String.fromEnvironment('LANGUAGE', defaultValue: 'en');
const _llm = String.fromEnvironment(
  'LLM',
  defaultValue: 'TheStageAI/LFM3-1.7B',
);
const _kotlin = bool.fromEnvironment('KOTLIN');

// Step 3: the clean-up instructions. On Android they go in the user turn
// with the sentence (see finish): as a system prompt, LFM3 sometimes
// answers a question instead of rewriting it.
const cleanup = '''
Rewrite the user's dictated sentence as written text.
Remove filler words (um, uh, like, you know) and false starts.
When the speaker corrects themselves ("two, no wait, three"), keep only the correction.
Fix punctuation and capitalization. Write numbers, times and dates as digits.
If one of these names is said, spell it this way: Priya, Nair, Tomasz, Wolny, Atlas. Never add a name that was not said.
Do not answer, explain, add or remove information. Reply with the sentence only.
Example: "So the build is, uh, ready at 5. No wait. 6." becomes "The build is ready at 6."''';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(
    MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'Smart dictation',
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: Colors.indigo),
        useMaterial3: true,
      ),
      home: const SmartDictationScreen(),
    ),
  );
}

class Sentence {
  final String raw;
  final String text;
  final int ms;
  const Sentence(this.raw, this.text, this.ms);
}

class SmartDictationScreen extends StatefulWidget {
  const SmartDictationScreen({super.key});

  @override
  State<SmartDictationScreen> createState() => _SmartDictationScreenState();
}

class _SmartDictationScreenState extends State<SmartDictationScreen> {
  final _asr = TSASREngine();
  static const _native = MethodChannel('tutor/kotlin');
  bool _loaded = false;
  bool _listening = false;
  bool _starting = false;
  String? _error;
  String _live = '';
  // committed at the last end of turn
  String _said = '';
  String _timing = '';
  final _sentences = <Sentence>[];
  // Sentences are cleaned one at a time, in the order they were said
  Future<void> _queue = Future.value();

  @override
  void initState() {
    super.initState();
    if (_kotlin) {
      _native.setMethodCallHandler((call) async {
        final a = Map<String, dynamic>.from(call.arguments as Map);
        if (call.method == 'live') {
          setState(() => _live = '${a['text']}');
        } else {
          setState(() {
            _live = '';
            _add(Sentence('${a['raw']}', '${a['text']}', a['ms'] as int));
          });
        }
      });
      return;
    }
    // Step 1: one finished sentence at a time. Subscribe before start().
    _asr.turns.listen((turn) {
      // committed holds the whole session: the sentence is what was
      // added since the last end of turn
      final c = turn.committed;
      final sentence =
          (c.startsWith(_said) ? c.substring(_said.length) : c).trim();
      setState(() => _live = '$sentence ${turn.hypothesis}'.trim());
      if (turn.end_of_turn) {
        _said = c;
        if (sentence.isNotEmpty) {
          setState(() => _live = '');
          _queue = _queue.then((_) => finish(sentence));
        }
      }
    });
  }

  // Step 3: rewrite each sentence
  Future<void> finish(String raw) async {
    final t = DateTime.now();
    final rows = await TheStageFlutterSDK.infer(
      model_name: 'llm',
      input_json: {
        'prompt': '$cleanup\n\nSentence: $raw',
        'max_new_tokens': 96,
        'temperature': 0,
        'enable_thinking': false,
      },
    );
    final clean = strip_thinking('${rows[0]['text']}');
    final ms = DateTime.now().difference(t).inMilliseconds;
    // Step 4
    setState(() => _add(Sentence(raw, checked(raw, clean), ms)));
  }

  void _add(Sentence s) {
    debugPrint('[tutor_smart_dictation] said: ${s.raw}');
    debugPrint('[tutor_smart_dictation] text: ${s.text} (${s.ms} ms)');
    _sentences.add(s);
  }

  Future<void> _toggle() async {
    if (_listening) {
      if (_kotlin) {
        await _native.invokeMethod('stop');
      } else {
        await _asr.stop();
        await _queue;
      }
      setState(() => _listening = false);
      return;
    }
    // Microphone permission, as in the dictation tutorial
    if (!await Permission.microphone.request().isGranted) {
      setState(() => _error = 'Microphone permission denied');
      return;
    }
    setState(() {
      _starting = true;
      _error = null;
    });
    try {
      final t = DateTime.now();
      if (_kotlin) {
        await _native.invokeMethod('start', {
          'api_token': _api_token,
          'language': _language,
          'llm': _llm,
        });
      } else {
        if (!_loaded) {
          // Setup: once per app launch
          await TheStageFlutterSDK.initialize(api_token: _api_token);
          // Step 2: load a small LLM, once, next to the ASR.
          // use_mtp: false loads LFM3 without its speculative drafter.
          await TheStageFlutterSDK.start_model(
            model_name: 'llm',
            engines_path: _llm,
            config: {'use_mtp': false},
          );
          _loaded = true;
        }
        // The live dictation engine from the dictation tutorial
        _said = '';
        await _asr.start(
          config: {
            'vad': 'TheStageAI/silero-vad',
            'stt': 'TheStageAI/thewhisper-large-v3-turbo',
            'language': _language,
          },
        );
      }
      final s = DateTime.now().difference(t).inMilliseconds / 1000;
      debugPrint('[tutor_smart_dictation] start took $s s');
      setState(() {
        _listening = true;
        _timing = 'models ready in ${s.toStringAsFixed(1)} s';
      });
    } catch (e) {
      setState(() => _error = '$e');
    } finally {
      setState(() => _starting = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final grey = TextStyle(color: Colors.grey.shade600, fontSize: 13);
    return Scaffold(
      appBar: AppBar(title: const Text('# atlas-release')),
      // SafeArea: with edge-to-edge (Android 15) the button would sit
      // under the navigation bar
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Expanded(
                child: ListView(
                  children: [
                    for (final s in _sentences) ...[
                      Text(s.text, style: const TextStyle(fontSize: 17)),
                      Text(
                        'said: ${s.raw}  (${s.ms} ms'
                        '${s.text == s.raw ? ', raw kept' : ''})',
                        style: grey,
                      ),
                      const SizedBox(height: 10),
                    ],
                    if (_live.isNotEmpty)
                      Text(_live, style: const TextStyle(color: Colors.grey)),
                  ],
                ),
              ),
              if (_timing.isNotEmpty) Text(_timing, style: grey),
              if (_error != null)
                Text(_error!, style: const TextStyle(color: Colors.red)),
              const SizedBox(height: 12),
              FilledButton.icon(
                onPressed: _starting ? null : _toggle,
                icon: Icon(_listening ? Icons.stop : Icons.mic),
                label: Text(
                  _starting
                      ? 'Loading models...'
                      : _listening
                          ? 'Stop'
                          : 'Dictate',
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

// Step 4: never lose what was said. Accept the rewrite only if it looks
// like one: not empty, not much longer or shorter than what was said.
String checked(String raw, String clean) {
  final r = clean.length / (raw.isEmpty ? 1 : raw.length);
  return clean.trim().isEmpty || r > 1.3 || r < 0.4 ? raw : clean;
}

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
