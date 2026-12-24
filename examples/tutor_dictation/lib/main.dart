import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:permission_handler/permission_handler.dart';
import 'package:thestage_android_sdk/thestage_android_sdk.dart';

// ---------------------------------------------------------------------------
// Dictation: the example behind the tutorial "Voice input for a field
// inspection report". Tap the mic, talk, and the words appear in the
// Findings field while you speak: settled words in black, the words still
// being decided in grey.
//
// lib/main.dart is the tutorial's Flutter (Android) tab. The Kotlin tab is
// android/app/src/main/kotlin/.../Dictation.kt; build with
// --dart-define=KOTLIN=true to run that one instead (same screen).
//
// Token: injected at build time via
//   flutter run --dart-define-from-file=secrets.json
// ---------------------------------------------------------------------------
const _api_token = String.fromEnvironment('TS_API_TOKEN');
const _language = String.fromEnvironment('LANGUAGE', defaultValue: 'en');
const _kotlin = bool.fromEnvironment('KOTLIN');

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(
    MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'Dictation',
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: Colors.indigo),
        useMaterial3: true,
      ),
      home: const DictationScreen(),
    ),
  );
}

class DictationScreen extends StatefulWidget {
  const DictationScreen({super.key});

  @override
  State<DictationScreen> createState() => _DictationScreenState();
}

class _DictationScreenState extends State<DictationScreen> {
  // Step 2: the engine owns the mic, the VAD and the turns
  final _asr = TSASREngine();
  static const _native = MethodChannel('tutor/kotlin');
  bool _initialized = false;
  bool _listening = false;
  bool _starting = false;
  String? _error;
  DateTime? _started;
  String _timing = '';

  // Step 3: text in the field before Dictate + the live session
  String _base = '';
  String _committed = '';
  String _hypothesis = '';

  @override
  void initState() {
    super.initState();
    if (_kotlin) {
      // The Kotlin tab renders through the same two strings
      _native.setMethodCallHandler((call) async {
        final a = Map<String, dynamic>.from(call.arguments as Map);
        _render('${a['done']}', '${a['live']}');
      });
    } else {
      // Subscribe before start(): nothing emitted earlier is replayed
      _asr.turns.listen(_show);
    }
  }

  // Step 3: put the words in the text field. committed is the whole
  // session so far, so it goes after base as is, every update. The
  // hypothesis stays on screen at the end of a turn too: a last word the
  // SDK has not committed yet is committed with the next turn.
  void _show(TSASRTurn turn) {
    _render(_base + turn.committed, turn.hypothesis);
  }

  void _render(String done, String live) {
    final t = _started;
    if (t != null && (done + live).trim().isNotEmpty) {
      // time from Dictate (models loaded) to the first word on screen
      final ms = DateTime.now().difference(t).inMilliseconds;
      debugPrint('[tutor_dictation] first word after $ms ms');
      _started = null;
    }
    setState(() {
      _committed = done;
      // the hypothesis continues the committed text
      _hypothesis =
          live.isEmpty || done.isEmpty || done.endsWith(' ') ? live : ' $live';
    });
  }

  Future<void> _toggle() async {
    if (_listening) {
      // Step 4: stop and keep the text. stop() flushes the last turn
      // and releases the microphone.
      if (_kotlin) {
        await _native.invokeMethod('stop');
      } else {
        await _asr.stop();
      }
      debugPrint('[tutor_dictation] final: $_committed');
      setState(() => _listening = false);
      return;
    }
    // Step 1: the manifest declares RECORD_AUDIO; ask before start()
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
        });
      } else {
        if (!_initialized) {
          // Setup: once per app launch
          await TheStageFlutterSDK.initialize(api_token: _api_token);
          _initialized = true;
        }
        // Step 3: base is the text already in the field
        _base = _committed.isEmpty ? '' : '$_committed ';
        // Step 2: the first start downloads the models (about 600 MB)
        await _asr.start(
          config: {
            'vad': 'TheStageAI/silero-vad',
            'stt': 'TheStageAI/thewhisper-large-v3-turbo',
            'language': _language,
          },
        );
      }
      final s = DateTime.now().difference(t).inMilliseconds / 1000;
      debugPrint('[tutor_dictation] start took $s s');
      _started = DateTime.now();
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
    final style = Theme.of(context).textTheme.titleMedium!;
    return Scaffold(
      appBar: AppBar(title: const Text('Unit 4B · Kitchen')),
      // SafeArea: with edge-to-edge (Android 15) the button would sit
      // under the navigation bar
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              // The report field the inspector dictates into
              Text('Findings', style: Theme.of(context).textTheme.labelLarge),
              const SizedBox(height: 8),
              Expanded(
                child: Container(
                  padding: const EdgeInsets.all(12),
                  decoration: BoxDecoration(
                    border: Border.all(color: Colors.black26),
                    borderRadius: BorderRadius.circular(8),
                  ),
                  child: SingleChildScrollView(
                    child: Text.rich(
                      TextSpan(
                        style: style,
                        children: [
                          TextSpan(text: _committed),
                          TextSpan(
                            text: _hypothesis,
                            style: const TextStyle(color: Colors.grey),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
              ),
              if (_timing.isNotEmpty)
                Text(_timing, style: Theme.of(context).textTheme.bodySmall),
              if (_error != null) ...[
                const SizedBox(height: 8),
                Text(_error!, style: const TextStyle(color: Colors.red)),
              ],
              const SizedBox(height: 16),
              SizedBox(
                // big target for gloves (see "In a real app")
                height: 64,
                child: FilledButton.icon(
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
              ),
            ],
          ),
        ),
      ),
    );
  }
}
